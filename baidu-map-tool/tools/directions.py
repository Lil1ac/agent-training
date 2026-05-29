from collections.abc import Generator
from typing import Any

from dify_plugin import Tool
from dify_plugin.entities.tool import ToolInvokeMessage

from .baidu_map_common import MCP_TOOL_DIRECTIONS, McpCallError, as_list, as_string, call_mcp_tool

VALID_MODES = {"driving", "walking", "cycling", "transit"}


class DirectionsTool(Tool):
    def _emit_result(self, result: dict[str, Any]) -> Generator[ToolInvokeMessage, None, None]:
        route_summary = as_string(result.get("route_summary") or result.get("summary"))
        distance = as_string(result.get("distance"))
        duration = as_string(result.get("duration"))
        steps = as_list(result.get("steps"))
        error_message = as_string(result.get("error_message"))
        payload = {
            "route_summary": route_summary,
            "distance": distance,
            "duration": duration,
            "steps": steps,
            "error_message": error_message,
        }
        yield self.create_json_message(payload)
        yield self.create_variable_message("route_summary", route_summary)
        yield self.create_variable_message("distance", distance)
        yield self.create_variable_message("duration", duration)
        yield self.create_variable_message("steps", steps)
        yield self.create_variable_message("error_message", error_message)

    def _invoke(self, tool_parameters: dict) -> Generator[ToolInvokeMessage, None, None]:
        origin = as_string(tool_parameters.get("origin")).strip()
        destination = as_string(tool_parameters.get("destination")).strip()
        mode = as_string(tool_parameters.get("mode") or "driving").strip() or "driving"
        if mode not in VALID_MODES:
            mode = "driving"
        if not origin or not destination:
            yield from self._emit_result(
                {
                    "route_summary": "",
                    "distance": "",
                    "duration": "",
                    "steps": [],
                    "error_message": "origin and destination are required",
                }
            )
            return

        try:
            result = call_mcp_tool(
                self.runtime.credentials,
                MCP_TOOL_DIRECTIONS,
                {"origin": origin, "destination": destination, "mode": mode, "model": mode},
            )
            yield from self._emit_result(result)
        except McpCallError as exc:
            yield from self._emit_result({"route_summary": "", "distance": "", "duration": "", "steps": [], "error_message": str(exc)})
        except Exception as exc:
            yield from self._emit_result({"route_summary": "", "distance": "", "duration": "", "steps": [], "error_message": str(exc)})
