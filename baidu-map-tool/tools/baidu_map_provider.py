from dify_plugin import ToolProvider
from dify_plugin.errors.tool import ToolProviderCredentialValidationError

from .baidu_map_common import McpCallError, list_mcp_tools


class BaiduMapToolProvider(ToolProvider):
    def validate_credentials(self, credentials: dict) -> None:
        if not str(credentials.get("mcp_server_url") or "").strip():
            raise ToolProviderCredentialValidationError("mcp_server_url is required")
        if not str(credentials.get("baidu_map_ak") or "").strip():
            raise ToolProviderCredentialValidationError("baidu_map_ak is required")
        try:
            list_mcp_tools(credentials)
        except McpCallError as exc:
            raise ToolProviderCredentialValidationError(f"credentials validation failed: {exc}") from exc
