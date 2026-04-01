import logging
from collections.abc import Generator
from typing import Any

import requests
from dify_plugin import Tool
from dify_plugin.entities.tool import ToolInvokeMessage

from .muxi_image_common import (
    DEFAULT_MODEL,
    DEFAULT_RESPONSE_FORMAT,
    DEFAULT_SIZE,
    ENDPOINT_URL,
    SYNC_IMAGE_GENERATIONS_PATH,
    build_auth_headers,
    extract_error_message,
    safe_json,
)

logger = logging.getLogger(__name__)


class SubmitTextToImageTaskTool(Tool):
    def _emit_result(self, result: dict[str, Any]) -> Generator[ToolInvokeMessage, None, None]:
        image_url = str(result.get("image_url") or "")
        image_b64 = str(result.get("image_b64") or "")
        created_at = str(result.get("created_at") or "")
        error_message = str(result.get("error_message") or "")
        image_urls = [image_url] if image_url else []

        payload = {
            "created_at": created_at,
            "image_url": image_url,
            "image_b64": image_b64,
            "image_urls": image_urls,
            "error_message": error_message,
        }

        # JSON output for compatibility with existing workflows.
        yield self.create_json_message(payload)
        # Explicit variable outputs for stable mapping in Dify output node.
        yield self.create_variable_message("image_url", image_url)
        yield self.create_variable_message("image_urls", image_urls)
        yield self.create_variable_message("image_b64", image_b64)
        yield self.create_variable_message("created_at", created_at)
        yield self.create_variable_message("error_message", error_message)

    def _invoke(self, tool_parameters: dict) -> Generator[ToolInvokeMessage, None, None]:
        api_key = str(self.runtime.credentials.get("api_key") or "").strip()
        model = str(tool_parameters.get("model") or DEFAULT_MODEL).strip()
        prompt = str(tool_parameters.get("prompt") or "").strip()
        size = str(tool_parameters.get("size") or DEFAULT_SIZE).strip() or DEFAULT_SIZE
        user = tool_parameters.get("user")
        response_format = str(tool_parameters.get("response_format") or DEFAULT_RESPONSE_FORMAT).strip() or "url"
        image = tool_parameters.get("image")

        if response_format not in {"url", "b64_json"}:
            response_format = "url"

        if not prompt:
            yield from self._emit_result(
                {
                    "created_at": "",
                    "image_url": "",
                    "image_b64": "",
                    "error_message": "prompt is required",
                }
            )
            return

        payload: dict[str, Any] = {
            "model": model,
            "prompt": prompt,
            "size": size,
            "n": 1,
            "response_format": response_format,
        }
        if image is not None and str(image).strip():
            payload["image"] = str(image).strip()
        if user is not None and str(user).strip():
            payload["user"] = str(user).strip()

        try:
            response = requests.post(
                f"{ENDPOINT_URL}{SYNC_IMAGE_GENERATIONS_PATH}",
                headers=build_auth_headers(api_key),
                json=payload,
                timeout=(10, 180),
            )
            response_payload = safe_json(response)

            if response.status_code != 200:
                error_message = extract_error_message(
                    response_payload, f"sync generation failed: HTTP {response.status_code}"
                )
                yield from self._emit_result(
                    {
                        "created_at": "",
                        "image_url": "",
                        "image_b64": "",
                        "error_message": error_message,
                    }
                )
                return

            data_list = response_payload.get("data")
            image_url = ""
            image_b64 = ""
            if isinstance(data_list, list):
                for item in data_list:
                    if isinstance(item, dict):
                        url = item.get("url")
                        if not image_url and isinstance(url, str) and url.strip():
                            image_url = url.strip()
                        b64 = item.get("b64_json")
                        if not image_b64 and isinstance(b64, str) and b64.strip():
                            image_b64 = b64.strip()

            if not image_url and not image_b64:
                yield from self._emit_result(
                    {
                        "created_at": str(response_payload.get("created") or ""),
                        "image_url": "",
                        "image_b64": "",
                        "error_message": "sync generation succeeded but no image data was returned",
                    }
                )
                return

            yield from self._emit_result(
                {
                    "created_at": str(response_payload.get("created") or ""),
                    "image_url": image_url,
                    "image_b64": image_b64,
                    "error_message": "",
                }
            )
        except requests.RequestException as exc:
            logger.exception("Submit text-to-image task request failed")
            yield from self._emit_result(
                {
                    "created_at": "",
                    "image_url": "",
                    "image_b64": "",
                    "error_message": f"submit task failed: {exc}",
                }
            )
        except Exception as exc:
            logger.exception("Submit text-to-image task failed")
            yield from self._emit_result(
                {
                    "created_at": "",
                    "image_url": "",
                    "image_b64": "",
                    "error_message": str(exc),
                }
            )
