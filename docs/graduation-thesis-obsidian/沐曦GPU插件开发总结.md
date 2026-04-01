# 基于 Dify 平台的沐曦 GPU 外接算力插件开发

## 一、项目背景与目标

### 1.1 背景

Dify 是一个开源的 LLM 应用开发平台，其核心服务（API、Worker 等）运行在 CPU 上，通过插件机制对接外部模型推理服务。Dify 本身不执行模型推理，而是作为**编排控制平面**，将推理请求转发给外部 GPU 算力。

沐曦（METAX）是国产 GPU 厂商，通过 Gitee AI（模力方舟）平台提供 Serverless 推理服务。用户通过"沐曦资源包"绑定访问令牌后，即可使用沐曦 GPU 算力运行各类 AI 模型。

### 1.2 目标

开发一个名为 `muxi` 的 Dify 模型供应商插件，实现以下目标：

- 将沐曦 GPU 算力以标准模型供应商的形式接入 Dify 平台

- 支持 5 种模型类型：LLM、Text Embedding、Rerank、TTS、Speech2Text

- 仅包含沐曦算力支持的模型（通过 API 动态筛选 `vendor=METAX`）

- 通过自动化脚本生成模型配置，提高可维护性

## 二、技术架构

### 2.1 整体调用链路

```

用户 → Dify Web UI → Dify API Server → Plugin Daemon → muxi 插件 → Gitee AI API → 沐曦 GPU

```

各组件职责：

| 组件 | 职责 |

|------|------|

| Dify API Server | 应用编排、对话管理、上下文处理 |

| Plugin Daemon | 插件进程管理、请求路由、生命周期管理 |

| muxi 插件 | 构造 API 请求、解析响应、Token 计算、异常映射 |

| Gitee AI API | OpenAI 兼容的推理接口，将请求调度到沐曦 GPU |

### 2.2 Dify 插件体系

Dify 插件系统采用三层架构：

- **模型供应商层**（Provider）：管理凭据验证、声明支持的模型类型

- **模型类型层**（Model Type）：按 LLM / Embedding / Rerank / TTS / Speech2Text 分类

- **具体模型层**（Model）：每个模型一个 YAML 配置文件，声明参数和特性

模型配置方式支持两种共存：

- **predefined-model**（预定义模型）：通过 YAML 文件预先声明，用户只需配置供应商级 API Key

- **customizable-model**（自定义模型）：用户手动输入模型名称和参数

### 2.3 API 兼容性

Gitee AI 平台提供完全兼容 OpenAI 格式的 API：

- Base URL：`https://ai.gitee.com/v1`

- Chat Completions：`POST /v1/chat/completions`

- Embeddings：`POST /v1/embeddings`

- Rerank：`POST /v1/rerank`

- Audio Speech：`POST /v1/audio/speech`

- Audio Transcriptions：`POST /v1/audio/transcriptions`

- 模型列表：`GET /v1/models?vendor=METAX&type=xxx`

认证方式：Bearer Token（Gitee AI Access Token，需绑定沐曦资源包）。

## 三、项目结构

```

muxi/

├── main.py # 插件入口

├── manifest.yaml # 插件元信息（名称、权限、版本等）

├── requirements.txt # Python 依赖

├── generate_models.py # 自动生成模型 YAML 脚本

├── PRIVACY.md # 隐私政策

├── README.md # 说明文档

├── .env.example # 调试配置模板

├── _assets/

│ ├── icon.svg # 插件图标（SVG）

│ └── muxi.png # 插件图标（PNG）

├── provider/

│ ├── muxi.yaml # 供应商配置文件

│ └── muxi.py # 供应商凭据校验代码

└── models/

├── llm/

│ ├── llm.py # LLM 调用核心代码（约 575 行）

│ ├── _position.yaml # 模型排序（自动生成）

│ └── *.yaml # 53 个预定义 LLM 模型（自动生成）

├── text_embedding/

│ ├── text_embedding.py # Embedding 调用代码（约 27 行）

│ ├── _position.yaml # 自动生成

│ └── *.yaml # 10 个预定义 Embedding 模型

├── rerank/

│ ├── rerank.py # Rerank 调用代码（约 96 行）

│ ├── _position.yaml # 自动生成

│ └── *.yaml # 3 个预定义 Rerank 模型

├── tts/

│ ├── tts.py # TTS 调用代码（约 64 行）

│ ├── _position.yaml # 自动生成

│ └── *.yaml # 11 个预定义 TTS 模型

└── speech2text/

├── speech2text.py # 语音识别调用代码（约 19 行）

├── _position.yaml # 自动生成

└── *.yaml # 4 个预定义 Speech2Text 模型

```

