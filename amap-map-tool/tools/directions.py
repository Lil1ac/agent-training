from collections.abc import Generator
from typing import Any

from dify_plugin import Tool
from dify_plugin.entities.tool import ToolInvokeMessage

from .amap_map_common import (
    MCP_TOOL_BICYCLING,
    MCP_TOOL_DRIVING,
    MCP_TOOL_TRANSIT,
    MCP_TOOL_WALKING,
    McpCallError,
    as_list,
    as_string,
    call_mcp_tool,
    first_dict,
)

MODE_TO_TOOL = {
    "driving": MCP_TOOL_DRIVING,
    "walking": MCP_TOOL_WALKING,
    "cycling": MCP_TOOL_BICYCLING,
    "transit": MCP_TOOL_TRANSIT,
}


def _extract_route(result: dict[str, Any]) -> dict[str, Any]:
    route = result.get("route")
    if isinstance(route, dict):
        return route
    nested = result.get("result")
    if isinstance(nested, dict) and isinstance(nested.get("route"), dict):
        return nested["route"]
    return result


def _normalize_steps(path: dict[str, Any]) -> list[str]:
    raw_steps = as_list(path.get("steps") or path.get("segments"))
    steps = []
    for item in raw_steps:
        if isinstance(item, str):
            steps.append(item)
        elif isinstance(item, dict):
            instruction = item.get("instruction") or item.get("action") or item.get("assistant_action") or item.get("buslines")
            steps.append(as_string(instruction or item))
    return steps


def _normalize_route_result(result: dict[str, Any]) -> dict[str, Any]:
    route = _extract_route(result)
    path = first_dict(route.get("paths") or route.get("transits") or route.get("rides") or route.get("data"))
    if not path:
        path = route
    distance = as_string(path.get("distance") or route.get("distance") or result.get("distance"))
    duration = as_string(path.get("duration") or route.get("duration") or result.get("duration"))
    steps = _normalize_steps(path)
    route_summary = as_string(result.get("route_summary") or result.get("summary"))
    if not route_summary and (distance or duration):
        route_summary = f"距离 {distance}，耗时 {duration}".strip("，")
    if not route_summary and steps:
        route_summary = "路线步骤：" + "；".join(steps[:5])
    error_message = as_string(result.get("error_message"))
    status = result.get("status")
    info = result.get("info")
    if status not in (None, 0, "0", 1, "1") and not error_message:
        error_message = as_string(info or f"directions request failed: status {status}")
    return {
        "route_summary": route_summary,
        "distance": distance,
        "duration": duration,
        "steps": steps,
        "raw_result": result,
        "error_message": error_message,
    }


class DirectionsTool(Tool):
    def _emit_result(self, result: dict[str, Any]) -> Generator[ToolInvokeMessage, None, None]:
        payload = _normalize_route_result(result)
        yield self.create_json_message(payload)
        yield self.create_variable_message("route_summary", payload["route_summary"])
        yield self.create_variable_message("distance", payload["distance"])
        yield self.create_variable_message("duration", payload["duration"])
        yield self.create_variable_message("steps", payload["steps"])
        yield self.create_variable_message("raw_result", payload["raw_result"])
        yield self.create_variable_message("error_message", payload["error_message"])

    def _invoke(self, tool_parameters: dict) -> Generator[ToolInvokeMessage, None, None]:
        origin = as_string(tool_parameters.get("origin")).strip()
        destination = as_string(tool_parameters.get("destination")).strip()
        mode = as_string(tool_parameters.get("mode") or "driving").strip() or "driving"
        if mode not in MODE_TO_TOOL:
            mode = "driving"
        if not origin or not destination:
            yield from self._emit_result({"error_message": "origin and destination are required"})
            return

        arguments = {"origin": origin, "destination": destination}
        if mode == "transit":
            city = as_string(tool_parameters.get("city")).strip()
            cityd = as_string(tool_parameters.get("cityd")).strip()
            if not city or not cityd:
                yield from self._emit_result({"error_message": "city and cityd are required for transit mode"})
                return
            arguments["city"] = city
            arguments["cityd"] = cityd

        try:
            result = call_mcp_tool(self.runtime.credentials, MODE_TO_TOOL[mode], arguments)
            yield from self._emit_result(result)
        except McpCallError as exc:
            yield from self._emit_result({"error_message": str(exc)})
        except Exception as exc:
            yield from self._emit_result({"error_message": str(exc)})
