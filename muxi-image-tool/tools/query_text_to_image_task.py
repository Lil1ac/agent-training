import logging
from collections.abc import Generator

import requests
from dify_plugin import Tool
from dify_plugin.entities.tool import ToolInvokeMessage

from .muxi_image_common import (
    build_auth_headers,
    extract_error_message,
    extract_image_urls,
    normalize_status,
    safe_json,
)

logger = logging.getLogger(__name__)


class QueryTextToImageTaskTool(Tool):
    def _invoke(self, tool_parameters: dict) -> Generator[ToolInvokeMessage, None, None]:
        api_key = str(self.runtime.credentials.get("api_key") or "").strip()
        get_url = str(tool_parameters.get("get_url") or "").strip()

        if not get_url:
            yield self.create_json_message(
                {
                    "status": "failure",
                    "image_urls": [],
                    "error_message": "get_url is required",
                    "raw_output": {},
                }
            )
            return

        try:
            response = requests.get(
                get_url,
                headers=build_auth_headers(api_key),
                timeout=(10, 120),
            )
            payload = safe_json(response)
            if response.status_code != 200:
                error_message = extract_error_message(payload, f"query task failed: HTTP {response.status_code}")
                yield self.create_json_message(
                    {
                        "status": "failure",
                        "image_urls": [],
                        "error_message": error_message,
                        "raw_output": payload.get("output", payload),
                    }
                )
                return

            status = normalize_status(payload.get("status"))
            raw_output = payload.get("output")
            image_urls = extract_image_urls(raw_output if raw_output is not None else payload)
            error_message = ""
            if status in {"failure", "cancelled"}:
                error_message = extract_error_message(payload, f"task status is {status}")

            yield self.create_json_message(
                {
                    "status": status,
                    "image_urls": image_urls if status == "success" else [],
                    "error_message": error_message,
                    "raw_output": raw_output if raw_output is not None else payload,
                }
            )
        except requests.RequestException as exc:
            logger.exception("Query text-to-image task request failed")
            yield self.create_json_message(
                {
                    "status": "failure",
                    "image_urls": [],
                    "error_message": f"query task failed: {exc}",
                    "raw_output": {},
                }
            )
        except Exception as exc:
            logger.exception("Query text-to-image task failed")
            yield self.create_json_message(
                {
                    "status": "failure",
                    "image_urls": [],
                    "error_message": str(exc),
                    "raw_output": {},
                }
            )
