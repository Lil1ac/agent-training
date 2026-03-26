from collections.abc import Generator
from io import BytesIO
from typing import Optional

import requests
from pydub import AudioSegment

from dify_plugin.errors.model import CredentialsValidateFailedError, InvokeBadRequestError
from dify_plugin.interfaces.model.tts_model import TTSModel

ENDPOINT_URL = "https://ai.gitee.com/v1/audio/speech"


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
            payload = {"model": model, "input": content_text}

            with requests.post(ENDPOINT_URL, headers=headers, json=payload, stream=True) as response:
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
