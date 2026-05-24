from collections.abc import Generator
from typing import Any

from dify_plugin import Tool
from dify_plugin.entities.tool import ToolInvokeMessage

from .baidu_map_common import (
    MCP_TOOL_GEOCODE,
    MCP_TOOL_REVERSE_GEOCODE,
    MCP_TOOL_WEATHER,
    McpCallError,
    as_list,
    as_string,
    call_mcp_tool,
)


def _is_coordinate_location(value: str) -> bool:
    parts = [part.strip() for part in value.split(",")]
    if len(parts) != 2:
        return False
    try:
        longitude = float(parts[0])
        latitude = float(parts[1])
    except ValueError:
        return False
    return -180 <= longitude <= 180 and -90 <= latitude <= 90


def _is_district_id(value: str) -> bool:
    return value.isdigit() and len(value) == 6


def _split_location(location: str) -> tuple[float, float]:
    longitude, latitude = [part.strip() for part in location.split(",", 1)]
    return float(longitude), float(latitude)


def _extract_location(value: Any) -> str:
    if isinstance(value, str):
        return value.strip()
    if not isinstance(value, dict):
        return ""

    longitude = value.get("lng")
    latitude = value.get("lat")
    if longitude is None:
        longitude = value.get("longitude")
    if latitude is None:
        latitude = value.get("latitude")
    if longitude is None or latitude is None:
        return ""
    return f"{longitude},{latitude}"


def _iter_dicts(value: Any):
    if isinstance(value, dict):
        yield value
        for nested in value.values():
            yield from _iter_dicts(nested)
    elif isinstance(value, list):
        for item in value:
            yield from _iter_dicts(item)


def _extract_district_id(value: Any) -> str:
    for item in _iter_dicts(value):
        for key in ("district_id", "adcode", "ad_code"):
            district_id = as_string(item.get(key)).strip()
            if district_id:
                return district_id
    return ""


def _extract_location_from_any(value: Any) -> str:
    for item in _iter_dicts(value):
        location = _extract_location(item.get("location") or item)
        if location:
            return location
    return ""


def _reverse_geocode_district_id(credentials: dict, location: str) -> str:
    if not _is_coordinate_location(location):
        return ""

    longitude, latitude = _split_location(location)
    result = call_mcp_tool(
        credentials,
        MCP_TOOL_REVERSE_GEOCODE,
        {"longitude": longitude, "latitude": latitude},
    )
    return _extract_district_id(result)


def _build_weather_arguments(credentials: dict, region: str) -> dict[str, str]:
    if _is_coordinate_location(region):
        return {"location": region}

    geocode_result = call_mcp_tool(credentials, MCP_TOOL_GEOCODE, {"address": region})
    district_id = _extract_district_id(geocode_result)
    if district_id:
        return {"district_id": district_id}

    location = _extract_location_from_any(geocode_result)
    if location:
        district_id = _reverse_geocode_district_id(credentials, location)
        if district_id:
            return {"district_id": district_id}
        return {"location": location}

    raise McpCallError(f"could not resolve region to district_id or location: {region}")


def _call_weather_tool(credentials: dict, arguments: dict[str, Any]) -> dict[str, Any]:
    return call_mcp_tool(credentials, MCP_TOOL_WEATHER, arguments)


def _get_weather_result(result: dict[str, Any]) -> dict[str, Any]:
    nested_result = result.get("result")
    if isinstance(nested_result, dict):
        return nested_result
    return result


def _format_now_weather(now: dict[str, Any]) -> str:
    text = as_string(now.get("text") or now.get("weather") or now.get("condition")).strip()
    wind_dir = as_string(now.get("wind_dir")).strip()
    wind_class = as_string(now.get("wind_class")).strip()
    humidity = as_string(now.get("rh") or now.get("humidity")).strip()

    parts = []
    if text:
        parts.append(text)
    if wind_dir or wind_class:
        parts.append(f"{wind_dir}{wind_class}".strip())
    if humidity:
        parts.append(f"湿度{humidity}%")
    return "，".join(parts)


def _normalize_weather_result(result: dict[str, Any]) -> dict[str, Any]:
    weather_result = _get_weather_result(result)
    now = weather_result.get("now")
    if not isinstance(now, dict):
        now = {}

    forecasts = weather_result.get("forecasts")
    if not isinstance(forecasts, list):
        forecasts = weather_result.get("forecast")
    if not isinstance(forecasts, list):
        forecasts = []

    weather_text = as_string(
        result.get("weather_text")
        or result.get("weather")
        or result.get("summary")
        or _format_now_weather(now)
    )
    temperature = as_string(
        result.get("temperature")
        or now.get("temp")
        or now.get("temperature")
    )

    error_message = as_string(result.get("error_message"))
    status = result.get("status")
    message = result.get("message")
    if status not in (None, 0, "0") and not error_message:
        error_message = as_string(message or f"weather request failed: status {status}")

    return {
        "weather_text": weather_text,
        "temperature": temperature,
        "forecast": forecasts,
        "error_message": error_message,
    }


class WeatherTool(Tool):
    def _emit_result(self, result: dict[str, Any]) -> Generator[ToolInvokeMessage, None, None]:
        payload = _normalize_weather_result(result)
        weather_text = payload["weather_text"]
        temperature = payload["temperature"]
        forecast = as_list(payload["forecast"])
        error_message = payload["error_message"]
        payload["forecast"] = forecast
        yield self.create_json_message(payload)
        yield self.create_variable_message("weather_text", weather_text)
        yield self.create_variable_message("temperature", temperature)
        yield self.create_variable_message("forecast", forecast)
        yield self.create_variable_message("error_message", error_message)

    def _invoke(self, tool_parameters: dict) -> Generator[ToolInvokeMessage, None, None]:
        district_id = as_string(tool_parameters.get("district_id")).strip()
        region = as_string(tool_parameters.get("region")).strip()
        if district_id:
            if not _is_district_id(district_id):
                yield from self._emit_result(
                    {"weather_text": "", "temperature": "", "forecast": [], "error_message": "district_id must be a 6 digit administrative code"}
                )
                return
            region = district_id
        if not region:
            yield from self._emit_result({"weather_text": "", "temperature": "", "forecast": [], "error_message": "region is required"})
            return

        try:
            arguments = {"district_id": district_id} if district_id else _build_weather_arguments(self.runtime.credentials, region)
            result = _call_weather_tool(self.runtime.credentials, arguments)
            yield from self._emit_result(result)
        except McpCallError as exc:
            yield from self._emit_result({"weather_text": "", "temperature": "", "forecast": [], "error_message": str(exc)})
        except Exception as exc:
            yield from self._emit_result({"weather_text": "", "temperature": "", "forecast": [], "error_message": str(exc)})
