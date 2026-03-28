# STANDARD 标准演练模式（Guided Mode）架构说明

## 1. 设计原则（不可违反）

1. STANDARD 模式是“教学状态机”，在动态工作流之上增加 **步骤协议（Step Protocol）与前后端校验** 等约束。
2. STANDARD 的 `graph_data` 既用于教学校验（步骤、协议版本），也参与真实执行：运行时从 App 池分配实例，将当前 `graph_data` 同步为 Draft 后执行，用毕释放。
3. STANDARD 与 EXPERIMENT 均采用动态工作流 + App 池（分配 → 同步草稿 → 执行 → 释放）；发布态 API（API Key）可用于独立联调、第三方调用等，与教学主路径（Console 草稿 + 池）分离。
4. EXPERIMENT（自由实验）与 STANDARD 并存、可切换，但数据模型必须完全隔离、互不覆盖。

## 2. 数据模型拆分（并列，不继承）

### 2.1 学生自由实验工作流（EXPERIMENT）

- 表：`student_workflow`
- 语义：学生草稿工作流（创作空间）与草稿执行链路的存档。

### 2.2 学生标准演练教学状态（STANDARD）

- 表：`student_standard_state`（实际实现中与进度表 `student_task_progress` 等对应）
- 语义：一个学生在某个任务上的“步骤进度 + 教学用图数据”；该图数据既用于步骤校验，也用于运行时同步到 Dify 执行（动态工作流）。
- 核心字段：
  - `user_id` / `task_id`：绑定学生与关卡
  - `current_step_index`：当前步骤指针（UI 驱动与后端校验的唯一真相）
  - `completed_steps`：已完成 stepId 数组（必须由后端校验通过后写入）
  - `graph_data`：教学用图数据（jsonb），执行时同步到 App 池分配的实例后运行
  - `protocol_version`：协议版本锁定（用于升级/迁移策略）

### 2.3 工作流执行记录（EXECUTION）

- 表：`execution_trace`
- 语义：一次真实执行的审计记录（inputs/outputs/status/duration/run_id）。
- 关联规则：
  - EXPERIMENT：`workflow_id` 指向 `student_workflow.id`
  - STANDARD：`standard_state_id` 指向 `student_standard_state.id`

## 3. Step Protocol（步骤协议）

Step Protocol 属于“任务定义”，不属于学生状态。

- 表：`task_repository.standard_step_protocol`（jsonb）
- 后端下发结构（示例）：

```json
{
  "mode": "STANDARD",
  "taskId": "...",
  "version": "v1",
  "steps": [
    {
      "stepId": "S1_ADD_START",
      "index": 0,
      "title": "添加起点节点",
      "guide": "将 Start 放入画布并配置输入变量...",
      "policy": {
        "allowMoveNode": true,
        "allowDeleteNode": false,
        "allowAddNodeTypes": ["start"],
        "allowConnect": [{ "fromType": "start", "toType": "llm" }],
        "editableFields": { "start": ["data.variables"] }
      },
      "validators": [
        { "type": "NODE_COUNT", "nodeType": "start", "min": 1, "max": 1, "message": "必须且只能有一个 Start" }
      ]
    }
  ]
}
```

## 4. 后端服务拆分

- 标准演练逻辑位于 **service-lab** 模块内（`StandardTrainingServiceImpl` 等），无独立微服务 `service-standard-training`。
- 职责：
  - 维护 `student_standard_state`（或与 `student_task_progress` 等进度表对应）
  - 读取 Task 的 `standard_step_protocol`
  - 提供 step 校验/推进 API（教学状态机）
  - 从 App 池分配实例，将学生 `graph_data` 同步为 Draft 后执行（动态工作流），执行完毕释放回池，并写入 `execution_trace`（STANDARD）

## 5. API 约定（STANDARD）

统一前缀：`/api/standard-training`（经网关 `service-gateway` 转发；SSE 路由可配置 `X-Accel-Buffering: no` 等响应头，见网关 `application.yml` 中 `training-standard` 路由）。

实现类：`StandardTrainingController` → `StandardTrainingService` / `StandardTrainingServiceImpl`。

### 5.1 只读与聚合

| 方法 | 路径 | 说明 |
| :--- | :--- | :--- |
| GET | `/view?userId=&taskId=` | 页面首屏：任务信息、Step Protocol、当前进度状态、底图与发布态 parameters 等（具体字段以 `StandardTrainingViewDTO` 为准） |
| GET | `/run/preflight?userId=` | **运行前预检**：根据 Redis 运行锁与运行中登记判断是否已有进行中的实验；`run/stream` 前应先调用，见下文 §7 |
| GET | `/app-info?taskId=` | Dify 应用展示信息（name、description、custom_disclaimer 等），供标准演练页展示 |

