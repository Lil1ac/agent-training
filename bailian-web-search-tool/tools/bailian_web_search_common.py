from __future__ import annotations

import asyncio
import json
import threading
from typing import Any
from urllib.parse import urlsplit, urlunsplit

MCP_TOOL_WEB_SEARCH = "websearch"
MCP_TOOL_NAME_CANDIDATES = ("websearch", "web_search", "search")
OFFICIAL_MCP_URL = "https://dashscope.aliyuncs.com/api/v1/mcps/WebSearch/mcp"


class McpCallError(Exception):
    pass


def normalize_server_url(url: str) -> str:
    value = str(url or "").strip()
    if value.endswith("/"):
        value = value[:-1]
    if not value:
        return value

    parts = urlsplit(value)
    if parts.netloc.lower() != "dashscope.aliyuncs.com":
        raise McpCallError("only official Bailian WebSearch MCP URL is supported")
    path = parts.path
    if path.endswith("/sse"):
        path = f"{path[:-4]}/mcp"
    if path != "/api/v1/mcps/WebSearch/mcp":
        raise McpCallError(f"only official Bailian WebSearch MCP URL is supported, for example {OFFICIAL_MCP_URL}")
    return urlunsplit((parts.scheme or "https", parts.netloc, path, parts.query, parts.fragment))


def _mcp_result_to_dict(result: Any) -> dict[str, Any]:
    structured = getattr(result, "structured_content", None) or getattr(result, "structuredContent", None)
    if isinstance(structured, dict):
        return structured

    content = getattr(result, "content", None)
    if isinstance(content, list):
        for block in content:
            if isinstance(block, dict):
                json_value = block.get("json")
                if isinstance(json_value, dict):
                    return json_value
                text = block.get("text")
            else:
                text = getattr(block, "text", None)
                model_dump = getattr(block, "model_dump", None)
                if callable(model_dump):
                    dumped = model_dump()
                    if isinstance(dumped, dict):
                        json_value = dumped.get("json")
                        if isinstance(json_value, dict):
                            return json_value
                        text = dumped.get("text") or text
            if isinstance(text, str) and text.strip():
                raw_text = text.strip()
                try:
                    parsed = json.loads(raw_text)
                    if isinstance(parsed, dict):
                        return parsed
                    if isinstance(parsed, list):
                        return {"results": parsed}
                except json.JSONDecodeError:
                    pass
                return {"summary": raw_text, "raw_text": raw_text}

    if isinstance(result, dict):
        return result
    text = as_string(result).strip()
    return {"summary": text, "raw_text": text} if text else {}


async def _call_mcp_tool_async(server_url: str, api_key: str, query: str) -> dict[str, Any]:
    from fastmcp import Client
    from fastmcp.client.transports import StreamableHttpTransport

    transport = StreamableHttpTransport(
        url=server_url,
        headers={"Authorization": f"Bearer {api_key}"},
    )
    async with Client(transport=transport) as client:
        tool_name = await _resolve_tool_name(client)
        result = await client.call_tool(tool_name, {"query": query})
    return _mcp_result_to_dict(result)


async def _resolve_tool_name(client: Any) -> str:
    list_tools = getattr(client, "list_tools", None)
    if not callable(list_tools):
        return MCP_TOOL_WEB_SEARCH

    tools = await list_tools()
    names: list[str] = []
    for tool in tools or []:
        if isinstance(tool, dict):
            name = tool.get("name")
        else:
            name = getattr(tool, "name", None)
        if isinstance(name, str) and name.strip():
            names.append(name.strip())

    if not names:
        return MCP_TOOL_WEB_SEARCH
    for candidate in MCP_TOOL_NAME_CANDIDATES:
        if candidate in names:
            return candidate
    return names[0]


def _run_async(coro):
    try:
        asyncio.get_running_loop()
    except RuntimeError:
        return asyncio.run(coro)

    result_holder: dict[str, Any] = {}
    error_holder: dict[str, BaseException] = {}

    def runner():
        try:
            result_holder["value"] = asyncio.run(coro)
        except BaseException as exc:
            error_holder["error"] = exc

    thread = threading.Thread(target=runner)
    thread.start()
    thread.join()
    if "error" in error_holder:
        raise error_holder["error"]
    return result_holder.get("value")


def call_bailian_web_search(credentials: dict, query: str) -> dict[str, Any]:
    api_key = str(credentials.get("dashscope_api_key") or "").strip()
    server_url = normalize_server_url(str(credentials.get("mcp_server_url") or OFFICIAL_MCP_URL))
    if not server_url:
        raise McpCallError("mcp_server_url is required")
    if not api_key:
        raise McpCallError("dashscope_api_key is required")
    if not query:
        raise McpCallError("query is required")

    try:
        result = _run_async(_call_mcp_tool_async(server_url, api_key, query))
    except Exception as exc:
        raise McpCallError(f"MCP request failed: {exc}") from exc

    if not isinstance(result, dict):
        return {"results": [], "summary": as_string(result), "raw_result": result, "error_message": ""}
    return {**result, "error_message": as_string(result.get("error_message"))}



def as_string(value: Any) -> str:
    if value is None:
        return ""
    return str(value)
