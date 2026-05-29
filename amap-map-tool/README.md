# Amap Map Tool

Dify tool plugin that wraps the official Amap Maps MCP server for place search, geocoding, route planning, and weather lookup.

Configure provider credentials in Dify:

- `mcp_server_url`: `https://mcp.amap.com/mcp`
- `amap_maps_api_key`: Amap Web Service API key

The plugin calls Streamable HTTP MCP through JSON-RPC `tools/list` and `tools/call`.
