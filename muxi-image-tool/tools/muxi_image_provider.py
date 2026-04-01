import requests
from dify_plugin import ToolProvider
from dify_plugin.errors.tool import ToolProviderCredentialValidationError

from .muxi_image_common import ENDPOINT_URL, build_auth_headers, extract_error_message, safe_json


class MuxiImageToolProvider(ToolProvider):
    def _validate_credentials(self, credentials: dict) -> None:
        api_key = str(credentials.get("api_key") or "").strip()
        if not api_key:
            raise ToolProviderCredentialValidationError("api_key is required")

        headers = build_auth_headers(api_key)
        url = f"{ENDPOINT_URL}/models?vendor=METAX&type=text2text"

        try:
            response = requests.get(url, headers=headers, timeout=(10, 30))
            if response.status_code != 200:
                payload = safe_json(response)
                msg = extract_error_message(payload, f"credentials validation failed: HTTP {response.status_code}")
                raise ToolProviderCredentialValidationError(msg)
        except ToolProviderCredentialValidationError:
            raise
        except requests.RequestException as exc:
            raise ToolProviderCredentialValidationError(f"credentials validation failed: {exc}") from exc
        except Exception as exc:
            raise ToolProviderCredentialValidationError(str(exc)) from exc
