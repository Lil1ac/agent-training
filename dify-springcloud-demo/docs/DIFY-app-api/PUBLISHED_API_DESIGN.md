# Dify 发布态 API 梳理与 PublishAPI 封装优化

本文档基于 `difyappapi.md` 重新梳理发布后应用的 Service API，给出 PublishAPI 封装优化建议，以及利用这些 API 完成实训系统的功能设计思路。

---

## 一、发布态 API 完整清单

Base URL: `{dify.app.base-url}`，规范为带 `/v1` 的根（如 `http://localhost/v1`）。  
鉴权：`Authorization: Bearer {APP_API_KEY}`。

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/workflows/run` | 执行当前发布版本 Workflow（blocking/streaming） |
| POST | `/workflows/:workflow_id/run` | 执行**指定版本** Workflow（用于固定版本、A/B 等） |
| GET | `/workflows/run/:workflow_run_id` | 根据 run_id 获取单次执行结果与状态 |
| POST | `/workflows/tasks/:task_id/stop` | 停止流式任务（需传 `user`，与发起请求一致） |
| POST | `/files/upload` | multipart 上传文件，返回 `id` 供 inputs 引用 |
| GET | `/workflows/logs` | 分页查询执行日志（keyword、status、user、page、limit） |
| GET | `/info` | 应用基本信息（name、description、tags、mode、author_name） |
| GET | `/parameters` | 应用参数：输入表单、文件上传配置、系统参数（大小限制等） |
| GET | `/site` | WebApp 站点配置（标题、图标、免责声明、语言等） |

### 1.1 关键请求/响应要点

- **workflows/run**
  - 必填：`inputs`（object）、`response_mode`（`streaming` \| `blocking`）、`user`（终端用户标识，应用内唯一）。
  - 可选：`files`、`trace_id`（支持 Header `X-Trace-Id`、Query、Body 三种方式，便于与业务 trace 打通）。
  - 文件变量：`inputs` 中可为文件列表，每项含 `type`（document/image/audio/video/custom）、`transfer_method`（`remote_url` \| `local_file`）、`upload_file_id` 或 `url`。
- **workflows/run/:workflow_run_id**
  - 返回：`id`、`workflow_id`、`status`（running/succeeded/failed/stopped）、`inputs`/`outputs`、`error`、`elapsed_time`、`total_tokens`、`created_at`/`finished_at`。
- **workflows/tasks/:task_id/stop**
  - Body：`user`（必填，与发起 run 时一致）。
- **files/upload**
  - multipart：`file` + `user`（与后续 run 的 user 一致）。
  - 响应：`id`、`name`、`size`、`extension`、`mime_type`、`created_at` 等。
- **workflows/logs**
  - Query：`keyword`、`status`（succeeded/failed/stopped）、`page`、`limit`、`created_by_end_user_session_id`、`created_by_account`。
  - 用于按用户/状态检索历史运行记录，便于实训「我的运行记录」、统计与排查。

---

## 二、PublishAPI 封装优化建议

### 2.1 当前用法与已实现

- **已有**：`DifyAppWorkflowClient`（run blocking/stream、指定版本 run、getRunStatus、stopTask、listLogs）、`DifyAppInfoClient`（info/site/parameters）、`DifyAppFilesClient`（upload）。
- **业务使用**：标准演练用 `runWorkflowStream` + `getParametersBlocking`；任务发布前用 `getParameters` 校验 API Key。
- **已补齐**（SDK 中已实现）：
  - 获取单次运行状态：`getWorkflowRunBlocking` / `getWorkflowRun(apiKey, workflowRunId)`（Mono）。
  - 停止任务：`stopWorkflowTaskBlocking` / `stopWorkflowTask(apiKey, taskId, request)`（Mono）。
  - 执行日志分页：`listWorkflowLogsBlocking` / `listWorkflowLogs(apiKey, query)`（Mono）。
  - 指定版本运行：`runWorkflowByIdBlocking` / `runWorkflowByIdStream`。
- **本次优化**：run 请求在 `WorkflowRunRequest.traceId` 有值时自动设置 **X-Trace-Id** Header（推荐优先级）；Client 增加响应式方法 `getWorkflowRun`、`stopWorkflowTask`、`listWorkflowLogs`，便于在响应式链中使用无需 `.block()`。

### 2.2 封装结构（当前 SDK）

```
agent-training-dify-published-sdk
├── client/
│   ├── DifyAppWorkflowClient   # run blocking/stream；runWorkflowById*；getWorkflowRun*；stopWorkflowTask*；listWorkflowLogs*
│   ├── DifyAppInfoClient       # info / site / parameters
│   └── DifyAppFilesClient      # upload
├── workflow/manager/
│   └── DifyAppWorkflowManager  # 所有 run 请求在 request.traceId 有值时设置 X-Trace-Id Header
├── dto/
│   ├── WorkflowRunRequest      # 含 traceId（已支持 X-Trace-Id 透传）
│   ├── WorkflowRunStatusResponse, WorkflowLogsQuery, WorkflowLogsResponse, StopTaskRequest/Response 等
│   └── ...
└── exception/
    └── DifyAppApiException      # 统一错误处理
