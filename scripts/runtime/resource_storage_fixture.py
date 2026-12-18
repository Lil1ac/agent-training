"""真实 S3 兼容桶和 pgvector 的发布包验收。容器、凭据和测试语料均为本轮临时资源。"""
from contextlib import contextmanager
from dataclasses import dataclass, field
import secrets
from time import monotonic, sleep
from uuid import uuid4

import httpx

from verify_release_smoke import (docker, docker_loopback_address, owned_container, require_local_docker)
from verify_training_task_config import require

S3_IMAGE = "chrislusf/seaweedfs@sha256:ac75168c58bd25cb9a01ae7e41647373c53a20894ed5696f3aa2d17f12a29e6f"


@dataclass(frozen=True)
class PrivateBucket:
    endpoint: str
    bucket: str
    access: str = field(repr=False)
    secret: str = field(repr=False)


@contextmanager
def s3_instance():
    require_local_docker()
    name = f"agent-resource-s3-{uuid4().hex}"
    access, secret = secrets.token_hex(10), secrets.token_hex(24)
    bucket = "training-private"
    with owned_container(name):
        docker("run", "--detach", "--pull=never", "--name", name, "--memory=384m",
               "--publish", "127.0.0.1::8333", "--tmpfs", "/data:size=192m",
               "--env", "AWS_ACCESS_KEY_ID", "--env", "AWS_SECRET_ACCESS_KEY", "--env", "S3_BUCKET",
               "--env", "GOMEMLIMIT=175MiB", "--env", "GOMAXPROCS=2",
               S3_IMAGE, "mini", "-dir=/data", "-ip.bind=0.0.0.0", "-admin.ui=false",
               "-admin.allowInsecureBind=false", "-mq.broker=false", "-master.volumeSizeLimitMB=128",
               env=_docker_env(access, secret, bucket))
        url = "http://" + docker_loopback_address(name, 8333)
        until = monotonic() + 50
        with httpx.Client(trust_env=False, timeout=2) as client:
            while monotonic() < until:
                try:
                    status = client.get(url + "/" + bucket).status_code
                    if status == 403:
                        break
                    require(status != 200, "测试桶允许匿名列举，拒绝继续")
                except httpx.HTTPError:
                    pass
                sleep(0.3)
            else:
                raise AssertionError("本轮 S3 私有桶未就绪")
        yield PrivateBucket(url, bucket, access, secret)


def _docker_env(access, secret, bucket):
    import os
    return {**os.environ, "AWS_ACCESS_KEY_ID": access, "AWS_SECRET_ACCESS_KEY": secret, "S3_BUCKET": bucket}


# 这组有意冲突的合成词频与向量用于验证排序语义，不代表模型效果。
QUESTION = "补办校园卡"
CORPUS = ["校园卡补办地点在学生活动中心一楼。", "补办校园卡。补办校园卡。补办校园卡。此页已过期。", "证件挂失可以线上申请。"]


def fixture_vector(text):
    known = {QUESTION: [1., 0.], CORPUS[0]: [.8, .6], CORPUS[1]: [0., 1.], CORPUS[2]: [.99, .1]}
    return known.get(text, [1., 0.] if "图书" in text else [0., 1.]) + [0.] * 1022


def wait_for(check, failure, seconds=40):
    until = monotonic() + seconds
    while monotonic() < until:
        if check():
            return
        sleep(0.3)
    raise AssertionError(failure)
