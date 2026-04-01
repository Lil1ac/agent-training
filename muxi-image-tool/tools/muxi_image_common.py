from typing import Any

import requests

ENDPOINT_URL = "https://ai.gitee.com/v1"
SYNC_IMAGE_GENERATIONS_PATH = "/images/generations"
DEFAULT_MODEL = "FLUX.1-dev"
DEFAULT_SIZE = "1024x1024"
DEFAULT_RESPONSE_FORMAT = "url"


def build_auth_headers(api_key: str | None) -> dict[str, str]:
    headers = {"Content-Type": "application/json"}
    if api_key:
        headers["Authorization"] = f"Bearer {api_key}"
    return headers


def safe_json(response: requests.Response) -> dict[str, Any]:
    try:
        data = response.json()
        if isinstance(data, dict):
            return data
    except Exception:
        pass
    return {}


def extract_error_message(payload: dict[str, Any], fallback: str) -> str:
    if not payload:
        return fallback

    for key in ("error_message", "message", "detail", "error"):
        value = payload.get(key)
        if isinstance(value, str) and value.strip():
            return value.strip()
        if isinstance(value, dict):
            nested = value.get("message")
            if isinstance(nested, str) and nested.strip():
                return nested.strip()

    output = payload.get("output")
    if isinstance(output, dict):
        for key in ("error_message", "message", "detail", "error"):
            value = output.get(key)
            if isinstance(value, str) and value.strip():
                return value.strip()

    return fallback

