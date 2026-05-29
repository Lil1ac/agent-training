from dify_plugin import ToolProvider
from dify_plugin.errors.tool import ToolProviderCredentialValidationError

from .amap_map_common import McpCallError, normalize_server_url


class AmapMapToolProvider(ToolProvider):
    def validate_credentials(self, credentials: dict) -> None:
        mcp_server_url = str(credentials.get("mcp_server_url") or "").strip()
        api_key = str(credentials.get("amap_maps_api_key") or "").strip()
        if not mcp_server_url:
            raise ToolProviderCredentialValidationError("mcp_server_url is required")
        if not api_key:
            raise ToolProviderCredentialValidationError("amap_maps_api_key is required")
        try:
            normalize_server_url(mcp_server_url, api_key)
        except McpCallError as exc:
            raise ToolProviderCredentialValidationError(str(exc)) from exc
