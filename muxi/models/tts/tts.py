from collections.abc import Generator
from io import BytesIO
from typing import Optional

import requests
from pydub import AudioSegment

from dify_plugin.errors.model import (
    CredentialsValidateFailedError,
    InvokeAuthorizationError,
    InvokeBadRequestError,
    InvokeConnectionError,
    InvokeError,
    InvokeRateLimitError,
    InvokeServerUnavailableError,
)
from dify_plugin.interfaces.model.tts_model import TTSModel

ENDPOINT_URL = "https://ai.gitee.com/v1/audio/speech"
DEFAULT_PROMPT_AUDIO_URL = "https://gitee.com/realhugh/imgs/raw/master/jay_prompt.wav"
DEFAULT_PROMPT_TEXT = "对我来讲是一种荣幸，但是也是压力蛮大的。不过我觉得是一种呃很好的一个挑战。"


class MuxiTTSModel(TTSModel):

    def _invoke(
        self, model: str, tenant_id: str, credentials: dict,
        content_text: str, voice: str, user: Optional[str] = None,
    ) -> any:
        return self._tts_invoke_streaming(model=model, credentials=credentials, content_text=content_text, voice=voice)

    def validate_credentials(self, model: str, credentials: dict) -> None:
        try:
            b"".join(self._tts_invoke_streaming(
                model=model,
                credentials=credentials,
                content_text="Hello Dify!",
                voice=self._get_model_default_voice(model, credentials),
            ))
        except Exception as ex:
            raise CredentialsValidateFailedError(str(ex))

    def _tts_invoke_streaming(self, model: str, credentials: dict, content_text: str, voice: str) -> Generator[bytes, None, None]:
        try:
            headers = {"Content-Type": "application/json"}
            api_key = credentials.get("api_key")
            if api_key:
                headers["Authorization"] = f"Bearer {api_key}"

            payload = {
                "model": model,
                "input": content_text,
                "prompt_audio_url": credentials.get("tts_prompt_audio_url") or DEFAULT_PROMPT_AUDIO_URL,
                "prompt_text": credentials.get("tts_prompt_text") or DEFAULT_PROMPT_TEXT,
            }

            with requests.post(ENDPOINT_URL, headers=headers, json=payload, stream=True, timeout=120) as response:
                if response.status_code != 200:
                    raise InvokeBadRequestError(response.text)

                wav_bytes = b""
                for chunk in response.iter_content(chunk_size=1024):
                    if chunk:
                        wav_bytes += chunk

                try:
                    audio = AudioSegment.from_file(BytesIO(wav_bytes), format="wav")
                    buffer = BytesIO()
                    audio.export(buffer, format="mp3")
                    buffer.seek(0)
                    while True:
                        chunk = buffer.read(1024)
                        if not chunk:
                            break
                        yield chunk
                except Exception:
                    yield wav_bytes

        except InvokeBadRequestError:
            raise
        except Exception as ex:
            raise InvokeBadRequestError(str(ex))

    def get_tts_model_voices(self, model: str, credentials: dict, language: Optional[str] = None) -> list | None:
        model_schema = self.get_model_schema(model, credentials)
        props = getattr(model_schema, "model_properties", {}) if model_schema else {}
        raw = props.get("voices")

        if isinstance(raw, list):
            voices = []
            for item in raw:
                if not isinstance(item, dict):
                    continue
                name = str(item.get("name") or item.get("mode") or "").strip()
                value = str(item.get("mode") or item.get("name") or "").strip()
                if not name or not value:
                    continue
                lang = item.get("language")
                if language and lang:
                    if isinstance(lang, (list, tuple)) and language not in lang:
                        continue
                    if isinstance(lang, str) and language not in lang:
                        continue
                voices.append({"name": name, "value": value})
            if voices:
                return voices

        dv = self._get_model_default_voice(model, credentials) or "default"
        return [{"name": str(dv), "value": str(dv)}]

    @property
    def _invoke_error_mapping(self) -> dict[type[InvokeError], list[type[Exception]]]:
        return {
            InvokeConnectionError: [requests.exceptions.ConnectionError, requests.exceptions.Timeout],
            InvokeServerUnavailableError: [requests.exceptions.HTTPError],
            InvokeRateLimitError: [],
            InvokeAuthorizationError: [],
            InvokeBadRequestError: [requests.exceptions.RequestException, ValueError],
        }
