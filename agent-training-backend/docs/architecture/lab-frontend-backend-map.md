# Lab 相关前后端对照（API 前缀与页面）

便于论文「前后端设计」一节与联调对照：下列路径均经 **网关** `8080` 转发（见 `service-gateway/.../application.yml`）。

## 1. service-lab 对外 API 前缀

| API 前缀 | Controller（包路径简写） | 网关 route id（备忘） |
| :--- | :--- | :--- |
| `/api/standard-training/**` | `lab.standard.controller.StandardTrainingController` | `training-standard`（SSE 相关响应头） |
| `/api/student-workflow/**` | `lab.workflow.controller.StudentWorkflowController` | `training-workflow` |
| `/api/free-mode/**` | `lab.freemode.controller.FreeModeWorkflowController` | `free-mode` |
| `/api/lab/speech/**` | `lab.speech.controller.LabSpeechController` | `lab-speech` |
| `/api/lab/pool/**` | `lab.pool.controller.WorkflowAppPoolQueueController` | `lab-general`（与下项同属 `/api/lab/**`） |
| `/api/lab/admin/pool/**` | `lab.pool.controller.WorkflowAppPoolController` | `lab-general` |

> 别名：`/api/workflow/**` 重写为 `/api/student-workflow/**`（`training-workflow-alias`）。

## 2. 学生端前端路由 ↔ 主要调用的 API 形态

路由定义：`agent-training-web/src/router/index.ts`（前缀 `/learning`）。

| 前端路径 | 路由 name | 典型后端领域 |
| :--- | :--- | :--- |
| `/learning/training/:taskId/mode` | `learning-training-mode` | 模式选择（可能拉任务详情，属 task API） |
| `/learning/training/:taskId/standard` | `learning-training-standard` | `standard-training`、`student-workflow`（底图/保存视项目而定） |
| `/learning/training/:taskId/experiment` | `learning-training-experiment` | `student-workflow`、`free-mode`、执行与池相关 |
| `/learning/execution-trace` | `learning-execution-trace` | `/api/execution-trace/**`、`/api/executions/**` |
| `/learning/my-statistics` | `learning-my-statistics` | `/api/execution-trace/**`（统计类接口） |

标准演练画布实现入口：`WorkflowWorkbench.vue` 在 standard 模式下挂载 `StandardTraining.vue`。

## 3. 教师端前端路由 ↔ 主要调用的 API 形态

前缀 `/workspace`。

| 前端路径 | 路由 name | 典型后端领域 |
| :--- | :--- | :--- |
| `/workspace/task-manage` | `workspace-task-manage` | `/api/task/**`、标准协议编辑等 |
| `/workspace/pool-monitor` | `workspace-pool-monitor` | `/api/lab/admin/pool/**`、`/api/lab/pool/**` |
| `/workspace/statistics` | `workspace-statistics` | `/api/execution-trace/**` |
| `/workspace/execution-manage` | `workspace-execution-manage` | 执行管理、trace |
| `/workspace/student-task-progress` | `workspace-student-task-progress` | 任务进度相关 API |

## 4. 其它微服务（非 lab，常与前端正文同屏）

| API 前缀 | 服务 | 说明 |
| :--- | :--- | :--- |
| `/api/task/**` | service-task | 任务仓库、Step Protocol |
| `/api/executions/**`、`/api/execution-trace/**` | service-execution | 执行记录与统计 |
| `/api/users/**`、`/api/audit/**` | service-user | 用户与审计 |
| `/api/app/**`、`/api/knowledge/**` | service-dify-admin | Dify 应用与知识库管理 |

更细的 STANDARD 接口列表见 [standard-training.md](standard-training.md)；保存/执行/App 池总览见 [workflow-architecture.md](workflow-architecture.md)。
