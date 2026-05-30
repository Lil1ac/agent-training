# Bailian Web Search Tool

Dify tool plugin that wraps the official Alibaba Cloud Bailian WebSearch MCP server.

Provider credentials:

- `mcp_server_url`: `https://dashscope.aliyuncs.com/api/v1/mcps/WebSearch/mcp`
- `dashscope_api_key`: DashScope API Key from Alibaba Cloud Model Studio.

The plugin calls the Bailian WebSearch MCP server directly as an MCP client. It does not call a Qwen model.

The Dify-facing tool is named `web_search`; internally the plugin resolves the actual Bailian MCP tool name from `tools/list` and prefers `websearch`.
