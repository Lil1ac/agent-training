from __future__ import annotations

import itertools
import json
from typing import Any
from urllib.parse import parse_qsl, urlencode, urljoin, urlsplit, urlunsplit

import requests

MCP_TOOL_TEXT_SEARCH = "maps_text_search"
MCP_TOOL_GEOCODE = "maps_geo"
MCP_TOOL_WEATHER = "maps_weather"
MCP_TOOL_BICYCLING = "maps_bicycling"
MCP_TOOL_WALKING = "maps_direction_walking"
MCP_TOOL_DRIVING = "maps_direction_driving"
MCP_TOOL_TRANSIT = "maps_direction_transit_integrated"
REQUIRED_MCP_TOOLS = {
    MCP_TOOL_TEXT_SEARCH,
    MCP_TOOL_GEOCODE,
    MCP_TOOL_WEATHER,
    MCP_TOOL_DRIVING,
}

_request_ids = itertools.count(1)


class McpCallError(Exception):
    pass


def _is_amap_url(parts) -> bool:
    return parts.netloc.lower() == "mcp.amap.com"


def normalize_server_url(url: str, amap_maps_api_key: str | None = None) -> str:
    value = str(url or "").strip()
    if value.endswith("/"):
        value = value[:-1]
    if not value:
        return value

    parts = urlsplit(value)
    if not _is_amap_url(parts):
        raise McpCallError("only official Amap MCP URL is supported, for example https://mcp.amap.com/mcp")
    query_pairs = parse_qsl(parts.query, keep_blank_values=True)
    api_key = str(amap_maps_api_key or "").strip()
    has_non_empty_key = any(key == "key" and str(query_value).strip() for key, query_value in query_pairs)
    if api_key and not has_non_empty_key:
        query_pairs = [(key, query_value) for key, query_value in query_pairs if key != "key"]
        query_pairs.append(("key", api_key))
    return urlunsplit((parts.scheme, parts.netloc, parts.path, urlencode(query_pairs), parts.fragment))


def build_headers(server_url: str, amap_maps_api_key: str, accept: str = "application/json, text/event-stream") -> dict[str, str]:
    return {
        "Content-Type": "application/json",
        "Accept": accept,
        "MCP-Protocol-Version": "2025-03-26",
    }


def safe_json(response: requests.Response) -> dict[str, Any]:
    try:
        payload = response.json()
        if isinstance(payload, dict):
            return payload
    except Exception:
        pass
    return {}


def _read_sse_event(lines) -> tuple[str, str] | None:
    event = ""
    data_parts: list[str] = []
    for line in lines:
        if isinstance(line, bytes):
            line = line.decode("utf-8")
        line = str(line)
        if line == "":
            if event or data_parts:
                return event, "\n".join(data_parts)
            continue
        if line.startswith("event:"):
            event = line[len("event:"):].strip()
        elif line.startswith("data:"):
            data_parts.append(line[len("data:"):].strip())
    if event or data_parts:
        return event, "\n".join(data_parts)
    return None


def _parse_json_object(value: str) -> dict[str, Any]:
    try:
        parsed = json.loads(value)
        if isinstance(parsed, dict):
            return parsed
    except json.JSONDecodeError:
        pass
    return {}


def _extract_endpoint_from_event(server_url: str, event_name: str, data: str) -> str:
    if event_name not in ("", "endpoint", "message"):
        return ""
    payload = _parse_json_object(data)
    endpoint_value = ""
    if payload:
        endpoint_value = as_string(
            payload.get("endpoint")
            or payload.get("message_endpoint")
            or payload.get("messageEndpoint")
            or payload.get("url")
        ).strip()
        session_id = as_string(payload.get("sessionId") or payload.get("session_id")).strip()
        if not endpoint_value and session_id:
            endpoint_value = f"messages?sessionId={session_id}"
    else:
        endpoint_value = data.strip()

    if not endpoint_value:
        return ""
    if not endpoint_value.startswith(("http://", "https://", "/")) and not endpoint_value.startswith("messages"):
        return ""
    return urljoin(server_url, endpoint_value)