```

### 2.3 具体优化点

1. **统一 Base URL 与鉴权**  
   保持现有方式：每个请求带 `Authorization: Bearer {apiKey}`，Base URL 从配置读取并规范为 `/v1`。

2. **Trace 透传**  
   - 在 `WorkflowRunRequest` 中增加 `traceId`（可选）。  
   - SDK 内部优先从 Request 取 `traceId`，若有则设置 Header `X-Trace-Id`，便于与实训系统已有的 trace 串联。

3. **错误处理**  
   - 将 Dify 返回的 4xx/5xx 与 body 中的 `code`（如 `invalid_param`、`app_unavailable`、`workflow_request_error`）映射为 `DifyAppApiException` 或业务可识别的错误码，便于前端/网关统一提示。

4. **停止任务**  
   - 封装 `stopTask(apiKey, taskId, user)`，仅用于流式模式；调用方需保存流式返回中的 `task_id`，在「取消运行」时调用。

5. **查询单次运行状态**  
   - 封装 `getRunStatus(apiKey, workflowRunId)`，用于：轮询结果（blocking 超时场景）、或前端在刷新后根据 `workflow_run_id` 拉取最终状态与 outputs。

6. **执行日志**  
   - 封装 `getLogs(apiKey, keyword, status, createdByEndUserSessionId, page, limit)`，返回分页列表，便于做「我的运行记录」、按用户/任务统计、失败排查。

7. **指定版本运行**  
   - 若实训需要固定某次发布版本（例如按「任务」绑定某一 workflow 版本），可增加 `runWorkflowByVersion(apiKey, workflowId, request)`，内部调用 `POST /workflows/:workflow_id/run`。

8. **文件上传与 inputs**  
   - 保持「先 upload 得 id，再在 inputs 里传文件变量」的流程；可在文档或 Facade 中提供「上传 + 构建 file 变量 + run」的示例，减少业务方拼装错误。

### 2.4 推荐接口契约（方法签名参考）

以下为建议在 `DifyAppWorkflowClient` / 其他 Client 中暴露的方法，便于实现或扩展时对照。

```text
// DifyAppWorkflowClient 建议补充
Mono<WorkflowRunStatusResponse> getRunStatus(String apiKey, String workflowRunId);
Mono<Void> stopTask(String apiKey, String taskId, String user);
Mono<WorkflowLogsResponse> getLogs(String apiKey, String keyword, String status,
    String createdByEndUserSessionId, Integer page, Integer limit);
Flux<ServerSentEvent<WorkflowStreamEvent>> runWorkflowByVersion(String apiKey,
    String workflowId, WorkflowRunRequest request);   // 指定版本 run

