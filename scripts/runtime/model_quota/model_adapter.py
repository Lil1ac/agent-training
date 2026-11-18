"""仅装载于隔离 Dify 容器。保留原生 LLM 节点、提示词、图执行和终态，用 HTTP 模拟供应商。"""
import json
import os
from types import SimpleNamespace
from urllib.request import Request, urlopen

from app import app  # gunicorn 入口
from core.model_manager import ModelManager
from core.model_runtime.entities.llm_entities import LLMResultChunk, LLMResultChunkDelta, LLMUsage
from core.plugin.impl.model import PluginModelClient
from core.model_runtime.entities.message_entities import AssistantPromptMessage
from core.workflow.nodes.llm.node import LLMNode


class Model:
    credentials = {}
    provider_model_bundle = SimpleNamespace(configuration=SimpleNamespace(using_provider_type="custom"))
    model_type_instance = SimpleNamespace(get_model_schema=lambda *args, **kwargs: SimpleNamespace(features=[]))

    def invoke_llm(self, *, prompt_messages, user, **_):
        return PluginModelClient().invoke_llm(tenant_id=os.environ["AGENT_TRAINING_ENGINE_WORKSPACE_ID"],
                user_id=user, plugin_id="langgenius/fixture",
                provider="fixture", model="quota-mock", credentials={}, prompt_messages=prompt_messages)


def model_transport(self, *, method, path, type_, data, headers):
    # 替换插件传输，保留生产 PluginModelClient.invoke_llm 及其配额检查。
    assert path.endswith("/dispatch/llm/invoke"), path
    payload = {"probe": data["data"]["prompt_messages"][-1]["content"], "engine": os.environ["PROBE_ENGINE"]}
    req = Request("http://fixture:47192/model", json.dumps(payload).encode(), method="POST")
    with urlopen(req, timeout=5) as response:
        reply = json.load(response)
    if payload["probe"].endswith(":callback"):
        # 模拟 daemon 在另一台 API 进程上反向请求模型。走真实鉴权、EndUser 解析、流式回包与模型出口。
        peer = "b" if os.environ["PROBE_ENGINE"] == "A" else "a"
        prompt = payload["probe"].removesuffix(":callback") + ":inner"
        request = Request(f"http://engine-{peer}:5001/inner/api/invoke/llm", method="POST",
                headers={"Content-Type": "application/json", "X-Inner-Api-Key": os.environ["INNER_API_KEY_FOR_PLUGIN"]},
                data=json.dumps({"tenant_id": os.environ["AGENT_TRAINING_ENGINE_WORKSPACE_ID"], "user_id": data["user_id"],
                                 "provider": "fixture", "model": "quota-mock", "model_type": "llm", "mode": "chat",
                                 "stream": True, "prompt_messages": [{"role": "user", "content": prompt}]}).encode())
        with urlopen(request, timeout=25) as response:
            assert prompt.encode() in response.read()
    usage = LLMUsage.empty_usage()
    usage.prompt_tokens, usage.completion_tokens, usage.total_tokens = 99, 1, 100
    yield LLMResultChunk(model="quota-mock", delta=LLMResultChunkDelta(index=0,
            message=AssistantPromptMessage(content=reply["probe"]), usage=usage, finish_reason="stop"))


PluginModelClient._request_with_plugin_daemon_response_stream = model_transport


def resolve(*, node_data_model, tenant_id):
    assert (node_data_model.provider, node_data_model.name) == ("fixture", "quota-mock")
    return Model(), SimpleNamespace(mode=node_data_model.mode, model=node_data_model.name, provider=node_data_model.provider,
                                    model_schema=SimpleNamespace(features=[]), stop=[])


LLMNode._fetch_model_config = staticmethod(resolve)


def fixture_model(self, tenant_id, provider, model_type, model):
    assert (provider, model) == ("fixture", "quota-mock")
    return Model()


ModelManager.get_model_instance = fixture_model