def _raise_if_sse_error(event_name: str, data: str) -> None:
    if event_name != "error":
        return
    payload = _parse_json_object(data)
    raise McpCallError(extract_error_message(payload, data or "MCP SSE returned an error"))


def _call_sse_mcp(server_url: str, api_key: str, payload: dict[str, Any]) -> dict[str, Any]:
    try:
        response = requests.get(
            server_url,
            headers=build_headers(server_url, api_key, accept="text/event-stream"),
            stream=True,
            timeout=(10, 60),
        )
    except requests.RequestException as exc:
        raise McpCallError(f"MCP SSE connection failed: {exc}") from exc

    try:
        if response.status_code != 200:
            body = safe_json(response)
            raise McpCallError(extract_error_message(body, f"MCP SSE connection failed: HTTP {response.status_code}"))

        lines = response.iter_lines(decode_unicode=True)
        endpoint = ""
        while not endpoint:
            event = _read_sse_event(lines)
            if event is None:
                raise McpCallError("MCP SSE endpoint event missing")
            event_name, data = event
            _raise_if_sse_error(event_name, data)
            endpoint = _extract_endpoint_from_event(server_url, event_name, data)

        try:
            post_response = requests.post(
                endpoint,
                headers=build_headers(server_url, api_key, accept="application/json, text/event-stream"),
                json=payload,
                timeout=(10, 60),
            )
        except requests.RequestException as exc:
            raise McpCallError(f"MCP message post failed: {exc}") from exc

        post_body = safe_json(post_response)
        if post_response.status_code not in (200, 202, 204):
            raise McpCallError(extract_error_message(post_body, f"MCP message post failed: HTTP {post_response.status_code}"))

        expected_id = payload.get("id")
        while True:
            event = _read_sse_event(lines)
            if event is None:
                raise McpCallError("MCP SSE response event missing")
            _event_name, data = event
            if not data:
                continue
            try:
                message = json.loads(data)
            except json.JSONDecodeError:
                continue
            if message.get("id") != expected_id:
                continue
            if isinstance(message.get("error"), (dict, str)):
                raise McpCallError(extract_error_message(message, "MCP request returned an error"))
            result = message.get("result")
            if not isinstance(result, dict):
                raise McpCallError("MCP response missing result object")
            return result
    finally:
        response.close()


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
    for key in ("error_message", "message", "detail", "info"):
        value = payload.get(key)
        if isinstance(value, str) and value.strip():
            return value.strip()
    return fallback


def call_mcp(credentials: dict, method: str, params: dict[str, Any] | None = None) -> dict[str, Any]:
    api_key = str(credentials.get("amap_maps_api_key") or "").strip()
    server_url = normalize_server_url(str(credentials.get("mcp_server_url") or ""), api_key)
    if not server_url:
        raise McpCallError("mcp_server_url is required")
    if not api_key:
        raise McpCallError("amap_maps_api_key is required")

    payload = {
        "jsonrpc": "2.0",
        "id": next(_request_ids),
        "method": method,
        "params": params or {},
    }
    try:
        response = requests.post(
            server_url,
            headers=build_headers(server_url, api_key, accept="application/json, text/event-stream"),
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
    result = call_mcp(credentials, "tools/call", {"name": tool_name, "arguments": arguments})
    if result.get("isError") is True:
        structured = extract_structured_result(result)
        raise McpCallError(
            extract_error_message(structured, structured.get("summary") or f"MCP tool {tool_name} returned an error")
        )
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


def first_dict(value: Any) -> dict[str, Any]:
    if isinstance(value, dict):
        return value
    if isinstance(value, list) and value and isinstance(value[0], dict):
        return value[0]
    return {}
