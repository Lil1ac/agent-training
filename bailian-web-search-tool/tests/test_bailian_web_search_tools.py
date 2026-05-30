from __future__ import annotations

import asyncio
import sys
import types
import unittest
from pathlib import Path
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))


class _FakeTool:
    def __init__(self):
        self.runtime = types.SimpleNamespace(
            credentials={
                "mcp_server_url": "https://dashscope.aliyuncs.com/api/v1/mcps/WebSearch/mcp",
                "dashscope_api_key": "sk-test",
            }
        )

    def create_json_message(self, value):
        return {"type": "json", "value": value}

    def create_variable_message(self, name, value):
        return {"type": "variable", "name": name, "value": value}


class _FakeToolInvokeMessage(dict):
    pass


class _FakeCredentialValidationError(Exception):
    pass


def _install_dify_stubs():
    dify_plugin = types.ModuleType("dify_plugin")
    dify_plugin.Tool = _FakeTool
    dify_plugin.ToolProvider = object
    dify_plugin.DifyPluginEnv = object
    dify_plugin.Plugin = object

    entities = types.ModuleType("dify_plugin.entities")
    tool_entities = types.ModuleType("dify_plugin.entities.tool")
    tool_entities.ToolInvokeMessage = _FakeToolInvokeMessage

    errors = types.ModuleType("dify_plugin.errors")
    tool_errors = types.ModuleType("dify_plugin.errors.tool")
    tool_errors.ToolProviderCredentialValidationError = _FakeCredentialValidationError

    sys.modules["dify_plugin"] = dify_plugin
    sys.modules["dify_plugin.entities"] = entities
    sys.modules["dify_plugin.entities.tool"] = tool_entities
    sys.modules["dify_plugin.errors"] = errors
    sys.modules["dify_plugin.errors.tool"] = tool_errors


_install_dify_stubs()

from tools import bailian_web_search_common as common
from tools.bailian_web_search_provider import BailianWebSearchToolProvider
from tools.web_search import WebSearchTool


class BailianWebSearchCommonTest(unittest.TestCase):
    def test_normalize_server_url_accepts_official_mcp_and_converts_sse(self):
        self.assertEqual(
            common.normalize_server_url("https://dashscope.aliyuncs.com/api/v1/mcps/WebSearch/mcp"),
            "https://dashscope.aliyuncs.com/api/v1/mcps/WebSearch/mcp",
        )
        self.assertEqual(
            common.normalize_server_url("https://dashscope.aliyuncs.com/api/v1/mcps/WebSearch/sse"),
            "https://dashscope.aliyuncs.com/api/v1/mcps/WebSearch/mcp",
        )

    def test_normalize_server_url_rejects_non_official_url(self):
        with self.assertRaises(common.McpCallError):
            common.normalize_server_url("https://example.com/mcp")

    def test_call_bailian_web_search_uses_direct_mcp_client(self):
        with patch(
            "tools.bailian_web_search_common._call_mcp_tool_async",
            return_value={"results": [{"title": "示例"}], "summary": "找到新闻"},
        ) as call:
            result = common.call_bailian_web_search(
                {
                    "mcp_server_url": "https://dashscope.aliyuncs.com/api/v1/mcps/WebSearch/mcp",
                    "dashscope_api_key": "sk-test",
                },
                "杭州天气",
            )

        self.assertEqual(result["summary"], "找到新闻")
        call.assert_called_once_with(
            "https://dashscope.aliyuncs.com/api/v1/mcps/WebSearch/mcp",
            "sk-test",
            "杭州天气",
        )

    def test_mcp_transport_uses_fastmcp_url_keyword(self):
        captured = {}

        class FakeTransport:
            def __init__(self, **kwargs):
                captured["transport_kwargs"] = kwargs

        class FakeClient:
            def __init__(self, transport):
                captured["transport"] = transport

            async def __aenter__(self):
                return self

            async def __aexit__(self, exc_type, exc, tb):
                return None

            async def list_tools(self):
                return [types.SimpleNamespace(name="websearch")]

            async def call_tool(self, name, arguments):
                captured["tool_name"] = name
                captured["arguments"] = arguments
                return types.SimpleNamespace(content=[types.SimpleNamespace(text='{"summary": "ok"}')])

        fastmcp = types.ModuleType("fastmcp")
        fastmcp.Client = FakeClient
        fastmcp_client = types.ModuleType("fastmcp.client")
        fastmcp_transports = types.ModuleType("fastmcp.client.transports")
        fastmcp_transports.StreamableHttpTransport = FakeTransport
        previous = {
            "fastmcp": sys.modules.get("fastmcp"),
            "fastmcp.client": sys.modules.get("fastmcp.client"),
            "fastmcp.client.transports": sys.modules.get("fastmcp.client.transports"),
        }
        sys.modules["fastmcp"] = fastmcp
        sys.modules["fastmcp.client"] = fastmcp_client
        sys.modules["fastmcp.client.transports"] = fastmcp_transports
        try:
            result = asyncio.run(
                common._call_mcp_tool_async(
                    "https://dashscope.aliyuncs.com/api/v1/mcps/WebSearch/mcp",
                    "sk-test",
                    "杭州天气",
                )
            )
        finally:
            for name, value in previous.items():
                if value is None:
                    sys.modules.pop(name, None)
                else:
                    sys.modules[name] = value

        self.assertEqual(result, {"summary": "ok"})
        self.assertEqual(
            captured["transport_kwargs"],
            {
                "url": "https://dashscope.aliyuncs.com/api/v1/mcps/WebSearch/mcp",
                "headers": {"Authorization": "Bearer sk-test"},
            },
        )
        self.assertEqual(captured["tool_name"], "websearch")
        self.assertEqual(captured["arguments"], {"query": "杭州天气"})

    def test_resolve_tool_name_falls_back_to_actual_listed_tool(self):
        class FakeClient:
            async def list_tools(self):
                return [types.SimpleNamespace(name="bailian_search")]

        tool_name = asyncio.run(common._resolve_tool_name(FakeClient()))

        self.assertEqual(tool_name, "bailian_search")


