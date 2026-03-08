# 直接传 DSL 调用 Dify 引擎 + 知识库上下文问题总结

本文档总结「直接传 DSL 调 Dify 内部引擎」的两种实现方式、能传值运行的原因，以及**带知识库时失败**的上下文环境问题。

---

## 一、项目里的两种执行路径

### 1. Console 草稿执行（当前 Lab 主路径）

- **入口**：`LabWorkflowExecutionService` → `DifyWorkflowClient.runWorkflowDraft` / `runWorkflowDraftFlux`
- **Dify 接口**：`POST /console/api/apps/{appId}/workflows/draft/run`
- **请求**：`appId` + `DifyWorkflowRunRequest`（inputs、response_mode、user、query/files、conversation_id 等）
- **流程**：先把前端图通过 `ConsoleDraftSyncService.syncDraft(difyAppId, graph, appMode)` 同步到该 Dify 应用的草稿，再在该 app 下执行草稿。
- **上下文**：有 **app_id**，执行在「某个已存在的 Dify 应用」下进行，Dify 端能拿到：
  - 应用所属 tenant
  - 该应用关联的 workflow 版本/草稿
  - **该应用下可用的知识库（dataset）及权限**

因此：**纯传值、带知识库、聊天工作流（query/files）** 在 Console 草稿 run 下都能正常工作。

### 2. Training API（传 DSL 直接调引擎）

- **入口**：`DifyTrainingClient` → `DifyTrainingWorkflowManager`
- **Dify 接口**：**自定义** `POST /api/training/execute`、`POST /api/training/execute/blocking`（非 Dify 官方标准 API）
- **请求体**：`TrainingWorkflowRequest`：`graph` + `inputs` + `userId`（+ 可选 `tenantId`），**没有 app_id**。
- **使用处**：`FreeModeWorkflowServiceImpl`（自由实验模式）— 学生编排的图直接执行，不依赖 Dify App/Draft/API Key。

特点：不经过「同步到某 app 草稿」这一步，直接把 graph 当 DSL 交给 Dify 上你加的 training 接口执行，因此**没有「应用」上下文**。

---

## 二、为什么「能传值运行」？

- **inputs** 只是 Start 节点入参，引擎按 graph 里节点配置把 inputs 填到变量里即可，不依赖 app/tenant。
- 普通节点（LLM、条件、代码等）只依赖：图结构、输入变量、模型/API 配置（若在 graph 里或环境里已有）。
- 所以**不涉及知识库**时，仅传 graph + inputs 在「裸跑」引擎下是可以跑通的（前提是 Dify 端实现了 `/api/training/execute` 并正确解析 graph）。

---

## 三、为什么「带知识库就不行」？—— 上下文环境差异

知识库检索节点在 Dify 里通常依赖以下**上下文**，这些在「无 app」的 training 执行路径下往往缺失或不一致：

### 3.1 知识库（dataset）归属与权限

- 工作流 DSL 里知识库节点会带 `data.dataset_ids`（见 `StandardStepValidatorEngine` 中的 `DATASET_IDS`）。
- 在 Dify 官方设计里：
  - **发布态 run**（`POST /v1/workflows/run`）：在「已发布应用」下执行，有 app + API Key，dataset 的可见性/权限由该 app 的 tenant 决定。
  - **Console 草稿 run**（`/console/api/apps/{appId}/workflows/draft/run`）：在同一 app 下执行，dataset 列表和权限也是在该 app/tenant 下解析的。
- 若 training 接口是「裸跑 graph」：
  - 没有 **app_id**，也就没有「当前应用」对应的 tenant 和 dataset 列表；
  - 引擎在解析 `dataset_ids` 时，可能无法解析到正确的 dataset 实体，或权限/多租户校验失败，导致检索节点报错或拿不到数据。

### 3.2 检索服务与 embedding 上下文

- 知识库检索会用到：
  - 向量/检索服务（通常与 tenant 或 app 所在环境绑定）；
  - 有时还有 embedding 模型配置（也可能挂在 app 或全局配置上）。
- 无 app 时，若 Dify 内部用 tenant_id / app 来选库、选索引或选模型，training 请求里只有可选的 `tenantId`，没有 app，可能拿不到正确配置或报错。

### 3.3 文档/API 侧说明

- Dify 文档中 Knowledge Retrieval 节点是「在应用/工作流中」配置知识库并运行的；
- 官方没有提供「仅凭 graph + inputs、无 app」的公开执行 API，所以「带知识库的裸 graph 执行」本身就不在官方设计范围内，容易踩到未覆盖的上下文假设。

---

## 四、总结对照表


| 能力             | Console 草稿 run（有 appId）    | Training API（仅 graph+inputs） |
| -------------- | -------------------------- | ---------------------------- |
| 传 inputs 运行    | ✅ 支持                       | ✅ 支持（不依赖 app）                |
| 聊天 query/files | ✅ 通过 request.query / files | ⚠️ 需接口支持 sys 变量等             |
| 知识库检索          | ✅ 有 app/tenant，dataset 可解析 | ❌ 无 app 上下文，dataset 解析/权限易失败 |
| 多租户            | ✅ 按 app 所属 tenant          | ⚠️ 仅能传 tenantId，仍无 app       |


---

## 五、建议

1. **需要知识库的场景**
  使用 **Console 草稿执行**（当前 Lab 标准/实验台共用路径）：  
   `LabWorkflowExecutionService` + `syncDraft` + `runWorkflowDraft` / `runWorkflowDraftFlux`，保证执行时有 app_id，知识库节点在正确 tenant/app 下解析。
2. **若必须保留「传 DSL 直接执行」**（如自由实验的 Training API）：
  - 在 Dify 端实现或改造 `/api/training/execute`，在收到 graph 后：
    - **绑定到某个 app（或虚拟 app）**再执行，或  
    - 在服务端根据 tenantId/userId 注入 app 或 dataset 可见性上下文，让知识库节点能正确解析 `dataset_ids` 并做权限校验。
  - 否则仅适合「无知识库」的 graph，或需要自己在引擎侧为 knowledge 节点注入 dataset 列表/权限。
3. **前端/协议侧**
  - 知识库节点在图中仍以 `data.dataset_ids` 等形式存在（与 `StandardStepValidatorEngine` 一致）；  
  - 保证这些 id 在「有 app 上下文」的那条执行路径下，对应到当前 tenant 内可见的 dataset，即可避免「能传值但知识库不行」的问题。

---

## 六、相关代码位置（便于排查）

- **Console 草稿执行**：  
  - `LabWorkflowExecutionService`（syncDraft + runWorkflowDraft/Flux）  
  - `DifyWorkflowRunFeign`：`/console/api/apps/{appId}/workflows/draft/run`
- **Training 直传 DSL**：  
  - `DifyTrainingClient` / `DifyTrainingWorkflowManager`：`/api/training/execute`、`/api/training/execute/blocking`  
  - `FreeModeWorkflowServiceImpl`：自由模式流式/阻塞执行
- **知识库节点字段**：  
  - `StandardStepValidatorEngine`：`data.dataset_ids`（知识检索节点）
- **请求模型**：  
  - `DifyWorkflowRunRequest`：inputs、query、files、conversation_id 等  
  - `TrainingWorkflowRequest`：graph、inputs、userId、tenantId（无 appId）

