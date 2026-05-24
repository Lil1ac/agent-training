from __future__ import annotations

import json
import sys
import types
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))


class _FakeTool:
    def __init__(self):
        self.runtime = types.SimpleNamespace(credentials={"mcp_server_url": "https://example.com/mcp", "baidu_map_ak": "ak"})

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

from tools import baidu_map_common as common
from tools.baidu_map_provider import BaiduMapToolProvider
from tools.directions import DirectionsTool
from tools.search_places import SearchPlacesTool
from tools.weather import WeatherTool, _call_weather_tool


class BaiduMapCommonTest(unittest.TestCase):
    def test_normalize_server_url_converts_sse_to_mcp_and_adds_ak(self):
        url = common.normalize_server_url("https://mcp.map.baidu.com/sse", "test-ak")

        self.assertEqual(url, "https://mcp.map.baidu.com/mcp?ak=test-ak")

    def test_call_mcp_tool_posts_tools_call_payload(self):
        response = Mock()
        response.status_code = 200
        response.json.return_value = {
            "result": {
                "content": [
                    {
                        "type": "text",
                        "text": "{\"summary\": \"ok\"}",
                    }
                ]
            }
        }

        with patch("tools.baidu_map_common.requests.post", return_value=response) as post:
            result = common.call_mcp_tool(
                {"mcp_server_url": "https://mcp.map.baidu.com/sse", "baidu_map_ak": "ak"},
                "map_search_places",
                {"query": "博物馆"},
            )

        self.assertEqual(result, {"summary": "ok"})
        _, kwargs = post.call_args
        self.assertEqual(kwargs["json"]["method"], "tools/call")
        self.assertEqual(kwargs["json"]["params"]["name"], "map_search_places")
        self.assertEqual(kwargs["json"]["params"]["arguments"], {"query": "博物馆"})
        self.assertEqual(kwargs["headers"]["X-Baidu-Map-AK"], "ak")
        self.assertEqual(kwargs["headers"]["MCP-Protocol-Version"], "2025-03-26")

    def test_call_mcp_tool_raises_when_mcp_result_is_error(self):
        response = Mock()
        response.status_code = 200
        response.json.return_value = {
            "result": {
                "isError": True,
                "content": [{"type": "text", "text": "district_id、location或district字段不能为空"}],
            }
        }

        with patch("tools.baidu_map_common.requests.post", return_value=response):
            with self.assertRaises(common.McpCallError) as ctx:
                common.call_mcp_tool(
                    {"mcp_server_url": "https://mcp.map.baidu.com/mcp", "baidu_map_ak": "ak"},
                    "map_weather",
                    {"district_id": "110101"},
                )

        self.assertIn("district_id", str(ctx.exception))

    def test_extract_structured_result_parses_official_text_json_content(self):
        result = common.extract_structured_result(
            {
                "content": [
                    {
                        "type": "text",
                        "text": json.dumps(
                            {
                                "status": 0,
                                "result": {"location": {"lng": 121.4737, "lat": 31.2304}},
                            },
                            ensure_ascii=False,
                        ),
                    }
                ]
            }
        )

        self.assertEqual(result["result"]["location"], {"lng": 121.4737, "lat": 31.2304})