// WorkflowRunRequest 建议增加
String traceId;   // 可选，若设置则 SDK 写 X-Trace-Id header
```

```text
// DTO 建议
WorkflowRunStatusResponse: id, workflow_id, status, inputs, outputs, error,
  total_steps, total_tokens, created_at, finished_at, elapsed_time
WorkflowLogsRequest: keyword, status, createdByEndUserSessionId, createdByAccount, page, limit
WorkflowLogsResponse: page, limit, total, has_more, data[]
```

---

## 三、利用发布态 API 的实训系统功能设计

以下功能均基于**发布态 API**（API Key 鉴权），不依赖 Console 登录。

### 3.1 已具备能力（可直接沿用）

- **标准演练-运行工作流**：完成步骤后，用 `POST /workflows/run`（streaming）执行，前端消费 SSE，并保存审计（run_id、outputs、status、耗时）。
- **任务发布前校验**：发布前用 `GET /parameters` 校验 API Key 是否有效、应用是否可访问。
- **动态参数表单**：进入标准演练页时用 `GET /parameters` 拉取 `user_input_form`、`file_upload`，渲染输入项与文件上传限制，再提交到 `inputs`。

### 3.2 建议新增/强化的功能

1. **「我的运行记录」与运行详情**  
   - **API**：`GET /workflows/logs`（按 `created_by_end_user_session_id` = 当前用户标识），可选 `status`、`keyword`。  
   - **功能**：列表展示某任务/某应用下的历史执行（时间、状态、耗时、简要结果），点击某条用 `GET /workflows/run/:workflow_run_id` 拉详情与完整 outputs。  
   - **价值**：学生可回顾历次提交、教师可抽样查看某学生的执行记录。

2. **运行中「取消」**  
   - **API**：流式 run 时保存返回的 `task_id`，调用 `POST /workflows/tasks/:task_id/stop`（body 传 `user`）。  
   - **功能**：前端在流式输出时提供「停止」按钮，避免长时间等待或误操作。  
   - **注意**：user 需与发起 run 时一致（建议用当前 userId 或 session 稳定标识）。

3. **按任务/应用维度的简单统计**  
   - **API**：`GET /workflows/logs` 分页 + 按 `created_by_end_user_session_id` 过滤。  
   - **功能**：统计某任务下成功/失败次数、平均耗时（若 Dify 未直接提供，可由 logs 列表的 `elapsed_time` 在业务侧聚合）。可用于教师端「任务完成情况」或「应用健康度」看板。

4. **固定版本执行（可选）**  
   - **API**：`POST /workflows/:workflow_id/run`。  
   - **场景**：任务与「某次发布版本」强绑定，避免 Dify 侧再次发布后行为变化。在任务配置中存 `workflow_id`（从 Dify 版本历史复制），执行时走指定版本接口。  
   - **与当前 run 的区别**：当前用 `POST /workflows/run` 始终是「当前发布版本」；指定版本适合对版本敏感的实验。

5. **应用信息与站点配置的展示**  
   - **API**：`GET /info`、`GET /site`。  
   - **功能**：任务详情或「关于本应用」中展示 name、description、icon、免责声明等，提升体验与合规（若需要展示 Dify 的 custom_disclaimer）。

6. **带文件输入的标准演练**  
   - **API**：`POST /files/upload` + `POST /workflows/run`（inputs 中带文件变量）。  
   - **功能**：学生上传文档/图片后，再点击「运行」，后端先 upload（user 与 run 一致），再把得到的 `upload_file_id` 填入对应变量执行。  
   - **参数**：`GET /parameters` 的 `file_upload` 已说明类型与数量限制，前端可据此限制上传个数与类型。

7. **Blocking 与超时后的状态补偿**  
   - **API**：`POST /workflows/run`（blocking）若因 100s 等超时断开，可保存返回的 `workflow_run_id`（若流式已返回过）或从业务侧记录；再用 `GET /workflows/run/:workflow_run_id` 轮询获取最终 status 和 outputs。  
   - **功能**：避免「前端超时但后端已执行完成」时用户看不到结果。

### 3.3 与现有模块的衔接

- **标准演练（StandardTraining）**：已用 run stream + parameters；可在此基础上增加「取消」、运行记录列表、运行详情（由 logs + get run status 支持）。  
- **任务管理（Task）**：发布前校验已用 parameters；可增加「绑定 workflow_id（可选）」配置项，供指定版本执行。  
- **执行/审计（Execution）**：当前已存 run_id、status、outputs；可与 `GET /workflows/logs` 对齐 user 标识，便于按用户查询与报表。

### 3.4 用户标识（user）约定

- 发布态 API 要求 `user` 在应用内唯一，且 stop、logs 等依赖与 run 时一致。  
- **建议**：实训中统一使用「当前登录用户 ID」（如 UUID）或「userId_taskId」这类稳定字符串，避免匿名或每次随机，以便运行记录、停止、日志查询都可用同一 user。

---

## 四、落地优先级与实施清单

| 优先级 | 功能 | 使用的 API / SDK 方法 | 落地位置建议 | 工作量 |
|--------|------|------------------------|--------------|--------|
| **P0** | 运行中取消 | 流式返回里取 `task_id` → `stopWorkflowTask(apiKey, taskId, StopTaskRequest(user))` | 标准演练 / 学生工作流 运行中的「停止」按钮 | 小 |
| **P0** | 我的运行记录列表 | `listWorkflowLogs(apiKey, query)`，query 里设 `createdByEndUserSessionId=userId`、分页 | 新页面或任务详情下 Tab：「运行记录」 | 中 |
| **P0** | 单条运行详情 | `getWorkflowRun(apiKey, workflowRunId)`，由列表的 workflow_run.id 进入 | 运行记录行点击「查看详情」弹窗/抽屉 | 小 |
| **P1** | 带文件的标准演练 | `DifyAppFilesClient.uploadFile` → 将 `upload_file_id` 填入 inputs 再 `runWorkflowStream` | 标准演练页：文件上传组件 + 与 parameters 的 file_upload 配置联动 | 中 |
| **P1** | 教师端任务统计 | 同上 `listWorkflowLogs` 按任务维度（需业务层把 taskId 与 appApiKey 关联），聚合成功/失败、耗时 | 任务管理或统计看板 | 中 |
| **P2** | 任务绑定固定版本 | 任务表增加可选 `dify_workflow_id`，执行时用 `runWorkflowByIdStream` | 任务配置表单 + StandardTrainingServiceImpl 分支：有 workflowId 则走 ById | 小 |
| **P2** | 应用信息展示 | `DifyAppInfoClient.getInfo` / `getSite`，任务详情或关于页展示 | 任务详情页 / 关于本应用 | 小 |
| **P2** | 超时后补偿 | 前端超时后保存 `workflow_run_id`，提供「查看结果」按钮，调 `getWorkflowRun` 拉最终状态与 outputs | 标准演练结果区 | 小 |

**实施顺序建议**：先做 P0（取消 + 运行记录 + 详情），再按需做 P1（文件输入、统计）、P2（固定版本、应用信息、超时补偿）。

---

## 五、小结

| 维度 | 状态 / 建议 |
|------|----------------|
| **API 与 SDK** | 已就绪：Run（含指定版本）、Get Run Status、Stop Task、List Logs、Files Upload、Info/Parameters/Site；traceId 透传 X-Trace-Id、响应式方法已加。 |
| **实训功能** | 运行记录与详情、运行中取消、按用户/任务统计、可选固定版本、带文件输入的标准演练、超时后状态补偿；统一 user 为当前用户 ID。 |

按上述清单分优先级落地，即可用发布态 API 完整支撑实训系统的运行、记录、统计与体验优化。
