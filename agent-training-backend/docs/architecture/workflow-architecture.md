# 工作流保存与执行

## 教学状态与图数据

教师管理草稿和 `referenceGraph`，发布后由 Task 提供版本化的教学模板。学员每个任务的 `experiment` 和 `standard` 分别在 `student_workflow` 保存图、进度和最近运行。任务发布版本不匹配时提示显式重置，历史轨迹仍可查看。详见[任务发布版本](task-publication.md)与[标准演练](standard-training.md)。

图采用 `training.flow/1`。任务配置使用外层 `graph`，画布内使用 `nodes`、`edges` 和可选的 `viewport`。节点的 `data.type` 定义操作，`parentId` 指定容器，`edge.port` 指定出口。保存时过滤 Vue Flow 自己的展示状态。草稿允许尚未填写的参数，执行时需要完整的依赖图。

## 运行入口与引擎

```mermaid
sequenceDiagram
    participant UI as 画布
    participant Lab as Lab
    participant PG as PostgreSQL
    participant Worker as Lab 节点执行器
    participant Resource as 资源服务
    participant Execution as 轨迹服务
    UI->>Lab: 请求 ID、图、输入
    Lab->>Resource: 校验引用与归属
    Lab->>PG: 进度锁、准入、冻结图和绑定
    Lab-->>UI: run_receipt
    Worker->>PG: 领取运行并写入节点开始事件
    Worker->>Resource: 按需调用模型、检索或读取文档
    Worker->>PG: 保存节点结果、终态与待审计载荷
    Lab-->>UI: 节点事件和终态
    Lab->>Execution: 按运行 ID 投递审计
    Execution-->>Lab: 落库确认
```

1. `LabWorkflowServiceImpl.prepareAndAdmit` 获取当前发布版本和有效图，解析附件、会话与资源引用。`WorkflowCompiler` 生成执行计划，`WorkflowRunAdmissionService` 在事务内检查进度和步骤约束，冻结实际请求。
2. [运行排队](workflow-run-queue.md)按配置控制等待位与执行位。事务提交后，`StudentRunWorker` 领取执行租约，`StudentWorkflowEngine` 重新确认资源修订并执行计划。`StudentProgram` 和 `WorkflowDag` 处理节点依赖及控制出口。
3. `StudentNodeJournal` 按节点实例记录事件。相同节点的不同迭代、循环轮次与 Agent 决策有独立标识。运行中途退出后，由下一位租约持有者核对节点日志。详见[恢复边界](../../../docs/adr/ADR-002-workflow-engine.md)。
4. `WorkflowRunQueueStream` 从数据库中继读取节点事件。阻塞和流式接口共用运行单，浏览器查询和[停止](workflow-stop-capacity.md)均使用 `runId`，不依赖请求命中的 Lab 实例。

## 增量试跑

学员显式选择增量试跑时，新运行附带 `baseRunId`。受理阶段锁定进度并校验基线，运行时重新检查资源绑定，按步骤依赖及实例编号读取上次成功的输出。命中仍会写当前运行的开始与结束事件，输出不重复计算旧模型用量。模型结果可能含有上轮采样，正式交卷要求当前图的完整成功运行。相同运行内的崩溃恢复和前端重连分别走原有检查点和事件重放。规则和排除项见[复用边界](../../../docs/adr/ADR-007-agent-evaluation-and-replay.md#四种请求的区别)。

## 聊天、工具与文件

`workflowMode` 取 `workflow` 或 `chat`。聊天在开始节点提供保留输入 `query`，以回答节点结束。续聊引用上一次成功运行，服务端核对本人、任务、模式、图与会话链。脚本由隔离执行服务处理，HTTP 和 MCP 只允许使用已登记的端点。详见[扩展能力](../../../docs/adr/ADR-005-native-chat-sandbox-tools-documents.md)。

资源服务管理[模型目录](model-ownership.md)、[文件与知识库](../../../docs/student-dataset-knowledge-design.md)。Lab 通过内部 API 按当前主体访问资源。模型令牌、私有桶密钥和工具凭据不会写入教学图。

## 审计写入

`WorkflowRunAuditPublisher` 通过 Feign 或 RabbitMQ 投递。Execution 在事务中写入 `execution_trace` 与 `execution_snapshot`，按平台运行 ID 去重。确认后根据图修订号和运行顺序更新最近运行指针。教师查阅使用交卷绑定的运行证据。见[运行单与审计补偿](workflow-run-reliability.md)。
