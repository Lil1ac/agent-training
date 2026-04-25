# 工作流 DSL 与 Dify 同步（Sync-Before-Run）— 毕设模块详述

#Agent实训 #DSL #Dify #毕业论文

> **工程权威**（保存/执行分层、双模式、§8 池与锁）：`agent-training-backend/docs/architecture/workflow-architecture.md`。本文只保留 **论文叙事** 与 `ConsoleDraftSyncService` 锚点，避免与该长文重复扩写同一节。

## 1. 模块定位

| 维度 | 说明 |
|------|------|
| 在系统中的位置 | 位于 **service-lab** 执行链路上，处于「从 App 池租到 `difyAppId`」之后、「调用 Dify 流式/阻塞运行 API」之前。 |
| 解决的问题 | **编辑态事实源**（平台库中的图 JSON）与 **Dify 控制台草稿** 可能不一致；若不同步则学生「画布上看到的」与「实际跑的」不是同一套 DSL。 |
| 与相邻模块 | 强依赖 [[M09-lab-pool-应用池与并发/设计与优化-长文]]（租约 `appId`）；与 [[M10-lab-speech-实训语音/语音模块]] 在 `advanced-chat` 下通过 `conversation_variables` 与 `features` 交叉。 |
| 论文建议落点 | 「核心模块设计—工作流执行与外部平台集成」或「数据一致性设计」。 |

## 2. 设计哲学

- **痛点**：仅保存到业务库、运行前不推 Dify，则 Dify 侧草稿陈旧；Dify DSL 字段层次深，手工合并易出错。
- **目标**：以业务侧图数据为 **单一事实源（SSOT）**；每次运行前 **强制** 将当前图同步到 **当前租约 App 的 Console Draft**，再调用 Draft Run，使 **执行语义 = 当前画布**。
- **取舍**：把一致性成本集中在运行前一次同步，而不是在每次节点编辑时双向同步（降低复杂度和 API 调用频率）。

## 3. 端到端数据流（叙述）

1. 前端将图（及聊天模式下的会话变量等）随运行请求提交到 Lab。
2. Lab 完成鉴权、步骤校验（标准演练）、**App 池分配**、**运行锁** 等前置逻辑后，调用草稿同步服务。
3. 同步服务通过 **Console API** 读取当前草稿的 **hash**（乐观并发）；将内部图经 **转换器** 转为 Dify 草稿结构；对 `advanced-chat` 注入 **TTS/STT features** 与 **conversation_variables**。
4. 调用 **syncWorkflowDraft** 写回 Dify；随后 **Run API** 基于该草稿执行；SSE/阻塞结果经 Lab 回传前端。
5. `finally` 路径释放池槽位与锁（与 App 池文档一致）。

## 4. 时序图（Mermaid）

```mermaid
sequenceDiagram
  participant FE as Frontend
  participant Lab as service_lab
  participant Pool as AppPool_DB
  participant Console as DifyConsoleAPI
  participant Run as DifyRunAPI

  FE->>Lab: run_stream(graph, inputs)
  Lab->>Pool: allocate(mode, userId)
  Pool-->>Lab: difyAppId
  Lab->>Console: getWorkflowDraft(appId)
  Console-->>Lab: hash
  Lab->>Lab: convertToDifyDSL(graph)
  Lab->>Console: syncWorkflowDraft(appId, draft, hash)
  Lab->>Run: run_workflow_stream(appId, inputs)
  Run-->>Lab: SSE
  Lab-->>FE: SSE
  Lab->>Pool: release(appId, userId)
```

## 5. 实现要点（对照代码）

实现类：`com.agent.training.lab.common.console.ConsoleDraftSyncService`（仓库路径：`agent-training-backend/agent-training-service/service-lab/.../ConsoleDraftSyncService.java`）。

**推荐在论文中分条写清的步骤：**

1. **读 hash**：`difyWorkflowClient.getWorkflowDraft(difyAppId)`；失败时记录 warn，允许无 hash 同步（依赖 Dify 侧行为，需在论文中说明为容错而非首选路径）。
2. **图转 DSL**：`difyWorkflowConverter.convertToDifyDSL(graph)` — 属于 **console-sdk** 能力，业务模块不重复实现转换规则。
3. **模式分支**：`workflow` 与 `advanced-chat` 在 `features`、`conversation_variables` 上不同；聊天模式通过 `chatSpeechFeatures()` 打开与 Dify 一致的语音能力开关。
4. **会话变量**：`conversationVariablesFromGraph` 支持变量挂在根 `graph` 或内层 `graph.graph`（与前端序列化习惯对齐）。
5. **写草稿**：`difyWorkflowClient.syncWorkflowDraft(difyAppId, sync)`。

**伪代码级摘要（便于论文排版）：**

```text
hash ← GET draft hash (optional)
draft.graph ← Convert(internalGraph)
draft.features ← mode == advanced-chat ? speechFeatures : empty
draft.conversation_variables ← extractFromGraph(graph) or empty
draft.hash ← hash
SYNC draft to Dify Console
```

## 6. Console SDK 与「发布态 API Key」边界

| 路径 | 用途 | 典型场景 |
|------|------|----------|
| Console 草稿 + Draft Run | 教学运行主路径；与池化动态 App 强绑定 | 标准演练、自由实验、课堂并发 |
| 发布态 API（api_key） | 对「已发布应用」的 OpenAPI 风格调用 | 独立调试、第三方集成 |

论文中建议用一小节说明：**教学场景以 Console 为主**是为了与 **池化租约**、**草稿版本 hash** 一致；发布态 key 与池逻辑解耦，避免把「管理面」与「运行面」混在同一认证模型里。

## 7. 异常与一致性（写作提示）

- 同步失败应阻断本次运行或返回明确业务错误（具体以 `LabWorkflowServiceImpl` / `StandardTrainingServiceImpl` 分支为准），避免「未同步却执行」。
- 与 **PoolErrorCodes**、**app_pool_unavailable** 等的关系：同步前若无法获得 App，属于池与配额问题，见 App 池模块。
- 若 Dify 返回 `draft_workflow_not_exist`，表示池中该 App 的 Console Draft 尚未初始化。当前实现会记录 warn 并尝试无 hash 同步；只要后续 `syncWorkflowDraft` 成功，该日志属于草稿初始化容错，不等同于 App 池不可用。
- App 池耗尽时后端抛出 `app_pool_queued`，SSE 控制器会将其包装为 `event:error`，前端据此订阅队列通知并在收到 `slot_available` 后自动重试。该设计保证“没有空闲 appId”不会表现为普通 500，而是成为可恢复的排队状态。

## 8. 技术亮点（可用于「创新点 / 设计特点」）

- **Sync-Before-Run**：边界清晰、易推理、易测试。
- **转换逻辑内聚在 SDK**：业务服务只编排，便于升级 Dify 字段时单点修改。
- **advanced-chat 与语音联动**：同一同步入口完成 DSL + 语音 feature + 会话变量，减少前端分叉。

## 9. 关键代码锚点（仓库）

- `ConsoleDraftSyncService.java`：同步主流程。
- `DifyWorkflowConverter`（console-sdk 包内）：图 → Dify DSL。
- `agent-training-backend/docs/architecture/workflow-architecture.md`：与保存、执行相关的长文说明。

## 相关笔记

- [[M09-lab-pool-应用池与并发/设计与优化-长文]]
- [[微服务架构与Feign边界]]
- [[M10-lab-speech-实训语音/语音模块]]
- [[00-MOC-项目文档总览]]