## 四、核心实现

### 4.1 自动模型发现脚本（generate_models.py）

这是本插件区别于官方插件的**核心创新点**。通过调用 Gitee AI 模型列表 API，按 `vendor=METAX` 筛选沐曦支持的模型，自动生成 Dify 所需的 YAML 配置文件。

**工作原理：**

```python

API_BASE = "https://ai.gitee.com/v1/models"

VENDOR = "METAX"

TYPE_MAP = {

"text2text": ("llm", "llm"),

"completions": ("llm", "llm"),

"embeddings": ("text_embedding", "text-embedding"),

"rerank": ("rerank", "rerank"),

"text2speech": ("tts", "tts"),

"speech2text": ("speech2text", "speech2text"),

}

# 遍历每种类型，调用 API 获取模型列表，生成 YAML

for api_type, config in TYPE_MAP.items():

models = requests.get(f"{API_BASE}?vendor={VENDOR}&type={api_type}").json()["data"]

for model in models:

write_yaml(f"models/{config.dir}/{model['id']}.yaml", ...)

write_position_yaml(f"models/{config.dir}/_position.yaml", models)

```

**优势：**

- 沐曦新增模型后，重跑 `python generate_models.py` 即可更新，无需手动编写 YAML

- 自动识别支持 Tool Call 的模型（Qwen3 系列等）和支持视觉的模型（InternVL、Qwen-VL 系列等），标记对应 feature

- 生成 `_position.yaml` 控制模型在 UI 中的排序

### 4.2 插件元信息（manifest.yaml）

```yaml

name: muxi

label:

en_US: MuXi GPU

zh_Hans: 沐曦算力

type: plugin

version: 0.0.1

plugins:

models:

- provider/muxi.yaml

resource:

memory: 268435456 # 256MB 内存限制

permission:

model:

enabled: true

llm: true # 大语言模型

text_embedding: true # 文本向量

rerank: true # 重排序

tts: true # 文本转语音

speech2text: true # 语音识别

```

### 4.3 供应商配置（provider/muxi.yaml）

关键配置项：

- **supported_model_types**：声明支持 `llm`、`text-embedding`、`rerank`、`tts`、`speech2text` 五种类型

- **configurate_methods**：同时支持 `predefined-model`（预定义）和 `customizable-model`（自定义）

- **provider_credential_schema**：供应商级凭据仅需一个 `api_key`（secret-input 类型）

- **model_credential_schema**：自定义模型额外支持 `context_size`、`max_tokens`、`function_calling_type` 参数

- **models**：通过 glob 模式引用各类型目录下的 `*.yaml` 文件

- **extra.python**：指定 Python 源码路径映射

### 4.4 供应商凭据校验（provider/muxi.py）

采用 Dify 文档推荐的模式，通过获取 LLM 模型实例复用模型层校验逻辑：

```python

class MuxiProvider(ModelProvider):

def validate_provider_credentials(self, credentials: dict) -> None:

model_instance = self.get_model_instance(ModelType.LLM)

model_instance.validate_credentials(model="Qwen3-8B", credentials=credentials)

```

校验时实际向 Gitee AI 发送一个最小请求（`max_tokens=5`），验证 API Key 的有效性。

### 4.5 LLM 核心调用（models/llm/llm.py）

这是代码量最大的模块（约 575 行），继承 `LargeLanguageModel` 基类，实现了以下核心方法：

