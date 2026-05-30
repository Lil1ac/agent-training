from collections.abc import Generator
from typing import Any

from dify_plugin import Tool
from dify_plugin.entities.tool import ToolInvokeMessage

from .bailian_web_search_common import McpCallError, as_string, call_bailian_web_search


def _parse_count(value: Any) -> int | None:
    if value in (None, ""):
        return 5
    if isinstance(value, bool):
        return None
    try:
        count = int(value)
    except (ValueError, TypeError):
        return None
    if count < 1 or count > 20:
        return None
    return count


def _extract_results(result: dict[str, Any]) -> list[Any]:
    for key in ("results", "items", "data", "documents", "pages"):
        value = result.get(key)
        if isinstance(value, list):
            return value
    return []


def _as_list(value: Any) -> list[Any]:
    if isinstance(value, list):
        return value
    if value in (None, ""):
        return []
    return [value]


def _summarize(results: list[Any], fallback: str = "") -> str:
    if fallback:
        return fallback
    titles = []
    for item in results:
        if isinstance(item, dict):
            title = as_string(item.get("title") or item.get("name") or item.get("url")).strip()
        else:
            title = as_string(item).strip()
        if title:
            titles.append(title)
    if titles:
        return f"找到 {len(results)} 条网页结果：" + "、".join(titles[:5])
    if results:
        return f"找到 {len(results)} 条网页结果"
    return ""


class WebSearchTool(Tool):
    def _emit_result(self, result: dict[str, Any]) -> Generator[ToolInvokeMessage, None, None]:
        results = _extract_results(result)
        summary = _summarize(results, as_string(result.get("summary") or result.get("answer")).strip())
        error_message = as_string(result.get("error_message"))
        payload = {
            "results": results,
            "summary": summary,
            "raw_result": result,
            "error_message": error_message,
        }
        yield self.create_json_message(payload)
        yield self.create_variable_message("results", results)
        yield self.create_variable_message("summary", summary)
        yield self.create_variable_message("raw_result", result)
        yield self.create_variable_message("error_message", error_message)

    def _invoke(self, tool_parameters: dict) -> Generator[ToolInvokeMessage, None, None]:
        query = as_string(tool_parameters.get("query")).strip()
        count = _parse_count(tool_parameters.get("count"))
        if not query:
            yield from self._emit_result({"results": [], "summary": "", "error_message": "query is required"})
            return
        if count is None:
            yield from self._emit_result({"results": [], "summary": "", "error_message": "count must be an integer from 1 to 20"})
            return

        try:
            result = call_bailian_web_search(self.runtime.credentials, query)
            results = _as_list(_extract_results(result))
            if results:
                result = {**result, "results": results[:count]}
            yield from self._emit_result(result)
        except McpCallError as exc:
            yield from self._emit_result({"results": [], "summary": "", "error_message": str(exc)})
        except Exception as exc:
            yield from self._emit_result({"results": [], "summary": "", "error_message": str(exc)})
