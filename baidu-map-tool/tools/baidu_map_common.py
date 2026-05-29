from __future__ import annotations

import itertools
import json
from typing import Any
from urllib.parse import parse_qsl, urlencode, urlsplit, urlunsplit

import requests

MCP_TOOL_SEARCH_PLACES = "map_search_places"
MCP_TOOL_DIRECTIONS = "map_directions"
MCP_TOOL_WEATHER = "map_weather"
MCP_TOOL_GEOCODE = "map_geocode"
MCP_TOOL_REVERSE_GEOCODE = "map_reverse_geocode"
REQUIRED_MCP_TOOLS = {
    MCP_TOOL_SEARCH_PLACES,
    MCP_TOOL_DIRECTIONS,
    MCP_TOOL_WEATHER,
}

_request_ids = itertools.count(1)


class McpCallError(Exception):
    pass


def normalize_server_url(url: str, baidu_map_ak: str | None = None) -> str:
    value = str(url or "").strip()
    if value.endswith("/"):
        value = value[:-1]
    if not value:
        return value

    parts = urlsplit(value)
    path = parts.path
    if path.endswith("/sse"):
        path = f"{path[:-4]}/mcp"

    query_pairs = parse_qsl(parts.query, keep_blank_values=True)
    has_ak = any(key == "ak" for key, _ in query_pairs)
    ak = str(baidu_map_ak or "").strip()
    if ak and not has_ak:
        query_pairs.append(("ak", ak))

    return urlunsplit((parts.scheme, parts.netloc, path, urlencode(query_pairs), parts.fragment))


def build_headers(baidu_map_ak: str) -> dict[str, str]:
    return {
        "Content-Type": "application/json",
        "Accept": "application/json, text/event-stream",
        "MCP-Protocol-Version": "2025-03-26",
        "X-Baidu-Map-AK": baidu_map_ak,
        "X-BAIDU-MAP-AK": baidu_map_ak,
    }


def safe_json(response: requests.Response) -> dict[str, Any]:
    try:
        payload = response.json()
        if isinstance(payload, dict):
            return payload
    except Exception:
        pass
    return {}


def extract_error_message(payload: dict[str, Any], fallback: str) -> str:
    if not payload:
        return fallback
    error = payload.get("error")
    if isinstance(error, str) and error.strip():
        return error.strip()
    if isinstance(error, dict):
        message = error.get("message")
        if isinstance(message, str) and message.strip():
            return message.strip()
    for key in ("error_message", "message", "detail"):
        value = payload.get(key)
        if isinstance(value, str) and value.strip():
            return value.strip()
    return fallback


def call_mcp(credentials: dict, method: str, params: dict[str, Any] | None = None) -> dict[str, Any]:
    baidu_map_ak = str(credentials.get("baidu_map_ak") or "").strip()
    server_url = normalize_server_url(str(credentials.get("mcp_server_url") or ""), baidu_map_ak)
    if not server_url:
        raise McpCallError("mcp_server_url is required")
    if not baidu_map_ak:
        raise McpCallError("baidu_map_ak is required")

    payload = {
        "jsonrpc": "2.0",
        "id": next(_request_ids),
        "method": method,
        "params": params or {},
    }
    try:
        response = requests.post(
            server_url,
            headers=build_headers(baidu_map_ak),
            json=payload,
            timeout=(10, 60),
        )
    except requests.RequestException as exc:
        raise McpCallError(f"MCP request failed: {exc}") from exc

    body = safe_json(response)
    if response.status_code != 200:
        raise McpCallError(extract_error_message(body, f"MCP request failed: HTTP {response.status_code}"))
    if isinstance(body.get("error"), (dict, str)):
        raise McpCallError(extract_error_message(body, "MCP request returned an error"))
    result = body.get("result")
    if not isinstance(result, dict):
        raise McpCallError("MCP response missing result object")
    return result


def call_mcp_tool(credentials: dict, tool_name: str, arguments: dict[str, Any]) -> dict[str, Any]:
    result = call_mcp(
        credentials,
        "tools/call",
        {
            "name": tool_name,
            "arguments": arguments,
        },
    )
    if result.get("isError") is True:
        structured = extract_structured_result(result)
        raise McpCallError(extract_error_message(structured, structured.get("summary") or f"MCP tool {tool_name} returned an error"))
    return extract_structured_result(result)


def list_mcp_tools(credentials: dict) -> set[str]:
    result = call_mcp(credentials, "tools/list")
    raw_tools = result.get("tools")
    if not isinstance(raw_tools, list):
        return set()
    names = set()
    for item in raw_tools:
        if isinstance(item, dict):
            name = item.get("name")
            if isinstance(name, str) and name.strip():
                names.add(name.strip())
    return names


def extract_structured_result(result: dict[str, Any]) -> dict[str, Any]:
    content = result.get("content")
    if isinstance(content, list):
        for item in content:
            if not isinstance(item, dict):
                continue
            json_value = item.get("json")
            if isinstance(json_value, dict):
                return json_value
            text_value = item.get("text")
            if isinstance(text_value, str) and text_value.strip():
                raw_text = text_value.strip()
                try:
                    parsed = json.loads(raw_text)
                    if isinstance(parsed, dict):
                        return parsed
                except json.JSONDecodeError:
                    pass
                return {"summary": raw_text, "raw_text": raw_text}
    structured = result.get("structuredContent")
    if isinstance(structured, dict):
        return structured
    if result:
        return result
    return {}


def as_list(value: Any) -> list[Any]:
    if isinstance(value, list):
        return value
    if value in (None, ""):
        return []
    return [value]


def as_string(value: Any) -> str:
    if value is None:
        return ""
    return str(value)
