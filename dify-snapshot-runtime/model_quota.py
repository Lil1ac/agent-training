"""课堂私有运行的 LLM 调用门控，共享 Lab 的同一份 Redis 预算。"""
import json
import os
import time
from functools import lru_cache
from pathlib import Path
from threading import Event
from uuid import UUID, uuid4

from pydantic import BaseModel, PositiveInt
from redis import Redis
from redis.exceptions import ConnectionError as RedisConnectionError, TimeoutError as RedisTimeoutError

from engine_run_context import runtime_model_quota


class QuotaPolicy(BaseModel):
    provider: str
    model: str
    window_ms: PositiveInt
    max_requests: PositiveInt
    max_tokens: PositiveInt
    estimated_tokens: PositiveInt
    timeout_seconds: PositiveInt


@lru_cache(maxsize=1)
def quota_script():
    # 额度库由运维配置。不得从工作流输入获取地址、凭据或脚本。
    url = os.environ.get("AGENT_TRAINING_MODEL_QUOTA_REDIS_URL")
    if not url:
        raise ValueError("未配置课堂模型配额 Redis 地址")
    client = Redis.from_url(url, socket_timeout=0.5, socket_connect_timeout=0.5)
    return client.register_script(Path(__file__).with_name("reserve-model-quota.lua").read_text(encoding="utf-8"))


def stop_key(run_id):
    return f"agent-training:model-quota:stop:{run_id}"


def graph_owner_value(snapshot, end_user_id):
    # 插件反向 HTTP 调用没有图线程的 ContextVar。借用已有的学生互斥租约发布限额策略，
    # 随原有 compare-and-delete 原子撤销，运行身份和预算均不接受插件载荷覆盖。
    return json.dumps(dict(owner=uuid4().hex, run=str(snapshot.run_id), end_user=end_user_id,
                           quota=snapshot.model_quota.model_dump() if snapshot.model_quota else None,
                           expires=time.time() + snapshot.model_quota.timeout_seconds if snapshot.model_quota else None))


def bind_plugin_quota(tenant, user):
    if not os.environ.get("AGENT_TRAINING_MODEL_QUOTA_REDIS_URL"):
        return
    if tenant is None or user is None or tenant.id != os.getenv("AGENT_TRAINING_ENGINE_WORKSPACE_ID"):
        return
    session = (getattr(user, "session_id", "") or "").split(":")
    if len(session) != 3 or session[0] != "agent-training":
        return
    from flask import g
    from extensions.ext_redis import redis_client

    owner_key = f"agent-training:graph-run:{tenant.id}:{UUID(session[2])}"
    owner = redis_client.get(owner_key)
    if owner is None:
        raise ValueError("课堂插件调用所属运行已结束")
    lease = json.loads(owner)
    if lease["end_user"] != user.id:
        raise ValueError("课堂插件调用不属于当前运行")
    if lease["quota"]:
        gate = RunModelQuota(lease["run"], QuotaPolicy.model_validate(lease["quota"]), redis_client)
        gate.deadline = min(gate.deadline, time.monotonic() + lease["expires"] - time.time())
        gate.owner = (owner_key, owner)
        g.agent_training_model_quota = gate


class RunModelQuota:
    def __init__(self, run_id, policy, control_redis):
        from models.provider_ids import ModelProviderID

        self.run_id = str(run_id)
        self.policy = policy
        self.provider = str(ModelProviderID(policy.provider))
        self.key = f"agent-training:lab:model-quota:{len(policy.provider)}:{policy.provider}:{policy.model}"
        self.reserve = quota_script()
        self.control = control_redis
        self.owner = None
        self.closed = Event()
        self.deadline = time.monotonic() + policy.timeout_seconds

    def check_active(self):
        if self.closed.is_set() or self.control.exists(stop_key(self.run_id)):
            raise ValueError("工作流已请求停止")
        if self.owner is not None and self.control.get(self.owner[0]) != self.owner[1]:
            raise ValueError("课堂插件所属运行已结束")
        if time.monotonic() >= self.deadline:
            raise ValueError("等待模型额度超过运行时限")

    def acquire(self, plugin, provider, model):
        if f"{plugin}/{provider}" != self.provider or model != self.policy.model:
            return
        # 一次真实插件调用一个 ID。循环、并行分支和 Dify 节点重试均各自收费。
        call = "call:" + uuid4().hex
        policy = self.policy
        args = [self.run_id, policy.window_ms, policy.max_requests, policy.max_tokens, policy.estimated_tokens, call]
        retry_at = 0
        while time.monotonic() < self.deadline:
            try:
                self.check_active()
                if time.monotonic() >= retry_at:
                    wait_ms = self.reserve(keys=[self.key], args=args)
                    if wait_ms == 0:
                        self.check_active()
                        return
                    if wait_ms < 0:
                        raise ValueError("共享模型配额策略不一致")
                    retry_at = time.monotonic() + wait_ms / 1000
            except (RedisConnectionError, RedisTimeoutError):
                # 回执丢失时复用 call；额度不可确认时不向插件发送请求。
                retry_at = time.monotonic() + 0.25
            self.closed.wait(max(0, min(0.25, retry_at - time.monotonic(), self.deadline - time.monotonic())))
        raise ValueError("等待模型额度超过运行时限")


def before_llm_call(plugin, provider, model):
    gate = runtime_model_quota()
    if gate is None:
        from flask import g, has_app_context
        gate = getattr(g, "agent_training_model_quota", None) if has_app_context() else None
    if gate is not None:
        gate.acquire(plugin, provider, model)