class ToolInvokeTest(unittest.TestCase):
    def _json_payload(self, messages):
        return messages[0]["value"]

    def test_search_places_uses_official_mcp_arguments_and_maps_results(self):
        with patch("tools.search_places.call_mcp_tool", return_value={"results": [{"name": "外滩"}, {"name": "东方明珠"}]}) as call:
            messages = list(SearchPlacesTool()._invoke({"query": "景点", "region": "上海", "limit": "3"}))

        call.assert_called_once_with(
            {"mcp_server_url": "https://example.com/mcp", "baidu_map_ak": "ak"},
            "map_search_places",
            {"query": "景点", "region": "上海"},
        )
        payload = self._json_payload(messages)
        self.assertEqual(payload["places"], [{"name": "外滩"}, {"name": "东方明珠"}])
        self.assertEqual(payload["summary"], "找到 2 个地点")

    def test_search_places_applies_limit_locally(self):
        with patch("tools.search_places.call_mcp_tool", return_value={"results": [{"name": "外滩"}, {"name": "东方明珠"}, {"name": "豫园"}]}):
            messages = list(SearchPlacesTool()._invoke({"query": "景点", "region": "上海", "limit": "2"}))

        self.assertEqual(self._json_payload(messages)["places"], [{"name": "外滩"}, {"name": "东方明珠"}])

    def test_search_places_rejects_text_limit_before_mcp_call(self):
        with patch("tools.search_places.call_mcp_tool") as call:
            messages = list(SearchPlacesTool()._invoke({"query": "景点", "region": "上海", "limit": "景点"}))

        call.assert_not_called()
        payload = self._json_payload(messages)
        self.assertEqual(payload["places"], [])
        self.assertEqual(payload["error_message"], "limit must be an integer from 1 to 20")

    def test_search_places_rejects_out_of_range_limit_before_mcp_call(self):
        with patch("tools.search_places.call_mcp_tool") as call:
            messages = list(SearchPlacesTool()._invoke({"query": "景点", "region": "上海", "limit": "99"}))

        call.assert_not_called()
        self.assertEqual(self._json_payload(messages)["error_message"], "limit must be an integer from 1 to 20")

    def test_directions_sends_mode_and_model_for_mcp_compatibility(self):
        with patch("tools.directions.call_mcp_tool", return_value={"summary": "ok", "distance": "10km"}) as call:
            messages = list(DirectionsTool()._invoke({"origin": "人民广场", "destination": "外滩", "mode": "walking"}))

        call.assert_called_once_with(
            {"mcp_server_url": "https://example.com/mcp", "baidu_map_ak": "ak"},
            "map_directions",
            {"origin": "人民广场", "destination": "外滩", "mode": "walking", "model": "walking"},
        )
        self.assertEqual(self._json_payload(messages)["route_summary"], "ok")

    def test_weather_with_district_id_calls_weather_by_district_id_only(self):
        weather_response = {
            "result": {
                "now": {"text": "晴", "temp": "26", "rh": "60"},
                "forecasts": [{"text_day": "晴"}],
            }
        }

        with patch("tools.weather.call_mcp_tool", return_value=weather_response) as call:
            messages = list(WeatherTool()._invoke({"district_id": "110101", "region": "北京"}))

        call.assert_called_once_with(
            {"mcp_server_url": "https://example.com/mcp", "baidu_map_ak": "ak"},
            "map_weather",
            {"district_id": "110101"},
        )
        payload = self._json_payload(messages)
        self.assertEqual(payload["temperature"], "26")
        self.assertIn("晴", payload["weather_text"])
        self.assertEqual(payload["forecast"], [{"text_day": "晴"}])

    def test_weather_region_resolves_to_district_id_before_weather_call(self):
        def fake_call(_credentials, tool_name, arguments):
            if tool_name == "map_geocode":
                self.assertEqual(arguments, {"address": "上海徐汇区"})
                return {"result": {"addressComponent": {"adcode": "310104"}}}
            if tool_name == "map_weather":
                self.assertEqual(arguments, {"district_id": "310104"})
                return {"result": {"now": {"text": "多云", "temp": "23"}, "forecasts": []}}
            raise AssertionError(f"unexpected tool: {tool_name}")

        with patch("tools.weather.call_mcp_tool", side_effect=fake_call) as call:
            messages = list(WeatherTool()._invoke({"region": "上海徐汇区"}))

        self.assertEqual(call.call_count, 2)
        self.assertEqual(self._json_payload(messages)["temperature"], "23")

    def test_weather_region_uses_location_when_district_id_is_unavailable(self):
        def fake_call(_credentials, tool_name, arguments):
            if tool_name == "map_geocode":
                self.assertEqual(arguments, {"address": "上海"})
                return common.extract_structured_result(
                    {
                        "content": [
                            {
                                "type": "text",
                                "text": json.dumps(
                                    {"status": 0, "result": {"location": {"lng": 121.4737, "lat": 31.2304}}},
                                    ensure_ascii=False,
                                ),
                            }
                        ]
                    }
                )
            if tool_name == "map_reverse_geocode":
                self.assertEqual(arguments, {"longitude": 121.4737, "latitude": 31.2304})
                return {"result": {"addressComponent": {"city": "上海市"}}}
            if tool_name == "map_weather":
                self.assertEqual(arguments, {"location": "121.4737,31.2304"})
                return {"result": {"now": {"text": "阴", "temp": "22"}, "forecasts": []}}
            raise AssertionError(f"unexpected tool: {tool_name}")

        with patch("tools.weather.call_mcp_tool", side_effect=fake_call) as call:
            messages = list(WeatherTool()._invoke({"region": "上海"}))

        self.assertEqual(call.call_count, 3)
        self.assertEqual(self._json_payload(messages)["temperature"], "22")

    def test_weather_coordinate_region_uses_location_directly(self):
        with patch("tools.weather.call_mcp_tool", return_value={"result": {"now": {"text": "晴", "temp": "20"}}}) as call:
            messages = list(WeatherTool()._invoke({"region": "121.4737,31.2304"}))

        call.assert_called_once_with(
            {"mcp_server_url": "https://example.com/mcp", "baidu_map_ak": "ak"},
            "map_weather",
            {"location": "121.4737,31.2304"},
        )
        self.assertEqual(self._json_payload(messages)["temperature"], "20")

    def test_weather_district_id_uses_official_snake_case_only(self):
        with patch("tools.weather.call_mcp_tool", return_value={"result": {"now": {"text": "阴", "temp": "21"}}}) as call:
            result = _call_weather_tool(
                {"mcp_server_url": "https://example.com/mcp", "baidu_map_ak": "ak"},
                {"district_id": "310104"},
            )

        self.assertEqual(result["result"]["now"]["temp"], "21")
        call.assert_called_once_with(
            {"mcp_server_url": "https://example.com/mcp", "baidu_map_ak": "ak"},
            "map_weather",
            {"district_id": "310104"},
        )

    def test_weather_rejects_invalid_district_id(self):
        messages = list(WeatherTool()._invoke({"district_id": "010"}))

        payload = self._json_payload(messages)
        self.assertEqual(payload["weather_text"], "")
        self.assertIn("6 digit", payload["error_message"])


class ProviderValidationTest(unittest.TestCase):
    def test_provider_requires_mcp_url_and_ak(self):
        provider = BaiduMapToolProvider()

        with self.assertRaises(_FakeCredentialValidationError):
            provider.validate_credentials({"baidu_map_ak": "ak"})
        with self.assertRaises(_FakeCredentialValidationError):
            provider.validate_credentials({"mcp_server_url": "https://example.com/mcp"})

    def test_provider_validates_mcp_reachability(self):
        with patch("tools.baidu_map_provider.list_mcp_tools", return_value={"map_search_places", "map_directions", "map_weather"}) as list_tools:
            BaiduMapToolProvider().validate_credentials({"mcp_server_url": "https://example.com/mcp", "baidu_map_ak": "ak"})

        list_tools.assert_called_once()


if __name__ == "__main__":
    unittest.main()