| 方法 | 功能 |

|------|------|

| `_invoke` | 入口方法，分流式/同步调用 |

| `_generate` | 构建 OpenAI 格式请求，POST 到 `/v1/chat/completions` |

| `_handle_generate_stream_response` | 解析 SSE 流式响应，处理 `reasoning_content`（思维链） |

| `_handle_generate_response` | 解析同步 JSON 响应 |

| `validate_credentials` | 发送 "ping" 请求验证凭据 |

| `get_num_tokens` | 使用 GPT-2 Tokenizer 近似计算 Token 数 |

| `get_customizable_model_schema` | 为自定义模型动态生成参数 Schema |

| `_invoke_error_mapping` | 将 `requests` 异常映射为 Dify 统一异常类型 |

**关键技术点：**

1. **流式响应处理**：解析 Server-Sent Events（SSE）格式，逐 chunk 生成 `LLMResultChunk`

2. **思维链支持**：识别 `reasoning_content` 字段（DeepSeek-R1、QwQ 等模型），用 `<think>` 标签包装

3. **Tool Call 支持**：处理流式工具调用的增量拼接，支持 `tool_call` 和 `stream-tool-call`

4. **多模态支持**：处理 `ImagePromptMessageContent`，构造 `image_url` 格式发送给视觉模型

5. **异常映射**：将 `ConnectionError` → `InvokeConnectionError`、`HTTPError` → `InvokeServerUnavailableError` 等

### 4.6 Text Embedding（models/text_embedding/text_embedding.py）

继承 Dify SDK 内置的 `OAICompatEmbeddingModel`，仅需设置 `endpoint_url`：

```python

class MuxiEmbeddingModel(OAICompatEmbeddingModel):

@staticmethod

def _add_custom_parameters(credentials: dict) -> None:

credentials["endpoint_url"] = "https://ai.gitee.com/v1/"

```

SDK 基类已封装了 OpenAI 兼容的 Embedding API 调用逻辑，只需约 27 行代码。

### 4.7 Rerank（models/rerank/rerank.py）

自定义实现，使用 `httpx` 库调用 `/v1/rerank` 端点：

```python

class MuxiRerankModel(RerankModel):

def _invoke(self, model, credentials, query, docs, score_threshold, top_n, ...):

response = httpx.post(f"{BASE_URL}/rerank", json={

"model": model, "query": query, "documents": docs

}, headers={"Authorization": f"Bearer {api_key}"})

# 解析 results，按 score_threshold 过滤，返回 RerankResult

```

### 4.8 TTS（models/tts/tts.py）

调用 `/v1/audio/speech` 端点，接收 WAV 音频流，使用 `pydub` 转换为 MP3 后流式输出：

```python

class MuxiTTSModel(TTSModel):

def _tts_invoke_streaming(self, model, credentials, content_text, voice):

response = requests.post("https://ai.gitee.com/v1/audio/speech",

json={"model": model, "input": content_text}, stream=True)

wav_bytes = b"".join(response.iter_content())

audio = AudioSegment.from_file(BytesIO(wav_bytes), format="wav")

audio.export(buffer, format="mp3")

# 流式 yield mp3 chunks

```

### 4.9 Speech2Text（models/speech2text/speech2text.py）

继承 SDK 内置的 `OAICompatSpeech2TextModel`，仅需设置 `endpoint_url`：

```python

class MuxiSpeech2TextModel(OAICompatSpeech2TextModel):

@classmethod

def _add_custom_parameters(cls, credentials: dict) -> None:

credentials["endpoint_url"] = "https://ai.gitee.com/v1"

```

## 五、自动生成的模型清单

运行 `python generate_models.py` 后，从 Gitee AI API 获取到的沐曦算力模型统计：

| 模型类型 | 数量 | 代表模型 |

|----------|------|----------|

| LLM | 53 | Qwen3.5-122B-A10B、DeepSeek-R1、Qwen3-32B、InternVL3-78B 等 |

