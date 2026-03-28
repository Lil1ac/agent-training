# 语音交互（TTS / STT）— 毕设模块详解

#Agent实训 #语音 #TTS #STT #毕业论文

> 完整实现长文（含大段代码路径与分层说明）若已在 Obsidian 中为 [[speech-tts-stt-implementation]]，本文侧重 **模块边界、数据流、与 App 池关系、论文章节映射**；写论文时可把本文作「语音子系统」正文，把长文作附录或引用仓库。

## 1. 模块定位

| 维度 | 说明 |
|------|------|
| 用户价值 | 支持 **语音输入（STT）** 与 **朗读（TTS）**；流式工作流场景下还有 **SSE 分片 TTS**。 |
| 部署位置 | 前端 Vue composable + `labSpeechApi`；网关 `/api/lab/speech/**` → **service-lab**；lab 内 **池化 advanced-chat App** 调用 **Dify Console** 语音接口。 |
| 与 App 池 | 语音 REST **与运行工作流共用池化思想**：从池中分配 `advanced-chat` 类型 App，调用完毕 **release**，避免独占 Dify 实例。 |
| 论文落点 | 「人机交互设计」「外部 AI 平台能力集成」「与资源池协同」。 |

## 2. 设计哲学

- **为何不走浏览器直连 Dify**：统一走 **教学网关 + lab**，便于 **鉴权、审计、池化、限流** 与课堂场景下的 **租户隔离**。
- **为何绑定 advanced-chat**：Dify 侧 TTS/STT 与 **聊天工作流** 的 Console API 路径一致；普通 workflow 模式通常不承载课堂语音按钮交互。
- **与流式运行的关系**：工作流 SSE 中的 `tts_message` 事件由 **运行链** 推送；REST 语音接口由 **LabSpeechController** 提供；二者前端入口不同但 **后端都可能触及同一 Dify App 能力**（论文中可区分「同步 HTTP」与「流式 SSE」）。

## 3. 数据流概览（分层叙述）

### 3.1 STT（语音转文字）

1. 浏览器 **MediaRecorder** 采集音频 blob（常见 webm）。
2. 前端 **useSpeech** 等工具将格式转为后端可接受形式（如 WAV），经 `labSpeechApi.audioToText` 上传。
3. lab **分配** advanced-chat 槽位 → **DifyConsoleSpeechManager** 调 Dify **audio-to-text** → 返回文本填入输入框。
4. **finally** 释放槽位。

### 3.2 TTS（文字转语音）

1. 用户点击朗读，前端携带文本请求 `textToAudio`。
2. lab 同样 **allocate → 调用 Console TTS → 返回音频字节** → 前端播放。
3. 释放槽位。

### 3.3 流式 TTS（与工作流 SSE）

- 由 **工作流运行 SSE** 推送音频分片（base64）；前端 **useChatTtsPlayback**（或等价逻辑）合并并播放。
- 论文中强调：**低延迟体验** 与 **背压**（浏览器端队列）可作为非功能点简述。

## 4. Mermaid：REST 语音与池化

```mermaid
sequenceDiagram
  participant FE as Frontend
  participant GW as Gateway
  participant Lab as LabSpeechService
  participant Pool as WorkflowAppPool
  participant Dify as DifyConsole

  FE->>GW: POST /api/lab/speech/...
  GW->>Lab: 转发
  Lab->>Pool: allocate(userId, advanced-chat)
  Pool-->>Lab: appId
  Lab->>Dify: TTS or STT API(appId, ...)
  Dify-->>Lab: audio or text
  Lab-->>FE: 响应
  Lab->>Pool: release(appId, userId)
```

## 5. 错误处理与体验（写作提示）

- 池满时与运行链路类似，可能映射为 **`app_pool_unavailable`** 等语义码；与 [[app-pool-design-and-optimization]]、前端 **isPoolUnavailableError** 一致。
- 应对 **麦克风权限失败**、**格式不支持**、**网络超时** 分别写简短用户提示（可截 UI 文案进论文）。

## 6. 关键代码锚点（仓库）

- `LabSpeechController`、`LabSpeechService`、`LabSpeechService` 中 allocate/release 与异常转换。
- `DifyConsoleSpeechManager`：实际 HTTP 调用 Dify。
- `agent-training-web/src/composables/useSpeech.ts`、`labSpeechApi.ts`。
- 与工作流结合的 TTS：`useChatTtsPlayback.ts`（路径以仓库为准）。

## 相关笔记

- [[app-pool-design-and-optimization]]
- [[工作流DSL与Dify同步]]
- [[speech-tts-stt-implementation]]（长文实现，可选）
- [[00-MOC-项目文档总览]]
