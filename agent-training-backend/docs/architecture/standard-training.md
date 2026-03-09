# STANDARD 标准演练模式（Guided Mode）架构说明

## 1. 设计原则（不可违反）

1. STANDARD 模式是“教学状态机”，在动态工作流之上增加步骤协议与 Hook 等约束。
2. STANDARD 的 `graph_data` 既用于教学校验（步骤、协议版本），也参与真实执行：运行时从 App 池分配实例，将当前 `graph_data` 同步为 Draft 后执行，用毕释放。
3. STANDARD 与 EXPERIMENT 均采用动态工作流 + App 池（分配 → 同步草稿 → 执行 → 释放）；发布态 API（老师发布的 Dify App）用于调试/对比等独立场景。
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

统一前缀：`/api/standard-training`

- `GET /view?userId&taskId`
  - 返回：任务信息、Step Protocol、当前 state、任务底图（可选）、发布态 parameters
- `POST /state/save-graph`
  - 入参：userId、taskId、graphData
  - 仅保存教学用 `graph_data`
- `POST /step/validate`
  - 校验当前步骤（不推进）
- `POST /step/complete`
  - 校验通过后推进到下一步（事务内更新 completed_steps 与 current_step_index）
- `POST /run/stream`
  - 仅当步骤完成后可调用
  - 从 App 池分配 → 同步学生 `graph_data` 为 Draft → 运行 Draft（SSE）→ 释放回池，并写入 `execution_trace`（STANDARD）

## 6. 前端路由与模式切换

前端不允许把 STANDARD/EXPERIMENT 放在同一个页面。

- `/training/:taskId/mode`：模式选择页
- `/training/:taskId/standard`：标准演练页
- `/training/:taskId/experiment`：自由实验页