| Text Embedding | 10 | Qwen3-Embedding-8B、bge-large-zh-v1.5、jina-embeddings-v4 等 |

| Rerank | 3 | Qwen3-Reranker-8B、Qwen3-Reranker-4B、Qwen3-Reranker-0.6B |

| TTS | 11 | CosyVoice2、F5-TTS、IndexTTS-2、MegaTTS3 等 |

| Speech2Text | 4 | SenseVoiceSmall、whisper-large-v3-turbo、whisper-large 等 |

| **合计** | **81** | |

## 六、与官方 Gitee AI 插件的对比

| 对比项 | 官方 Gitee AI 插件 | 本沐曦插件 |

|--------|-------------------|-----------|

| 模型来源 | 手动编写 YAML，硬编码模型列表 | API 自动获取 + 脚本生成 |

| 模型范围 | 包含所有算力厂商的模型 | 仅包含沐曦 GPU 支持的模型（`vendor=METAX`） |

| 模型数量 | 约 40+ 个 | 81 个（随平台更新自动扩展） |

| 可维护性 | 新增模型需手动添加 YAML | 运行一行命令即可刷新全部模型 |

| TTS/STT | 官方 manifest 中 `tts: false, speech2text: false` | 完整支持 TTS 和 Speech2Text |

## 七、部署与调试

### 7.1 远程调试模式

适用于开发阶段快速验证：

1. 在 `.env` 中配置 Dify 远程调试 Key

2. 运行 `python -m main` 启动插件

3. 插件通过 TCP 连接到 Dify Plugin Daemon（默认端口 5003）

4. 进程关闭后插件消失

### 7.2 持久化安装

适用于生产使用：

1. 使用 Dify 插件 CLI 工具打包：`dify-plugin plugin package ./muxi`
   d:\prog\agent-training\dify-plugin.exe plugin package d:\prog\agent-training\muxi -o d:\prog\agent-training\muxi\dist\muxi-v3.difypkg

d:\prog\agent-training\dify-plugin.exe plugin package d:\prog\agent-training\muxi -o d:\prog\agent-training\muxi\dist\muxi-model-only.difypkg

d:\prog\agent-training\dify-plugin.exe plugin package d:\prog\agent-training\muxi-image-tool -o d:\prog\agent-training\muxi-image-tool\dist\muxi-image-tool.difypkg


2. 生成 `muxi.difypkg` 文件

3. 在 Dify 配置中关闭签名验证（`FORCE_VERIFYING_SIGNATURE=false`）

4. 通过 Dify Web UI "插件管理" → "从本地文件安装" 上传 `.difypkg`

5. 插件持久存储在 `dify/docker/volumes/plugin_daemon/` 中，重启 Docker 不丢失

### 7.3 模型列表更新

当沐曦资源包新增模型后：

```bash

python generate_models.py # 重新生成 YAML

dify-plugin plugin package ./muxi # 重新打包

# 在 Dify Web UI 重新上传安装

```

## 八、依赖说明

```

dify_plugin>=0.5.0 # Dify 插件 SDK（包含 requests、pydantic 等）

pydub~=0.25.1 # WAV→MP3 音频格式转换（TTS 模块使用）

```

## 九、技术总结

本项目实现了一个完整的 Dify 模型供应商插件，关键技术点包括：

1. **Dify 插件开发规范**：遵循 manifest.yaml、provider.yaml、model.yaml 三层配置结构，实现 `ModelProvider`、`LargeLanguageModel` 等基类的接口方法

2. **OpenAI 兼容协议**：利用 Gitee AI 平台的 OpenAI 兼容 API，减少适配工作量，部分模型类型直接继承 SDK 的 `OAICompat*` 基类

3. **动态模型发现**：通过 Gitee AI 的 `/v1/models` API 按算力厂商筛选，脚本自动生成配置，解决了模型列表维护的痛点

4. **流式响应处理**：实现 SSE 流解析、思维链包装、增量工具调用拼接等复杂逻辑

5. **统一异常处理**：将 HTTP 库异常映射为 Dify 统一的五种 `InvokeError` 类型