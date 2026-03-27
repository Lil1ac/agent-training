import json
from collections.abc import Generator
from decimal import Decimal
from typing import Optional, Union, cast
from urllib.parse import urljoin

import requests
from dify_plugin import LargeLanguageModel
from dify_plugin.entities import I18nObject
from dify_plugin.entities.model import (
    AIModelEntity,
    DefaultParameterName,
    FetchFrom,
    ModelFeature,
    ModelPropertyKey,
    ModelType,
    ParameterRule,
    ParameterType,
    PriceConfig,
)
from dify_plugin.entities.model.llm import LLMMode, LLMResult, LLMResultChunk, LLMResultChunkDelta
from dify_plugin.entities.model.message import (
    AssistantPromptMessage,
    ImagePromptMessageContent,
    PromptMessage,
    PromptMessageContent,
    PromptMessageContentType,
    PromptMessageFunction,
    PromptMessageTool,
    SystemPromptMessage,
    ToolPromptMessage,
    UserPromptMessage,
)
from dify_plugin.errors.model import (
    CredentialsValidateFailedError,
    InvokeAuthorizationError,
    InvokeBadRequestError,
    InvokeConnectionError,
    InvokeError,
    InvokeRateLimitError,
    InvokeServerUnavailableError,
)

ENDPOINT_URL = "https://ai.gitee.com/v1"

# Gitee AI (OpenAI-compatible + vLLM) 支持的请求体参数白名单
_GITEE_AI_PARAMS = frozenset({
    "temperature", "top_p", "max_tokens", "frequency_penalty",
    "presence_penalty", "stop", "seed", "n", "logprobs",
    "top_logprobs", "response_format", "user", "stream",
    # vLLM 扩展参数
    "top_k", "repetition_penalty",
    # Qwen3 thinking 扩展
    "enable_thinking", "thinking_budget",
})

# 推理模型（always-think），不应发送 enable_thinking / thinking_budget
_REASONING_MODELS = frozenset({
    "DeepSeek-R1",
    "DeepSeek-R1-Distill-Qwen-32B", "DeepSeek-R1-Distill-Qwen-14B",
    "DeepSeek-R1-Distill-Qwen-7B", "DeepSeek-R1-Distill-Qwen-1.5B",
    "DeepSeek-Prover-V2-7B",
    "QwQ-32B", "QwQ-32B-Preview",
    "Fin-R1",
})