class WebSearchToolInvokeTest(unittest.TestCase):
    def _json_payload(self, messages):
        return messages[0]["value"]

    def test_web_search_uses_query_and_count(self):
        result = {"results": [{"title": "新闻", "url": "https://example.com"}], "summary": "找到新闻"}
        with patch("tools.web_search.call_bailian_web_search", return_value=result) as call:
            messages = list(WebSearchTool()._invoke({"query": "今日 AI 新闻", "count": "3"}))

        call.assert_called_once_with(
            {
                "mcp_server_url": "https://dashscope.aliyuncs.com/api/v1/mcps/WebSearch/mcp",
                "dashscope_api_key": "sk-test",
            },
            "今日 AI 新闻",
        )
        payload = self._json_payload(messages)
        self.assertEqual(payload["results"], result["results"])
        self.assertEqual(payload["summary"], "找到新闻")

    def test_web_search_rejects_invalid_count_before_mcp_call(self):
        with patch("tools.web_search.call_bailian_web_search") as call:
            messages = list(WebSearchTool()._invoke({"query": "今日 AI 新闻", "count": "30"}))

        call.assert_not_called()
        self.assertIn("count must be an integer", self._json_payload(messages)["error_message"])


class ProviderValidationTest(unittest.TestCase):
    def test_provider_requires_mcp_url_and_api_key(self):
        provider = BailianWebSearchToolProvider()

        with self.assertRaises(_FakeCredentialValidationError):
            provider.validate_credentials({"dashscope_api_key": "sk-test"})
        with self.assertRaises(_FakeCredentialValidationError):
            provider.validate_credentials({"mcp_server_url": "https://dashscope.aliyuncs.com/api/v1/mcps/WebSearch/mcp"})

    def test_provider_validates_official_url_without_network_call(self):
        BailianWebSearchToolProvider().validate_credentials(
            {
                "mcp_server_url": "https://dashscope.aliyuncs.com/api/v1/mcps/WebSearch/mcp",
                "dashscope_api_key": "sk-test",
            }
        )


if __name__ == "__main__":
    unittest.main()
