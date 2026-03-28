# Obsidian 论文章节与仓库素材映射

本文是**写作提纲 + 索引**：正文叙述、动机与图表在 Obsidian 中打开 [../graduation-thesis-obsidian/](../graduation-thesis-obsidian/README.md)（仓库内唯一权威）撰写；技术细节可从下表链接的仓库文档复制后改写。

---

## 1. 论文章节 ↔ 工程文档

| 论文常见小节 | 主要参考（仓库路径） | Obsidian 中建议补充 |
| --- | --- | --- |
| 总体架构 / 微服务划分 | [agent-training-backend/docs/history/REFACTOR_LOG.md](../../agent-training-backend/docs/history/REFACTOR_LOG.md)；网关路由 [agent-training-backend/agent-training-service/service-gateway/src/main/resources/application.yml](../../agent-training-backend/agent-training-service/service-gateway/src/main/resources/application.yml) | 选型理由、与教学场景的关系 |
| 网关与对外路由 | [agent-training-backend/docs/architecture/teaching-gateway.md](../../agent-training-backend/docs/architecture/teaching-gateway.md)；同上 `application.yml` | 统一入口、SSE 相关响应头（如 standard-training） |
| 工作流保存与执行 | [agent-training-backend/docs/architecture/workflow-architecture.md](../../agent-training-backend/docs/architecture/workflow-architecture.md) | 全量透传、Sync-Before-Run、STANDARD / EXPERIMENT 对比 |
| 任务与教学约束（底图、白名单、graph_config） | [agent-training-backend/docs/architecture/teaching-gateway.md](../../agent-training-backend/docs/architecture/teaching-gateway.md) | WorkflowAdapter 用于校验与历史兼容时的边界，与运行主路径的关系 |
| 标准演练（STANDARD） | [agent-training-backend/docs/architecture/standard-training.md](../../agent-training-backend/docs/architecture/standard-training.md) | 教学状态机、步骤协议、学生体验 |
| App 池、并发、三源一致 | [workflow-architecture.md §8](../../agent-training-backend/docs/architecture/workflow-architecture.md)；本目录 [README.md 实现锚点表](README.md) | 资源受限、教学高峰 |
| 异常与统一响应 | [agent-training-backend/docs/architecture/ERROR_HANDLING.md](../../agent-training-backend/docs/architecture/ERROR_HANDLING.md) | 前后端契约、Feign 错误透传 |
| 前端实训功能（路由、运行记录、双条对比、自测） | [../guides/实训功能前端入口与测试说明.md](../guides/实训功能前端入口与测试说明.md)；[../graduation-thesis-obsidian/功能清单-与实现对照-当前版.md](../graduation-thesis-obsidian/功能清单-与实现对照-当前版.md) | 截图、测试用例设计；与代码不一致的旧述（Hook/回溯调试等）已剔除 |
| Lab 前后端 API 与路由对照 | [agent-training-backend/docs/architecture/lab-frontend-backend-map.md](../../agent-training-backend/docs/architecture/lab-frontend-backend-map.md) | 页面级说明 |
| 部署与运维 | [../ops/本地运行说明.md](../ops/本地运行说明.md)、[../ops/生产环境部署说明.md](../ops/生产环境部署说明.md) | 拓扑、安全与配置 |

---

## 2. 微服务与 Maven 模块（实现章节索引）

| 服务 / 模块 | 职责摘要 | 文档或入口 |
| --- | --- | --- |
| `service-gateway` | Spring Cloud Gateway，路由聚合 | `application.yml` 中 `spring.cloud.gateway.routes` |
| `service-user` | 用户、审计等 | `REFACTOR_LOG.md`、Feign API 包 |
| `service-task` | 任务仓库、Step Protocol 存储 | `teaching-gateway.md`、`standard-training.md`；教学向 AI 提示词见 [guides/标准演练任务设计-AI提示词参考.md](../guides/标准演练任务设计-AI提示词参考.md) |
| `service-lab` | 学生工作流、标准演练、自由实验、App 池、语音 | 下节子域表、`workflow-architecture.md` |
| `service-execution` | 执行轨迹、统计类 API | 与 `execution_trace` 相关 Controller |
| `service-dify-admin` | Dify 控制台能力、应用/知识库 | `API_DOCS.md`、`DIFY-app-api/` |
| `agent-training-common` | `ApiResponse`、全局异常、池错误码等 | `ERROR_HANDLING.md` |
| `agent-training-api` | Feign、DTO | `ARCH_PRINCIPLES.md` |
| `agent-training-infrastructure` | Dify Console / Published SDK | `DEVELOPER_GUIDE.md`、`java-dify-app-sdk.md` |

---

## 3. service-lab 子域（避免漏写模块）

| 子包（Java） | Controller / 核心服务 | 论文可写要点 |
| --- | --- | --- |
| `lab.standard` | `StandardTrainingController`、`StandardTrainingServiceImpl` | 视图聚合、步骤校验/推进、SSE 运行、预检、提交与重置 |
| `lab.workflow` | `StudentWorkflowController`、`LabWorkflowServiceImpl` 等 | 学生工作流 CRUD、与 task 底图关系 |
| `lab.freemode` | `FreeModeWorkflowController` | 自由实验模式 API 边界 |
| `lab.pool` | `WorkflowAppPoolController`、`WorkflowAppPoolQueueController`、`WorkflowAppPoolServiceImpl` | 分配/释放、队列、运维、审计事件 |
| `lab.speech` | `LabSpeechController`、`LabSpeechService` | TTS/STT 等与实训页集成 |

**Redis / 并发组件（同模块）**：`WorkflowRunLockManager`、`RunningWorkflowRegistryImpl`、`TraceIdFilter` — 锚点见 [README.md 实现锚点表](README.md)。

---

## 4. 前端大页与 Composable（与实现对齐）

| 区域 | 路径 | 说明 |
| --- | --- | --- |
| 标准演练 / 自由实验画布 | `agent-training-web/src/views/WorkflowWorkbench.vue` | 路由 `/learning/training/:taskId/standard` 与 `.../experiment`；标准模式下内嵌 `StandardTraining.vue` |
| 标准演练步骤与校验 UI | `agent-training-web/src/views/StandardTraining.vue` | 由 `WorkflowWorkbench` 在 `isStandardMode` 时挂载 |
| 运行预检与池相关 | `agent-training-web/src/composables/useWorkflowRun.ts` | `useStandardWorkflowRunPreflight`、`useWorkflowPool` |
| 池错误码 | `agent-training-web/src/constants/poolErrorCodes.ts` | 与后端 `PoolErrorCodes` 对齐 |
| 学生路由 | `agent-training-web/src/router/index.ts` | `/learning/...` |
| 教师路由 | 同上 | `/workspace/...`（含 `pool-monitor`、`task-manage`、`workspace/statistics`） |

---

## 5. Obsidian 写作自检清单

- [ ] 每个微服务有一段「职责 + 端口/注册方式」说明。
- [ ] service-lab 五个子域（standard / workflow / freemode / pool / speech）均有涉及或明确说明「不包含在本课题范围」。
- [ ] STANDARD 运行链路写清：App 池 → 同步 Draft → SSE → 释放 → `execution_trace`。
- [ ] 预检（preflight）+ 运行锁与论文「并发控制」呼应。
- [ ] 运行记录、双条 trace 对比或预检/池错误提示与实训说明或 [功能清单-与实现对照-当前版](../graduation-thesis-obsidian/功能清单-与实现对照-当前版.md) 一致。
