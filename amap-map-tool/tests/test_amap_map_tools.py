from __future__ import annotations

import json
import itertools
import sys
import types
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))


class _FakeTool:
    def __init__(self):
        self.runtime = types.SimpleNamespace(
            credentials={"mcp_server_url": "https://example.com/mcp", "amap_maps_api_key": "ak"}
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

from tools import amap_map_common as common
from tools.amap_map_provider import AmapMapToolProvider
from tools.directions import DirectionsTool
from tools.geocode import GeocodeTool
from tools.search_places import SearchPlacesTool
from tools.weather import WeatherTool


class AmapMapCommonTest(unittest.TestCase):
    def setUp(self):
        common._request_ids = itertools.count(1)

    def test_normalize_server_url_adds_key_and_preserves_existing_key(self):
        self.assertEqual(
            common.normalize_server_url("https://mcp.amap.com/mcp", "test-ak"),
            "https://mcp.amap.com/mcp?key=test-ak",
        )
        self.assertEqual(
            common.normalize_server_url("https://mcp.amap.com/mcp?key=", "test-ak"),
            "https://mcp.amap.com/mcp?key=test-ak",
        )
        self.assertEqual(
            common.normalize_server_url("https://mcp.amap.com/mcp?key=existing", "test-ak"),
            "https://mcp.amap.com/mcp?key=existing",
        )

    def test_normalize_server_url_rejects_non_amap_url(self):
        with self.assertRaises(common.McpCallError):
            common.normalize_server_url("https://dashscope.aliyuncs.com/api/v1/mcps/amap-maps/sse", "test-ak")

    def test_build_headers_does_not_use_dashscope_authorization(self):
        headers = common.build_headers("https://mcp.amap.com/mcp?key=test-ak", "test-ak")

        self.assertNotIn("Authorization", headers)
        self.assertEqual(headers["Accept"], "application/json, text/event-stream")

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

        with patch("tools.amap_map_common.requests.post", return_value=response) as post:
            result = common.call_mcp_tool(
                {"mcp_server_url": "https://mcp.amap.com/mcp", "amap_maps_api_key": "ak"},
                "maps_text_search",
                {"keywords": "博物馆", "city": "上海"},
            )

        self.assertEqual(result, {"summary": "ok"})
        _, kwargs = post.call_args
        self.assertEqual(kwargs["json"]["method"], "tools/call")
        self.assertEqual(kwargs["json"]["params"]["name"], "maps_text_search")
        self.assertEqual(kwargs["json"]["params"]["arguments"], {"keywords": "博物馆", "city": "上海"})
        self.assertEqual(kwargs["headers"]["MCP-Protocol-Version"], "2025-03-26")

    def test_extract_structured_result_supports_content_json_and_structured_content(self):
        self.assertEqual(
            common.extract_structured_result({"content": [{"type": "text", "json": {"result": "ok"}}]}),
            {"result": "ok"},
        )
        self.assertEqual(
            common.extract_structured_result({"structuredContent": {"result": "ok"}}),
            {"result": "ok"},
        )


class ToolInvokeTest(unittest.TestCase):
    def _json_payload(self, messages):
        return messages[0]["value"]

    def test_weather_uses_city_argument(self):
        with patch("tools.weather.call_mcp_tool", return_value={"lives": [{"weather": "晴", "temperature": "26"}]}) as call:
            messages = list(WeatherTool()._invoke({"city": "杭州"}))

        call.assert_called_once_with(
            {"mcp_server_url": "https://example.com/mcp", "amap_maps_api_key": "ak"},
            "maps_weather",
            {"city": "杭州"},
        )
        payload = self._json_payload(messages)
        self.assertEqual(payload["temperature"], "26")
        self.assertIn("晴", payload["weather_text"])

    def test_weather_derives_summary_from_forecast_casts(self):
        result = {
            "forecasts": [
                {
                    "city": "杭州市",
                    "casts": [
                        {
                            "date": "2026-05-29",
                            "dayweather": "小雨",
                            "nightweather": "阴",
                            "daytemp": "25",
                            "nighttemp": "18",
                        }
                    ],
                }
            ]
        }
        with patch("tools.weather.call_mcp_tool", return_value=result):
            messages = list(WeatherTool()._invoke({"city": "杭州"}))

        payload = self._json_payload(messages)
        self.assertEqual(payload["weather_text"], "小雨转阴")
        self.assertEqual(payload["temperature"], "18~25")
        self.assertEqual(payload["forecast"], result["forecasts"])

    def test_search_places_uses_keywords_city_and_applies_limit(self):
        with patch(
            "tools.search_places.call_mcp_tool",
            return_value={"pois": [{"name": "西湖"}, {"name": "灵隐寺"}, {"name": "断桥"}]},
        ) as call:
            messages = list(SearchPlacesTool()._invoke({"keywords": "景点", "city": "杭州", "limit": "2"}))

        call.assert_called_once_with(
            {"mcp_server_url": "https://example.com/mcp", "amap_maps_api_key": "ak"},
            "maps_text_search",
            {"keywords": "景点", "city": "杭州"},
        )
        payload = self._json_payload(messages)
        self.assertEqual(payload["places"], [{"name": "西湖"}, {"name": "灵隐寺"}])
        self.assertIn("西湖", payload["summary"])
        self.assertIn("灵隐寺", payload["summary"])

    def test_geocode_uses_address_and_city(self):
        result = {"geocodes": [{"formatted_address": "杭州市西湖区", "location": "120.1,30.2", "adcode": "330106"}]}
        with patch("tools.geocode.call_mcp_tool", return_value=result) as call:
            messages = list(GeocodeTool()._invoke({"address": "西湖", "city": "杭州"}))

        call.assert_called_once_with(
            {"mcp_server_url": "https://example.com/mcp", "amap_maps_api_key": "ak"},
            "maps_geo",
            {"address": "西湖", "city": "杭州"},
        )
        payload = self._json_payload(messages)
        self.assertEqual(payload["location"], "120.1,30.2")
        self.assertEqual(payload["adcode"], "330106")

    def test_directions_dispatches_by_mode(self):
        with patch("tools.directions.call_mcp_tool", return_value={"route": {"paths": [{"distance": "1200", "duration": "600"}]}}) as call:
            messages = list(
                DirectionsTool()._invoke(
                    {"origin": "120.1,30.2", "destination": "120.2,30.3", "mode": "walking"}
                )
            )

        call.assert_called_once_with(
            {"mcp_server_url": "https://example.com/mcp", "amap_maps_api_key": "ak"},
            "maps_direction_walking",
            {"origin": "120.1,30.2", "destination": "120.2,30.3"},
        )
        self.assertEqual(self._json_payload(messages)["distance"], "1200")

    def test_directions_derives_summary_from_steps_when_distance_missing(self):
        result = {"route": {"paths": [{"steps": [{"instruction": "向东步行"}, {"instruction": "左转"}]}]}}
        with patch("tools.directions.call_mcp_tool", return_value=result):
            messages = list(
                DirectionsTool()._invoke(
                    {"origin": "120.1,30.2", "destination": "120.2,30.3", "mode": "walking"}
                )
            )

        payload = self._json_payload(messages)
        self.assertIn("向东步行", payload["route_summary"])
        self.assertEqual(payload["steps"], ["向东步行", "左转"])

    def test_transit_requires_city_and_cityd_before_mcp_call(self):
        with patch("tools.directions.call_mcp_tool") as call:
            messages = list(
                DirectionsTool()._invoke(
                    {"origin": "120.1,30.2", "destination": "120.2,30.3", "mode": "transit", "city": "杭州"}
                )
            )

        call.assert_not_called()
        self.assertIn("city and cityd are required", self._json_payload(messages)["error_message"])


class ProviderValidationTest(unittest.TestCase):
    def test_provider_requires_mcp_url_and_api_key(self):
        provider = AmapMapToolProvider()

        with self.assertRaises(_FakeCredentialValidationError):
            provider.validate_credentials({"amap_maps_api_key": "ak"})
        with self.assertRaises(_FakeCredentialValidationError):
            provider.validate_credentials({"mcp_server_url": "https://mcp.amap.com/mcp"})

    def test_provider_validates_without_network_call(self):
        with patch("tools.amap_map_provider.normalize_server_url", return_value="https://mcp.amap.com/mcp?key=ak") as normalize:
            AmapMapToolProvider().validate_credentials(
                {
                    "mcp_server_url": "https://mcp.amap.com/mcp",
                    "amap_maps_api_key": "ak",
                }
            )

        normalize.assert_called_once()


if __name__ == "__main__":
    unittest.main()
