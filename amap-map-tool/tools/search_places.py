from collections.abc import Generator
from typing import Any

from dify_plugin import Tool
from dify_plugin.entities.tool import ToolInvokeMessage

from .amap_map_common import MCP_TOOL_TEXT_SEARCH, McpCallError, as_list, as_string, call_mcp_tool


def _summarize_places(places: list[Any]) -> str:
    names = []
    for place in places:
        if isinstance(place, dict):
            name = as_string(place.get("name") or place.get("title") or place.get("address")).strip()
        else:
            name = as_string(place).strip()
        if name:
            names.append(name)
    if names:
        return f"找到 {len(places)} 个地点：" + "、".join(names[:10])
    if places:
        return f"找到 {len(places)} 个地点"
    return ""


def _parse_limit(value: Any) -> int | None:
    if value in (None, ""):
        return 5
    if isinstance(value, bool):
        return None
    try:
        limit = int(value)
    except (ValueError, TypeError):
        return None
    if limit < 1 or limit > 20:
        return None
    return limit


class SearchPlacesTool(Tool):
    def _emit_result(self, result: dict[str, Any]) -> Generator[ToolInvokeMessage, None, None]:
        places = as_list(result.get("places") or result.get("pois") or result.get("results") or result.get("result"))
        summary = as_string(result.get("summary"))
        if not summary and places:
            summary = _summarize_places(places)
        error_message = as_string(result.get("error_message"))
        payload = {
            "places": places,
            "summary": summary,
            "error_message": error_message,
        }
        yield self.create_json_message(payload)
        yield self.create_variable_message("places", places)
        yield self.create_variable_message("summary", summary)
        yield self.create_variable_message("error_message", error_message)

    def _invoke(self, tool_parameters: dict) -> Generator[ToolInvokeMessage, None, None]:
        keywords = as_string(tool_parameters.get("keywords")).strip()
        city = as_string(tool_parameters.get("city")).strip()
        limit = _parse_limit(tool_parameters.get("limit"))
        if not keywords:
            yield from self._emit_result({"places": [], "summary": "", "error_message": "keywords is required"})
            return
        if limit is None:
            yield from self._emit_result({"places": [], "summary": "", "error_message": "limit must be an integer from 1 to 20"})
            return

        try:
            arguments = {"keywords": keywords}
            if city:
                arguments["city"] = city
            result = call_mcp_tool(self.runtime.credentials, MCP_TOOL_TEXT_SEARCH, arguments)
            places = as_list(result.get("places") or result.get("pois") or result.get("results") or result.get("result"))
            if places:
                result = {**result, "places": places[:limit]}
            yield from self._emit_result(result)
        except McpCallError as exc:
            yield from self._emit_result({"places": [], "summary": "", "error_message": str(exc)})
        except Exception as exc:
            yield from self._emit_result({"places": [], "summary": "", "error_message": str(exc)})
