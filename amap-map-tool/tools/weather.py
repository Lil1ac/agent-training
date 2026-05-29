from collections.abc import Generator
from typing import Any

from dify_plugin import Tool
from dify_plugin.entities.tool import ToolInvokeMessage

from .amap_map_common import MCP_TOOL_WEATHER, McpCallError, as_list, as_string, call_mcp_tool, first_dict


def _first_forecast_cast(forecasts: list[Any]) -> dict[str, Any]:
    for forecast in forecasts:
        if not isinstance(forecast, dict):
            continue
        casts = forecast.get("casts")
        if isinstance(casts, list) and casts and isinstance(casts[0], dict):
            return casts[0]
        return forecast
    return {}


def _format_forecast_weather(cast: dict[str, Any]) -> str:
    day_weather = as_string(cast.get("dayweather") or cast.get("dayWeather")).strip()
    night_weather = as_string(cast.get("nightweather") or cast.get("nightWeather")).strip()
    if day_weather and night_weather and day_weather != night_weather:
        return f"{day_weather}转{night_weather}"
    return day_weather or night_weather


def _format_forecast_temperature(cast: dict[str, Any]) -> str:
    day_temp = as_string(cast.get("daytemp") or cast.get("dayTemp")).strip()
    night_temp = as_string(cast.get("nighttemp") or cast.get("nightTemp")).strip()
    if day_temp and night_temp:
        return f"{night_temp}~{day_temp}"
    return day_temp or night_temp


def _normalize_weather_result(result: dict[str, Any]) -> dict[str, Any]:
    live = first_dict(result.get("lives") or result.get("live") or result.get("result"))
    if not live:
        live = result
    forecasts = as_list(result.get("forecasts") or result.get("forecast") or live.get("casts"))
    weather_text = as_string(result.get("weather_text") or live.get("weather") or live.get("text") or result.get("summary"))
    temperature = as_string(result.get("temperature") or live.get("temperature") or live.get("temp"))
    first_cast = _first_forecast_cast(forecasts)
    if not weather_text and first_cast:
        weather_text = _format_forecast_weather(first_cast)
    if not temperature and first_cast:
        temperature = _format_forecast_temperature(first_cast)
    error_message = as_string(result.get("error_message"))
    status = result.get("status")
    info = result.get("info")
    if status not in (None, 0, "0", 1, "1") and not error_message:
        error_message = as_string(info or f"weather request failed: status {status}")
    return {
        "weather_text": weather_text,
        "temperature": temperature,
        "forecast": forecasts,
        "raw_result": result,
        "error_message": error_message,
    }


class WeatherTool(Tool):
    def _emit_result(self, result: dict[str, Any]) -> Generator[ToolInvokeMessage, None, None]:
        payload = _normalize_weather_result(result)
        yield self.create_json_message(payload)
        yield self.create_variable_message("weather_text", payload["weather_text"])
        yield self.create_variable_message("temperature", payload["temperature"])
        yield self.create_variable_message("forecast", payload["forecast"])
        yield self.create_variable_message("raw_result", payload["raw_result"])
        yield self.create_variable_message("error_message", payload["error_message"])

    def _invoke(self, tool_parameters: dict) -> Generator[ToolInvokeMessage, None, None]:
        city = as_string(tool_parameters.get("city")).strip()
        if not city:
            yield from self._emit_result({"error_message": "city is required"})
            return
        try:
            result = call_mcp_tool(self.runtime.credentials, MCP_TOOL_WEATHER, {"city": city})
            yield from self._emit_result(result)
        except McpCallError as exc:
            yield from self._emit_result({"error_message": str(exc)})
        except Exception as exc:
            yield from self._emit_result({"error_message": str(exc)})
