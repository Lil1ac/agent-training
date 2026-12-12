"""使用候选发布 JAR 和一次性 Dify 工作区验证会议纪要练习的发布和评分。"""

import argparse
import hashlib
import json
import sys
from contextlib import ExitStack
from pathlib import Path
from tempfile import TemporaryDirectory

import httpx

from release_classroom_platform import SERVICES, classroom_platform
from release_dify import release_dify
from verify_release_smoke import jar_path
from verify_training_task_config import verify


ROOT = Path(__file__).resolve().parents[2]


def snapshot_packages(backend, directory):
    # 在独立目录启动读过并计算摘要的字节，避免并行打包替换相同版本号的 JAR。
    jars, fingerprints = {}, {}
    for service in SERVICES:
        source = jar_path(backend, service)
        jars[service] = directory / source.name
        digest = hashlib.sha256()
        with source.open("rb") as stream, jars[service].open("xb") as copy:
            for chunk in iter(lambda: stream.read(1024 * 1024), b""):
                copy.write(chunk)
                digest.update(chunk)
        fingerprints[service] = digest.hexdigest()
    return jars, fingerprints


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--backend", type=Path, default=ROOT / "agent-training-backend",
                        help="已经完成 Maven verify 的后端目录")
    args = parser.parse_args()
    if not __debug__:
        parser.error("实训验收需启用 Python 断言，请移除 -O 或 PYTHONOPTIMIZE")
    backend = args.backend.resolve()
    cache = ROOT / ".cache"
    cache.mkdir(exist_ok=True)
    with ExitStack() as resources:
        directory = resources.enter_context(TemporaryDirectory(prefix="classroom-jars-", dir=cache))
        jars, packages = snapshot_packages(backend, Path(directory))
        print("正在准备独立 Dify 工作区并运行模板探针", file=sys.stderr, flush=True)
        engine = resources.enter_context(release_dify())
        print("正在启动候选发布包和测试数据库", file=sys.stderr, flush=True)
        platform = resources.enter_context(classroom_platform(jars, engine.url, engine.token))
        with httpx.Client(base_url=platform.gateway_url + "/agent/api", timeout=60, trust_env=False) as client:
            print("正在验证发布、两份交卷的评分和重置后的证据", file=sys.stderr, flush=True)
            result = verify(client, teacher_headers=platform.teacher_headers, check_grading=True)

    # 等资源清理成功后才输出通过记录。凭据仅在本轮内存中流转。
    print(json.dumps({"passed": True, "jarSha256": packages, "difyImageId": engine.image_id,
                      "classroom": result}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
