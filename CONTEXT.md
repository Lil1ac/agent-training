# CONTEXT.md — Agent 实训平台 领域术语表

> 本文档定义本项目的领域语言。所有架构讨论、代码评审、AI 辅助开发均应使用此处定义的术语。
> 格式参考 `.claude/skills/improve-codebase-architecture/LANGUAGE.md` 的模块/接口/接缝/深度等通用词汇；
> 本文档只收录 **本项目特有的领域概念**。

## 核心领域概念

**Task（任务）**
教学任务定义，包含任务元信息、关联的 Dify App 模板、GraphConfig（允许的节点/连线白名单）、Step Protocol（标准演练的步骤策略）。由教师通过 `service-task` 管理。
参见: [[#Step Protocol]], [[#GraphConfig]]

**Workflow（工作流）**
学生围绕一个 Task 创建的工作流实例。在 Dify DSL 中表示为 `graph` + `features` 的 JSON。前端 Vue Flow 画布是工作流的唯一真实数据源（Single Source of Truth）。

**Graph Data（图数据）**
工作流的 Dify DSL JSON 表示，存储在 PostgreSQL `jsonb` 字段中。包含 `nodes`、`edges`、`viewport` 以及每个节点的 `data`（含 `model`、`prompt_template` 等）。
参见: [[#Pass-Through Save]]

**App（Dify 应用）**
Dify 平台上的一个应用实例。有两种类型：`workflow`（普通工作流）和 `advanced-chat`（聊天工作流）。每个 App 有独立的 API Key、Draft Hash、Published 状态。

**App Pool（应用池）**
Dify App 的复用池。App 不再是按学生固定绑定，而是运行时从池中按需分配（allocate），用毕释放（release）。以 PostgreSQL 表 `workflow_app_pool` 为核心，Redis 辅助运行态互斥。
参见: [[#Slot]], [[#Allocate/Release]]

**Slot（槽位）**
App Pool 中的一个条目。一个 App ID 对应一个槽位。槽位有三个状态：`idle`（空闲）、`busy`（占用中）、`reserved`（保留）。槽位按 `app_mode` 分类（workflow / advanced-chat）。

**Allocate / Release（分配 / 释放）**
App Pool 的核心操作。Allocate：从池中获取一个 idle 槽位并标记为 busy（使用 `UPDATE … RETURNING` + `SKIP LOCKED`）。Release：将槽位标记回 idle（校验 `locked_by_user_id` 防恶意释放）。

**Sync-Before-Run（执行前同步）**
工作流执行的核心策略：
1. 从 Dify 获取当前 App 的 Draft Hash
2. 将 Hash 注入本地工作流 JSON
3. 调用 Dify update-draft API 同步本地到 Dify 侧
4. 同步成功后调用 Dify run API 执行
目的：确保 Dify 侧执行的是学生最新编辑的图，而非旧草稿。
参见: ADR-002

**Pass-Through Save（全量透传保存）**
前端提交的工作流 JSON 后端不做解析/合并，直接存入 PostgreSQL `jsonb`。前端是唯一真实数据源，避免后端合并逻辑导致 DSL 数据丢失。
参见: ADR-002

**Draft Hash（草稿哈希）**
Dify 为每个 App 的 Draft 生成的版本标识。Sync-Before-Run 必须先获取最新 Hash 才能成功同步。

## 实训模式

**Experiment Mode（自由实验）**
学生自由编辑工作流并运行。无步骤约束。工作流以 `mode='experiment'` 存储，可创建多个版本。运行也走 App Pool + Sync-Before-Run。

**Standard Mode（标准演练）**
教学引导模式。教师预设 Step Protocol，学生按步骤完成编辑任务。工作流以 `mode='standard'` 存储（每个 student+task 唯一）。含步骤校验、完成、提交等状态机操作。
参见: [[#Step Protocol]]

**Step Protocol（步骤协议）**
标准演练中定义每步可编辑能力（允许的节点类型、连线、可编辑字段）和校验策略（NODE_EXISTS、EDGE_EXISTS、FIELD_EQUALS 等）的 JSON 配置。由教师通过 Task 管理界面编辑。

**Step Validation（步骤校验）**
Standard Mode 下对当前步骤学生编辑结果的校验。校验策略由 Step Protocol 定义，后端 `StandardStepValidator` + `StandardStepValidatorEngine` 执行。

**Run Mutex（运行互斥）**
同一学生同一时间只允许运行一个工作流。后端通过 Redis 锁（`WorkflowRunLockManager`）+ 运行登记（`RunningWorkflowRegistry`）实现。前端发起前调用预检接口（preflight）。

## Dify 集成层

**Console SDK（Dify 控制台 SDK）**
封装 Dify Console API（Cookie/CSRF 认证），提供 App CRUD、草稿获取/同步、Draft Run 能力。包 `com.dify.infra.console`。入口：`DifyAppClient`、`DifyWorkflowClient`。
参见: ADR-001

**Published SDK（Dify 发布态 SDK）**
封装 Dify Published Service API（API Key 认证），提供 Workflow 运行（blocking/stream）、文件上传、AppInfo/Parameters 能力。包 `com.dify.infra.app`。入口：`DifyAppWorkflowClient`、`DifyAppInfoClient`、`DifyAppFilesClient`。
参见: ADR-001

**Client Facade（Client 门面）**
SDK 的唯一对外入口。业务代码只能注入 Client 类，严格禁止直接使用 SDK 内部的 Feign 接口或 Manager 类。这是架构宪法的硬约束。
参见: ADR-001

**Draft Run**
通过 Console API 以当前 Draft 内容执行工作流（不同于 Published API 以已发布版本执行）。教学主路径使用 Draft Run + App Pool。

## 执行与审计

**Execution Trace（执行轨迹）**
每次工作流运行的完整记录，包含执行状态（succeeded/failed/running）、SSE 事件流、节点级执行详情。存储在 `execution_trace` 表，由 `service-execution` 管理。

**Node Execution（节点执行）**
工作流中单个 Dify 节点的执行记录：输入、输出、耗时、状态。从 SSE 事件流中解析，附着于 Execution Trace。

**Execution Snapshot（执行快照）**
节点级别的输入/输出快照，与 Execution Trace 关联。

**Audit Log（审计日志）**
用户操作（角色变更、权限变更）和 App Pool 运维操作（槽位增删、强制释放）的审计记录。池审计通过 `PoolAuditEvent` + `PoolAuditEventListener` 异步落库。

## 架构术语（本项目专用）

**Feign Inner Call（Feign 内部调用）**
微服务间的 HTTP 调用，通过 `agent-training-api` 模块中定义的 Feign 接口（`@FeignClient`）+ `FeignInnerConfig` 配置实现。用于跨服务的业务协同（如 lab 调 execution 保存轨迹）。

**Three-Source Consistency（三源一致性）**
App Pool 的分布式一致性问题。三个数据源：PostgreSQL `workflow_app_pool`（槽位状态）、Redis RunningWorkflowRegistry（运行登记）、Redis WorkflowRunLockManager（用户互斥锁）。通过僵死回收 + 强制释放时的补偿清理来对齐。

**Stale Slot Reclaim（僵死槽位回收）**
进程崩溃或异常退出后，busy 槽位在超过 TTL 后被定时任务或分配前检查回收为 idle，同时清理对应的 Redis 运行登记和锁。

## 关联文档

- [ARCH_PRINCIPLES.md](agent-training-backend/docs/architecture/ARCH_PRINCIPLES.md) — 架构宪法
- [workflow-architecture.md](agent-training-backend/docs/architecture/workflow-architecture.md) — 工作流架构工程实现
- [docs/adr/](docs/adr/) — 架构决策记录
