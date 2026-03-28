# 论文素材库（Thesis Vault）

**全仓文档入口**（运维、指南、本目录总览）：请先阅读 [文档中心 README.md](../README.md)。

本目录沉淀与学位论文相关的**可追溯索引**：设计决策、架构文档、代码锚点之间的映射，便于写作时引用与扩展。

## 毕设向详细笔记（仓库内镜像，可同步到 Obsidian）

- **章节与素材映射（写作索引）**：[Obsidian章节与仓库素材映射.md](Obsidian章节与仓库素材映射.md)（论文章节 ↔ 工程文档、service-lab 子域、前端锚点、自检清单）
- **分模块加细表述**：[docs/graduation-thesis-obsidian/](../graduation-thesis-obsidian/README.md)（复制到 `D:\学习\毕业设计\项目文档` 的说明）
- **系统模块总览与功能对照（当前代码）**：`graduation-thesis-obsidian/系统模块总览与数据流.md`、`功能清单-与实现对照-当前版.md`（Obsidian 主本已同步时见同名笔记）
- 与下方 Obsidian 主本 **配合使用**：叙述性正文以本地库为准；仓库提供 **可追溯技术源与提纲**。

## 论文主本（Obsidian）

- **Canonical 目录**：`D:\学习\毕业设计\项目文档`
- **总目录（MOC）**：`00-MOC-项目文档总览.md`（Obsidian 内用 `[[00-MOC-项目文档总览]]` 打开）
- **计划完成度核对**：`架构重构-计划完成度核对.md`（对照重构类计划正文与落地差异）
- **冗余扫描入口**：`工程-冗余扫描记录.md`（链回本目录 `pruning-scan-report.md`）
- 正文以 Obsidian 笔记为准（含设计动机、Mermaid、运维 SOP 等）；本仓库表格仅作 **代码路径快速索引**。

## 依赖冗余扫描快照

- [pruning-scan-report.md](pruning-scan-report.md)（`depcheck` 等命令输出摘要）

## 1. 架构与设计文档（工程权威长文）


| 主题                  | 路径                                                                  |
| ------------------- | ------------------------------------------------------------------- |
| 工作流保存与执行、App 池、并发互斥 | `agent-training-backend/docs/architecture/workflow-architecture.md` |
| 标准演练与步骤协议           | `agent-training-backend/docs/architecture/standard-training.md`     |
| Lab API 与前端路由对照       | `agent-training-backend/docs/architecture/lab-frontend-backend-map.md` |
| 网关与教学路由             | `agent-training-backend/docs/architecture/teaching-gateway.md`      |
| 错误处理                | `agent-training-backend/docs/architecture/ERROR_HANDLING.md`        |
| 架构原则总览              | `agent-training-backend/docs/architecture/ARCH_PRINCIPLES.md`       |


## 2. 实现锚点（便于论文「实现章节」引用）


| 能力                                                 | 后端入口（包路径）                                                                   |
| -------------------------------------------------- | --------------------------------------------------------------------------- |
| App 池分配 / 僵死回收 / 三源补偿（DB + Redis 运行登记 + Redis 运行锁） | `com.agent.training.lab.pool.service.impl.WorkflowAppPoolServiceImpl`       |
| 池错误码常量（与前端对齐）                                      | `com.agent.training.common.exception.PoolErrorCodes`                         |
| 业务异常：HTTP `code` + 语义 `errorCode` + `ApiResponse.error` 嵌套 | `com.agent.training.common.exception.BusinessException`、`com.agent.training.common.model.ApiResponse` |
| 运行互斥锁（Token + Lua 释放）                              | `com.agent.training.lab.common.lock.WorkflowRunLockManager`                 |
| 运行中登记（Redis Hash）                                  | `com.agent.training.lab.common.timeout.RunningWorkflowRegistryImpl`         |
| lab 请求 TraceId（MDC + X-Trace-Id）                    | `com.agent.training.lab.common.web.TraceIdFilter`                           |
| 标准演练流式运行                                           | `com.agent.training.lab.standard.service.impl.StandardTrainingServiceImpl`  |
| 自由实验 / Lab 统一执行                                    | `com.agent.training.lab.common.service.impl.LabWorkflowServiceImpl`         |
| 池审计事件（Spring `ApplicationEvent` → 监听器落库）           | `com.agent.training.lab.pool.event.PoolAuditEvent`、`PoolAuditEventListener` |
| 标准演练运行预检 + 池 composable 统一出口                      | `agent-training-web/src/composables/useWorkflowRun.ts`（`useStandardWorkflowRunPreflight`、`useWorkflowPool` 再导出） |
| 前端池错误码常量                                           | `agent-training-web/src/constants/poolErrorCodes.ts`                         |


## 3. 后续可补充内容（按需扩展）

- 各章节的 Mermaid 图导出与编号（与正文图表清单对应）。
- 「研究问题 → 设计决策 → 代码位置」三线表。
- 实验与观测数据截图索引（Grafana 面板、压测结论等）。
