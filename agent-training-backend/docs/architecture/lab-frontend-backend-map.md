# 实训联调路由

页面路由由 [Vue Router](../../../agent-training-web/src/router/index.ts) 定义，浏览器路径还带有应用基路径 `/agent`。[网关配置](../../agent-training-service/service-gateway/src/main/resources/application.yml) 接收 `/agent/api/**`，使用 `StripPrefix=1` 转发到下游的 `/api/**`。

| 页面路由 | 功能 | 对外 API |
| --- | --- | --- |
| `/learning/training/:taskId/mode` | 选择实训模式 | `/agent/api/task/**` |
| `/learning/training/:taskId/standard` | 标准演练、步骤推进与运行 | `/agent/api/lab/standard/**` |
| `/learning/training/:taskId/experiment` | 自由实验与运行 | `/agent/api/lab/experiment/**` |
| Chatflow 运行面板 | 语音输入与播报 | `/agent/api/lab/speech/**` |
| `/learning/execution-trace` | 运行记录 | `/agent/api/executions/**`、`/agent/api/execution-trace/**` |
| `/learning/my-statistics` | 学生实训统计 | `/agent/api/execution-trace/**` |
| `/workspace/statistics` | 教师执行统计及单任务实时运行 | `/agent/api/execution-trace/**`、`GET /agent/api/lab/tasks/{taskId}/runtime-metrics` |
| `/workspace/task-manage` | 教师任务和步骤协议 | `/agent/api/task/**` |
| `/admin/execution-traces` | 管理员审计 | `/agent/api/admin/execution-traces/**` |

运行和步骤接口见[标准演练](standard-training.md)，运行时选择见[工作流保存与执行](workflow-architecture.md)。

## 教师按任务查看实时运行

在「执行统计」选择任务后，页面首次读取快照，随后每次请求完成约 2 秒后刷新。页面切到后台时暂停。Lab 用一个 PostgreSQL 快照统计该任务当前的学生人数，覆盖自由实验和标准演练。

| 字段 | 口径 |
| --- | --- |
| `waiting` | 仍在等待执行位的学生人数，状态为 `QUEUED` |
| `running` | 调度进入 `RUNNING` 的学生人数 |
| `oldestWaitMs` | 最早排队运行单从创建到本次采样的毫秒数。队列为空时为 `null` |

Lab 通过内部契约向 Task 核验当前登录教师是否获授权。响应使用 `Cache-Control: no-store`。授权教师和管理员能读取快照，其他教师和学生收到 403，匿名请求收到 401。

任务级监控授权保存在 Task 服务。教师创建任务时自动获得授权。已有任务的管理员可调用 `PUT /agent/api/admin/tasks/{taskId}/runtime-monitor-teacher`，请求体中的 `teacherId` 指定授予哪位教师，设为 `null` 撤销授权。升级现有库需执行 Task 的增量迁移。 [迁移文件](../../agent-training-service/service-task/src/main/resources/db/migration/V20261121_task_runtime_monitor_teacher.sql) · [角色型 Agent 实测](../verification/2026-11-15-teacher-task-monitor/README.md)