### 5.2 状态与步骤（教学状态机）

| 方法 | 路径 | 说明 |
| :--- | :--- | :--- |
| POST | `/state/save-graph` | Body：`SaveStandardGraphRequest`（userId、taskId、graphData）。**仅持久化**教学用 `graph_data`，不做步骤业务校验 |
| POST | `/step/validate` | Body：`StepActionRequest`。按 `current_step_index` 加载 Step Protocol 中当前步校验器，**不推进**步骤 |
| POST | `/step/complete` | Body：`StepActionRequest`。校验通过后事务内更新 `completed_steps`、`current_step_index` |
| POST | `/state/submit` | Body：`SubmitTaskRequest`（userId、taskId）。将进度置为已提交；前置条件由服务层校验（如步骤已完成、至少执行过一次工作流等） |
| POST | `/reset` | Body：`ResetStandardStateRequest`（userId、taskId）。清空/重置该生该任务的演练进度，下次从头开始 |

### 5.3 运行（SSE）、停止与文件

| 方法 | 路径 | 说明 |
| :--- | :--- | :--- |
| POST | `/run/stream` | Body：`RunStandardRequest`。`Content-Type: text/event-stream`。服务端在响应体上再设置 `Cache-Control: no-cache` 等（见 Controller `sseResponse`） |
| POST | `/run/stop` | Body：`StopRunRequest`（userId、taskId、difyTaskId）。停止进行中的流式任务；`difyTaskId` 来自 SSE 事件中的 `task_id` |
| POST | `/run/upload-file` | `multipart/form-data`：`file`、`userId`、`taskId`。返回上传文件 id，供 `run` 的 inputs 中文件类型变量引用 |

**运行语义（与 Controller 注释对齐以代码为准）**：标准演练执行走 **Console Draft**：从 **App 池**分配应用实例 → 将学生当前 `graph_data` **同步为 Draft**（Sync-Before-Run）→ **运行 Draft**（SSE）→ **释放回池**，并写入 `execution_trace`（`executionMode` 标识 STANDARD）。与「仅发布态 API Key 调发布应用」的独立联调路径不同。

### 5.4 推荐前端调用顺序（论文可画时序图）

1. `GET /view` 加载页面。
2. 编辑画布期间可多次 `POST /state/save-graph`。
3. 每步：`POST /step/validate` → 通过后 `POST /step/complete`。
4. 全部步骤完成后若要运行：
   - 先 `GET /run/preflight`；若后端判定已在运行则提示用户，**勿**发起 SSE。
   - 若需文件输入，先 `POST /run/upload-file`，将返回的 id 填入 inputs。
   - `POST /run/stream` 消费 SSE；必要时 `POST /run/stop`。
5. 任务收尾：`POST /state/submit`（在业务规则允许时）。

## 6. 与 App 池、运行锁、预检的关系

标准演练与自由实验共用 **App 池**与「分配 → 同步草稿 → 执行 → 释放」主路径；同一学生**同一时间仅允许一个**工作流运行，由 Redis **运行锁**（`WorkflowRunLockManager`）与 **运行中登记**（`RunningWorkflowRegistry`）保证。预检接口与三源（DB 池槽位 / 登记 / 锁）补偿细节见 [workflow-architecture.md](workflow-architecture.md) **§8**（单学生并发治理、§8.5 三源补偿），不在本文重复展开。

前端统一逻辑可参考：`useStandardWorkflowRunPreflight`、`useWorkflowPool`（仓库 `agent-training-web/src/composables/useWorkflowRun.ts`）。

## 7. 前端路由与模式切换

学生端路由前缀为 **`/learning`**（见 `agent-training-web/src/router/index.ts`）。STANDARD 与 EXPERIMENT **不得**混在同一交互页；标准演练页内可嵌套子组件（如 `WorkflowWorkbench` → `StandardTraining`）。

| 路径 | 说明 |
| :--- | :--- |
| `/learning/training/:taskId/mode` | 模式选择 |
| `/learning/training/:taskId/standard` | 标准演练（画布 + 步骤协议 + 校验本步） |
| `/learning/training/:taskId/experiment` | 自由实验 |

**历史说明**：曾文档化的「实训 Hook（Pre/Post）」未在当前 `service-lab` 主路径实现；前端入口与自测步骤以 **`docs/guides/实训功能前端入口与测试说明.md`（当前版）** 为准。

