# Agent 学习平台领域术语

## 学习与工作流

项目定位为在线实训系统。学员自行选择实训任务或参加公开测试，教师账号承担配置任务、发布内容和查看自动评测结果等职责。

- **公开测试**。发布者将已发布的任务版本组合为一份可随时参加的测试。每个登录账号可浏览目录和公开榜，点击参加后获得编号。一次参与包含逐题的正式提交和核分结果。

- **任务（Task）**。教师在 `service-task` 管理的教学定义，含模板图、工作流类型及可选步骤协议。任务的模板图用于初始化学生进度。
- **任务发布版本（Task Publication）**。Task 保存的一份不可变教学内容快照。保存草稿不改变学生可见内容，显式发布才切换当前版本；内容未变的重复发布沿用原版本。进度、运行单和执行轨迹通过版本 UUID 关联快照，各服务之间没有数据库外键。
- **学生工作流（Student Workflow）**。学生围绕一个任务编辑的完整图。平台在 PostgreSQL 的 `student_workflow.graph_data` 中以 JSONB 保存，每个学生、任务、模式组合有独立进度。
- **自由实验（Experiment）**。学生编辑并运行工作流，`student_workflow.mode` 为 `experiment`。
- **标准演练（Standard）**。在相同的执行协议上增加教学校验和步骤推进。`mode` 为 `standard`，进度保存当前步骤、已完成步骤、协议版本和最近运行记录。
- **步骤协议（Step Protocol）**。任务上的步骤顺序、画布编辑策略和校验器配置。后端依据当前进度执行步骤校验，并对标准演练运行进行门禁。
- **运行请求（Run Request）**。本次提交的图、输入与运行配置。运行可以使用请求携带的图。Lab 保存有效图，再将转换后的 Dify DSL 发送给运行时。

## 执行与审计

- **Dify 引擎直调（`dify-engine`）**。Lab 向 Dify API 扩展提供的私有入口发送运行请求。扩展在运行上下文构造临时的 App 和 Workflow，交由 Dify 原生生成器执行。
- **运行作用域（Run Scope）**。Dify 扩展使用工作区、任务和工作流类型派生稳定的 App 形态标识，使用学生身份派生 EndUser。会话和上传文件沿用该上下文进行归属检查。
- **运行互斥（Run Mutex）**。直调模式在 Dify Redis 按工作区和学生登记进行中的运行，预检读取该状态，执行入口重新竞争锁。Dify API 进程另有本地并发槽位。
- **Dify 执行任务 ID（`task_id`）**。Dify 在 SSE 中返回的任务标识，用于下发停止命令。教学任务 ID、Dify 执行任务 ID、工作流运行 ID 和平台轨迹 ID 各有用途。
- **执行轨迹（Execution Trace）**。平台在 `execution_trace` 保存一次运行的状态、输入输出、耗时、节点事件与业务关联。标准演练和自由实验通过 `execution_mode` 区分。
- **节点快照（Execution Snapshot）**。`service-execution` 从轨迹提取具有索引的节点完成事件，批量保存到 `execution_snapshot`，用于回看节点输入和输出。
- **最近运行（Last Run）**。`student_workflow.last_run_id` 指向平台轨迹 ID，供实训进度读取最近结果及校验提交条件。

## 数据归属

- **服务运行账号（Service Database Role）**。每个数据库业务服务独立使用的 PostgreSQL 登录身份，仅拥有本服务表的业务读写权限。跨服务读取通过内部 API 完成，表归属清单在 `scripts/database/ownership.json`；模型和知识库表统一归 Dify Admin。
- **数据库维护账号（Database Maintenance Role）**。负责结构迁移和权限配置的独立维护身份，不注入业务进程。运行账号不拥有表，不执行 DDL；隔离部署由 `db-isolated` 启动门禁与部署权限检查配合保证。

## Dify 集成

- **Console SDK**。通过 Cookie/CSRF 调用 Dify Console API，服务于应用管理及教师导入任务时的草稿读取。
- **Published SDK**。通过 API Key 调用 Dify 发布态 Service API，用于发布应用或知识库等对应接口。
- **Client 门面**。业务模块通过 SDK 的 Client 访问 SDK 能力。引擎私有接口由 Lab 的 `GraphSnapshotRunClient` 访问。

参见 [工作流保存与执行](agent-training-backend/docs/architecture/workflow-architecture.md) 和 [架构决策](docs/adr/)。