class MuxiLargeLanguageModel(LargeLanguageModel):

    def _invoke(
        self,
        model: str,
        credentials: dict,
        prompt_messages: list[PromptMessage],
        model_parameters: dict,
        tools: Optional[list[PromptMessageTool]] = None,
        stop: Optional[list[str]] = None,
        stream: bool = True,
        user: Optional[str] = None,
    ) -> Union[LLMResult, Generator]:
        self._add_custom_parameters(credentials, model, model_parameters, stream)
        return self._generate(
            model=model,
            credentials=credentials,
            prompt_messages=prompt_messages,
            model_parameters=model_parameters,
            tools=tools,
            stop=stop,
            stream=stream,
            user=user,
        )

    def _add_custom_parameters(self, credentials: dict, model: str, model_parameters: Optional[dict], stream: bool) -> None:
        credentials["endpoint_url"] = ENDPOINT_URL
        credentials["mode"] = LLMMode.CHAT.value
        if model_parameters is not None:
            model_parameters["stream"] = stream

        schema = self.get_model_schema(model, credentials)
        if schema and schema.features:
            if ModelFeature.TOOL_CALL in schema.features or ModelFeature.MULTI_TOOL_CALL in schema.features or ModelFeature.STREAM_TOOL_CALL in schema.features:
                credentials["function_calling_type"] = "tool_call"

    def get_num_tokens(
        self,
        model: str,
        credentials: dict,
        prompt_messages: list[PromptMessage],
        tools: Optional[list[PromptMessageTool]] = None,
    ) -> int:
        return self._num_tokens_from_messages(model, prompt_messages, tools, credentials)

    def validate_credentials(self, model: str, credentials: dict) -> None:
        try:
            self._add_custom_parameters(credentials, model, None, True)
            headers = {"Content-Type": "application/json"}
            api_key = credentials.get("api_key")
            if api_key:
                headers["Authorization"] = f"Bearer {api_key}"

            endpoint_url = credentials["endpoint_url"]
            if not endpoint_url.endswith("/"):
                endpoint_url += "/"

            data = {"model": model, "max_tokens": 5, "messages": [{"role": "user", "content": "ping"}]}
            url = urljoin(endpoint_url, "chat/completions")
            response = requests.post(url, headers=headers, json=data, timeout=(10, 300))

            if response.status_code != 200:
                raise CredentialsValidateFailedError(
                    f"Credentials validation failed with status code {response.status_code}"
                )

            json_result = response.json()
            if json_result.get("object", "") == "":
                json_result["object"] = "chat.completion"
            if "object" not in json_result or json_result["object"] != "chat.completion":
                raise CredentialsValidateFailedError(
                    "Credentials validation failed: invalid response object"
                )
        except CredentialsValidateFailedError:
            raise
        except Exception as ex:
            raise CredentialsValidateFailedError(str(ex)) from ex

    def get_customizable_model_schema(self, model: str, credentials: dict) -> AIModelEntity:
        features = []
        function_calling_type = credentials.get("function_calling_type", "no_call")
        if function_calling_type == "tool_call":
            features.append(ModelFeature.MULTI_TOOL_CALL)
            features.append(ModelFeature.STREAM_TOOL_CALL)

        return AIModelEntity(
            model=model,
            label=I18nObject(en_US=model),
            model_type=ModelType.LLM,
            fetch_from=FetchFrom.CUSTOMIZABLE_MODEL,
            features=features,
            model_properties={
                ModelPropertyKey.CONTEXT_SIZE: int(credentials.get("context_size", "4096")),
                ModelPropertyKey.MODE: LLMMode.CHAT.value,
            },
            parameter_rules=[
                ParameterRule(
                    name=DefaultParameterName.TEMPERATURE.value,
                    label=I18nObject(en_US="Temperature", zh_Hans="温度"),
                    type=ParameterType.FLOAT,
                    default=float(credentials.get("temperature", 0.7)),
                    min=0, max=2, precision=2,
                ),
                ParameterRule(
                    name=DefaultParameterName.TOP_P.value,
                    label=I18nObject(en_US="Top P", zh_Hans="Top P"),
                    type=ParameterType.FLOAT,
                    default=float(credentials.get("top_p", 1)),
                    min=0, max=1, precision=2,
                ),
                ParameterRule(
                    name=DefaultParameterName.FREQUENCY_PENALTY.value,
                    label=I18nObject(en_US="Frequency Penalty", zh_Hans="频率惩罚"),
                    type=ParameterType.FLOAT,
                    default=float(credentials.get("frequency_penalty", 0)),
                    min=-2, max=2,
                ),
                ParameterRule(
                    name=DefaultParameterName.MAX_TOKENS.value,
                    label=I18nObject(en_US="Max Tokens", zh_Hans="最大标记"),
                    type=ParameterType.INT,
                    default=512, min=1,
                    max=int(credentials.get("max_tokens", 4096)),
                ),
            ],
            pricing=PriceConfig(
                input=Decimal(credentials.get("input_price", 0)),
                output=Decimal(credentials.get("output_price", 0)),
                unit=Decimal(credentials.get("unit", 0)),
                currency=credentials.get("currency", "USD"),
            ),
        )

    def _generate(
        self,
        model: str,
        credentials: dict,
        prompt_messages: list[PromptMessage],
        model_parameters: dict,
        tools: Optional[list[PromptMessageTool]] = None,
        stop: Optional[list[str]] = None,
        stream: bool = True,
        user: Optional[str] = None,
    ) -> Union[LLMResult, Generator]:
        headers = {
            "Content-Type": "application/json",
            "Accept-Charset": "utf-8",
        }
        api_key = credentials.get("api_key")
        if api_key:
            headers["Authorization"] = f"Bearer {api_key}"

        endpoint_url = credentials["endpoint_url"]
        if not endpoint_url.endswith("/"):
            endpoint_url += "/"

        response_format = model_parameters.get("response_format")
        if response_format:
            if response_format == "json_schema":
                json_schema = model_parameters.get("json_schema")
                if not json_schema:
                    raise ValueError("Must define JSON Schema when the response format is json_schema")
                try:
                    schema = json.loads(json_schema)
                except Exception:
                    raise ValueError(f"not correct json_schema format: {json_schema}")
                model_parameters.pop("json_schema")
                model_parameters["response_format"] = {"type": "json_schema", "json_schema": schema}
            else:
                model_parameters["response_format"] = {"type": response_format}
        elif "json_schema" in model_parameters:
            del model_parameters["json_schema"]

        # 只保留 Gitee AI 支持的参数，丢弃前端 DSL 中的非标准字段
        api_params = {k: v for k, v in model_parameters.items() if k in _GITEE_AI_PARAMS}
        # 推理模型（DeepSeek-R1 等）自带 reasoning，不需要也不支持 enable_thinking
        if model in _REASONING_MODELS:
            api_params.pop("enable_thinking", None)
            api_params.pop("thinking_budget", None)

        data = {"model": model, "stream": stream, **api_params}
        endpoint_url = urljoin(endpoint_url, "chat/completions")
        data["messages"] = [self._convert_prompt_message_to_dict(m, credentials) for m in prompt_messages]

        function_calling_type = credentials.get("function_calling_type", "no_call")
        if tools:
            if function_calling_type == "tool_call":
                data["tool_choice"] = "auto"
                data["tools"] = [PromptMessageFunction(function=tool).model_dump() for tool in tools]

        if stop:
            data["stop"] = stop
        if user:
            data["user"] = user

        response = requests.post(endpoint_url, headers=headers, json=data, timeout=(10, 300), stream=stream)

        if response.encoding is None or response.encoding == "ISO-8859-1":
            response.encoding = "utf-8"

        if response.status_code != 200:
            raise InvokeError(f"API request failed with status code {response.status_code}: {response.text}")

        if stream:
            return self._handle_generate_stream_response(model, credentials, response, prompt_messages)
        return self._handle_generate_response(model, credentials, response, prompt_messages)

    def _handle_generate_response(
        self,
        model: str,
        credentials: dict,
        response: requests.Response,
        prompt_messages: list[PromptMessage],
    ) -> LLMResult:
        response_json = response.json()
        output = response_json["choices"][0]
        response_content = output.get("message", {}).get("content", "")

        tool_calls = None
        function_calling_type = credentials.get("function_calling_type", "no_call")
        if function_calling_type == "tool_call":
            tool_calls = output.get("message", {}).get("tool_calls")

        assistant_message = AssistantPromptMessage(content=response_content, tool_calls=[])
        if tool_calls:
            assistant_message.tool_calls = self._extract_response_tool_calls(tool_calls)

        usage = response_json.get("usage")
        if usage:
            prompt_tokens = usage["prompt_tokens"]
            completion_tokens = usage["completion_tokens"]
        else:
            prompt_tokens = self._num_tokens_from_string(model, prompt_messages[0].content)
            completion_tokens = self._num_tokens_from_string(model, assistant_message.content)

        usage_obj = self._calc_response_usage(model, credentials, prompt_tokens, completion_tokens)

        return LLMResult(
            model=response_json.get("model", model),
            prompt_messages=prompt_messages,
            message=assistant_message,
            usage=usage_obj,
        )

    def _handle_generate_stream_response(
        self,
        model: str,
        credentials: dict,
        response: requests.Response,
        prompt_messages: list[PromptMessage],
    ) -> Generator:
        full_assistant_content = ""
        chunk_index = 0
        is_reasoning = False
        tools_calls: list[AssistantPromptMessage.ToolCall] = []
        finish_reason = None
        message_id, usage = None, None

        import codecs
        delimiter = credentials.get("stream_mode_delimiter", "\n\n")
        delimiter = codecs.decode(delimiter, "unicode_escape")

        def increase_tool_call(new_tool_calls: list[AssistantPromptMessage.ToolCall]):
            def get_tool_call(tool_call_id: str):
                if not tool_call_id:
                    return tools_calls[-1]
                tool_call = next((tc for tc in tools_calls if tc.id == tool_call_id), None)
                if tool_call is None:
                    tool_call = AssistantPromptMessage.ToolCall(
                        id=tool_call_id, type="function",
                        function=AssistantPromptMessage.ToolCall.ToolCallFunction(name="", arguments=""),
                    )
                    tools_calls.append(tool_call)
                return tool_call

            for new_tc in new_tool_calls:
                tc = get_tool_call(new_tc.function.name)
                if new_tc.id:
                    tc.id = new_tc.id
                if new_tc.type:
                    tc.type = new_tc.type
                if new_tc.function.name:
                    tc.function.name = new_tc.function.name
                if new_tc.function.arguments:
                    tc.function.arguments += new_tc.function.arguments

        for chunk in response.iter_lines(decode_unicode=True, delimiter=delimiter):
            chunk = chunk.strip()
            if not chunk:
                continue
            if chunk.startswith(":"):
                continue
            decoded_chunk = chunk.strip().removeprefix("data: ").lstrip()
            if decoded_chunk == "[DONE]":
                continue

            try:
                chunk_json = json.loads(decoded_chunk)
            except json.JSONDecodeError:
                break

            if chunk_json and (u := chunk_json.get("usage")):
                usage = u
            if not chunk_json or len(chunk_json.get("choices", [])) == 0:
                continue

            choice = chunk_json["choices"][0]
            finish_reason = choice.get("finish_reason")
            message_id = chunk_json.get("id")
            chunk_index += 1

            if "delta" in choice:
                delta = choice["delta"]
                delta_content = delta.get("content")

                assistant_message_tool_calls = None
                if "tool_calls" in delta and credentials.get("function_calling_type", "no_call") == "tool_call":
                    assistant_message_tool_calls = delta.get("tool_calls")

                if assistant_message_tool_calls:
                    extracted = self._extract_response_tool_calls(assistant_message_tool_calls)
                    increase_tool_call(extracted)

                if delta.get("reasoning_content") or is_reasoning:
                    processed_content, is_reasoning = self._wrap_thinking_by_reasoning_content(delta, is_reasoning)
                    if processed_content:
                        delta_content = processed_content
                    else:
                        continue
                elif delta_content is None or delta_content == "":
                    continue

                assistant_prompt_message = AssistantPromptMessage(content=delta_content)
                full_assistant_content += delta_content

            elif "text" in choice:
                choice_text = choice.get("text", "")
                if not choice_text:
                    continue
                assistant_prompt_message = AssistantPromptMessage(content=choice_text)
                full_assistant_content += choice_text
            else:
                continue

            yield LLMResultChunk(
                model=model,
                prompt_messages=prompt_messages,
                delta=LLMResultChunkDelta(index=chunk_index, message=assistant_prompt_message),
            )

        if is_reasoning:
            chunk_index += 1
            yield LLMResultChunk(
                model=model,
                prompt_messages=prompt_messages,
                delta=LLMResultChunkDelta(
                    index=chunk_index,
                    message=AssistantPromptMessage(content="\n</think>"),
                ),
            )
            full_assistant_content += "\n</think>"
            is_reasoning = False

        if tools_calls:
            yield LLMResultChunk(
                model=model,
                prompt_messages=prompt_messages,
                delta=LLMResultChunkDelta(
                    index=chunk_index + 1,
                    message=AssistantPromptMessage(tool_calls=tools_calls, content=""),
                ),
            )

        prompt_tokens = usage.get("prompt_tokens", 0) if usage else 0
        completion_tokens = usage.get("completion_tokens", 0) if usage else 0
        usage_obj = self._calc_response_usage(model, credentials, prompt_tokens, completion_tokens)

        yield LLMResultChunk(
            model=model,
            prompt_messages=prompt_messages,
            delta=LLMResultChunkDelta(
                index=chunk_index + 1,
                message=AssistantPromptMessage(content=""),
                finish_reason=finish_reason or "",
                usage=usage_obj,
            ),
        )

    def _convert_prompt_message_to_dict(self, message: PromptMessage, credentials: Optional[dict] = None) -> dict:
        credentials = credentials or {}
        if isinstance(message, UserPromptMessage):
            message = cast(UserPromptMessage, message)
            if isinstance(message.content, str):
                message_dict = {"role": "user", "content": message.content}
            else:
                sub_messages = []
                for mc in message.content or []:
                    if mc.type == PromptMessageContentType.TEXT:
                        mc = cast(PromptMessageContent, mc)
                        sub_messages.append({"type": "text", "text": mc.data})
                    elif mc.type == PromptMessageContentType.IMAGE:
                        mc = cast(ImagePromptMessageContent, mc)
                        sub_messages.append({"type": "image_url", "image_url": {"url": mc.data, "detail": mc.detail.value}})
                message_dict = {"role": "user", "content": sub_messages}
        elif isinstance(message, AssistantPromptMessage):
            message = cast(AssistantPromptMessage, message)
            message_dict = {"role": "assistant", "content": message.content}
            if message.tool_calls:
                function_calling_type = credentials.get("function_calling_type", "no_call")
                if function_calling_type == "tool_call":
                    message_dict["tool_calls"] = [tc.dict() for tc in message.tool_calls]
        elif isinstance(message, SystemPromptMessage):
            message = cast(SystemPromptMessage, message)
            message_dict = {"role": "system", "content": message.content}
        elif isinstance(message, ToolPromptMessage):
            message = cast(ToolPromptMessage, message)
            function_calling_type = credentials.get("function_calling_type", "no_call")
            if function_calling_type == "tool_call":
                message_dict = {"role": "tool", "content": message.content, "tool_call_id": message.tool_call_id}
            else:
                message_dict = {"role": "function", "content": message.content, "name": message.tool_call_id}
        else:
            raise ValueError(f"Got unknown type {message}")

        if message.name and message_dict.get("role", "") != "tool":
            message_dict["name"] = message.name
        return message_dict

    def _num_tokens_from_string(self, model: str, text, tools: Optional[list[PromptMessageTool]] = None) -> int:
        if isinstance(text, str):
            full_text = text
        else:
            full_text = ""
            for mc in text:
                if mc.type == PromptMessageContentType.TEXT:
                    mc = cast(PromptMessageContent, mc)
                    full_text += mc.data
        num_tokens = self._get_num_tokens_by_gpt2(full_text)
        if tools:
            num_tokens += self._num_tokens_for_tools(tools)
        return num_tokens

    def _num_tokens_from_messages(self, model: str, messages: list[PromptMessage],
                                   tools: Optional[list[PromptMessageTool]] = None,
                                   credentials: Optional[dict] = None) -> int:
        tokens_per_message = 3
        tokens_per_name = 1
        num_tokens = 0
        messages_dict = [self._convert_prompt_message_to_dict(m, credentials) for m in messages]
        for msg in messages_dict:
            num_tokens += tokens_per_message
            for key, value in msg.items():
                if isinstance(value, list):
                    text = ""
                    for item in value:
                        if isinstance(item, dict) and item.get("type") == "text":
                            text += item["text"]
                    value = text
                if key == "tool_calls":
                    for tc in value or []:
                        for t_key, t_value in tc.items():
                            num_tokens += self._get_num_tokens_by_gpt2(t_key)
                            if t_key == "function":
                                for f_key, f_value in t_value.items():
                                    num_tokens += self._get_num_tokens_by_gpt2(f_key)
                                    num_tokens += self._get_num_tokens_by_gpt2(f_value)
                            else:
                                num_tokens += self._get_num_tokens_by_gpt2(t_value)
                else:
                    num_tokens += self._get_num_tokens_by_gpt2(str(value))
                if key == "name":
                    num_tokens += tokens_per_name
        num_tokens += 3
        if tools:
            num_tokens += self._num_tokens_for_tools(tools)
        return num_tokens

    def _num_tokens_for_tools(self, tools: list[PromptMessageTool]) -> int:
        num_tokens = 0
        for tool in tools:
            num_tokens += self._get_num_tokens_by_gpt2("type")
            num_tokens += self._get_num_tokens_by_gpt2("function")
            num_tokens += self._get_num_tokens_by_gpt2("name")
            num_tokens += self._get_num_tokens_by_gpt2(tool.name)
            num_tokens += self._get_num_tokens_by_gpt2("description")
            num_tokens += self._get_num_tokens_by_gpt2(tool.description)
            parameters = tool.parameters
            num_tokens += self._get_num_tokens_by_gpt2("parameters")
            if "properties" in parameters:
                num_tokens += self._get_num_tokens_by_gpt2("properties")
                for key, value in parameters.get("properties", {}).items():
                    num_tokens += self._get_num_tokens_by_gpt2(key)
                    for field_key, field_value in value.items():
                        num_tokens += self._get_num_tokens_by_gpt2(field_key)
                        if field_key == "enum":
                            for enum_field in field_value:
                                num_tokens += 3
                                num_tokens += self._get_num_tokens_by_gpt2(enum_field)
                        else:
                            num_tokens += self._get_num_tokens_by_gpt2(str(field_value))
            if "required" in parameters:
                num_tokens += self._get_num_tokens_by_gpt2("required")
                for req in parameters["required"]:
                    num_tokens += 3
                    num_tokens += self._get_num_tokens_by_gpt2(req)
        return num_tokens

    def _extract_response_tool_calls(self, response_tool_calls: list[dict]) -> list[AssistantPromptMessage.ToolCall]:
        tool_calls = []
        for rtc in response_tool_calls:
            function = AssistantPromptMessage.ToolCall.ToolCallFunction(
                name=rtc.get("function", {}).get("name", ""),
                arguments=rtc.get("function", {}).get("arguments", ""),
            )
            tool_calls.append(AssistantPromptMessage.ToolCall(
                id=rtc.get("id", ""), type=rtc.get("type", ""), function=function,
            ))
        return tool_calls

    def _wrap_thinking_by_reasoning_content(self, delta: dict, is_reasoning: bool) -> tuple[str, bool]:
        content = delta.get("content") or ""
        reasoning_content = delta.get("reasoning_content")
        if reasoning_content:
            if isinstance(reasoning_content, list):
                reasoning_content = "\n".join(map(str, reasoning_content))
            elif not isinstance(reasoning_content, str):
                reasoning_content = str(reasoning_content)
            if not is_reasoning:
                content = "<think>\n" + reasoning_content
                is_reasoning = True
            else:
                content = reasoning_content
        elif is_reasoning and content:
            if not isinstance(content, list):
                content = str(content)
            content = "\n</think>" + content
            is_reasoning = False
        return content, is_reasoning

    @property
    def _invoke_error_mapping(self) -> dict[type[InvokeError], list[type[Exception]]]:
        return {
            InvokeConnectionError: [requests.exceptions.ConnectionError],
            InvokeServerUnavailableError: [requests.exceptions.HTTPError],
            InvokeRateLimitError: [],
            InvokeAuthorizationError: [],
            InvokeBadRequestError: [requests.exceptions.InvalidJSONError, ValueError],
        }
