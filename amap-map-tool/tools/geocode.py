from collections.abc import Generator
from typing import Any

from dify_plugin import Tool
from dify_plugin.entities.tool import ToolInvokeMessage

from .amap_map_common import MCP_TOOL_GEOCODE, McpCallError, as_string, call_mcp_tool, first_dict


def _normalize_geocode_result(result: dict[str, Any]) -> dict[str, Any]:
    geocode = first_dict(result.get("geocodes") or result.get("geocode") or result.get("result"))
    if not geocode:
        geocode = result
    error_message = as_string(result.get("error_message"))
    status = result.get("status")
    info = result.get("info")
    if status not in (None, 0, "0", 1, "1") and not error_message:
        error_message = as_string(info or f"geocode request failed: status {status}")
    return {
        "location": as_string(geocode.get("location")),
        "formatted_address": as_string(geocode.get("formatted_address") or geocode.get("address")),
        "adcode": as_string(geocode.get("adcode")),
        "error_message": error_message,
    }


class GeocodeTool(Tool):
    def _emit_result(self, result: dict[str, Any]) -> Generator[ToolInvokeMessage, None, None]:
        payload = _normalize_geocode_result(result)
        yield self.create_json_message(payload)
        yield self.create_variable_message("location", payload["location"])
        yield self.create_variable_message("formatted_address", payload["formatted_address"])
        yield self.create_variable_message("adcode", payload["adcode"])
        yield self.create_variable_message("error_message", payload["error_message"])

    def _invoke(self, tool_parameters: dict) -> Generator[ToolInvokeMessage, None, None]:
        address = as_string(tool_parameters.get("address")).strip()
        city = as_string(tool_parameters.get("city")).strip()
        if not address:
            yield from self._emit_result({"error_message": "address is required"})
            return
        try:
            arguments = {"address": address}
            if city:
                arguments["city"] = city
            result = call_mcp_tool(self.runtime.credentials, MCP_TOOL_GEOCODE, arguments)
            yield from self._emit_result(result)
        except McpCallError as exc:
            yield from self._emit_result({"error_message": str(exc)})
        except Exception as exc:
            yield from self._emit_result({"error_message": str(exc)})
