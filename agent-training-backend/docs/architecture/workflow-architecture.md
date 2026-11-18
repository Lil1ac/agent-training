# 工作流保存与执行

## 教学状态与图数据

`service-task` 提供任务模板、工作流类型及标准演练的步骤协议。Lab 按 `user_id`、`task_id` 和 `mode` 保存学生进度，图存入 PostgreSQL `student_workflow.graph_data`（JSONB）。标准演练还记录当前步骤、已完成步骤及协议版本，运行时检查步骤是否已完成。

协议版本由规范化内容的 SHA-256 前 128 位计算，存入现有 32 字符字段。即使教师保留原 `version` 标签或步骤数量不变，规则变化也会使旧进度失效。旧进度仍可读取，标准演练需明确重置后才能继续保存、完成步骤、运行和提交；首页及编辑器显示“步骤已更新”。重置清除草稿和步骤进度、加载当前模板，不删除历史执行轨迹。完成判定同时检查步骤索引和每个步骤 ID，单纯越界的索引不能代表已完成。

`LabController` 提供 `/api/lab/{mode}/**`。网关对外接收 `/agent/api/lab/{mode}/**`，去掉 `/agent` 后路由到 Lab。网关和 Lab 都验证访问令牌；运行、停止、文件上传和预检使用的 `X-User-Id` 必须与令牌一致。保存、重置、步骤推进及查询由 `RequestIdentity` 校验本人或教师审阅权限，学生不能通过请求中的 `userId` 替换身份。

## Dify 引擎直调

1. `LabServiceImpl` 负责运行入口和幂等重放；`LabWorkflowServiceImpl.prepareAndAdmit` 统一读取任务、优先选择请求图并回退到已保存图，准备 inputs、query、files 和会话参数。流式、聊天流式和阻塞入口共用这条流程。空字符串和 null 输入被过滤，0/false 保留；聊天系统字段不混入自定义 inputs。变量覆盖中 null 表示沿用，空数组表示清空；阻塞运行同样保留文件和会话参数。
2. `WorkflowResourceAuthorization` 先提取有效图中引用的知识库 ID，向 Dify 管理服务批量校验本人或教师共享权限；校验失败不创建运行单、不调用引擎。随后 `WorkflowRunAdmissionService` 在进度行锁内校验图与标准演练步骤，保存有效图并创建运行单。提交事务后分发，工作流和聊天工作流共用运行编排。跨服务资源校验在行锁事务外完成。
3. `GraphSnapshotRunClient` 深拷贝图并转换成 Dify DSL，附上本次运行 ID、教学任务和学生标识，向 Dify 的 `/internal/agent-training/v1/engine/runs/stream` 发起内网请求。
4. Dify 扩展校验请求，基于目标工作区创建请求上下文中的 App 与 Workflow，由原生生成器和 GraphEngine 调度节点。会话、父消息及本地上传文件在运行作用域内校验。
5. `LabWorkflowExecutionService` 转发 SSE 并聚合运行和节点事件。阻塞入口消费同一上游流，读取 `workflow_finished` 作为结果。

前端普通/聊天、标准/实验四种组合共用 `executeWorkflowRun` 管理加载状态、运行 ID、SSE 与结束清理，步骤门禁和聊天消息入列仍由各入口负责。SSE 数据解析集中在 `utils/difySSE.ts`；主动停止仍等待后端确认，断开浏览器连接不直接显示“已停止”。

Dify 导出的 `integer` / `float` 环境变量和会话变量统一适配为编辑器的 `number`，保留 0、小数和原变量 ID，保存及运行不降级成字符串。聊天失败在回复区显示具体原因；重置进度或模板时同时清除当前会话引用，避免新模板沿用旧会话变量。历史执行轨迹仍可在运行记录查看。

| 责任 | 实现位置 |
| --- | --- |
| 教学任务、步骤、图持久化和进度 | `service-task`、`service-lab` |
| 图转换、运行参数、事件转发和审计聚合 | `GraphSnapshotRunClient`、`LabWorkflowExecutionService` |
| 运行作用域、用户互斥、节点执行和原生运行历史 | [Dify 扩展运行时](../../../dify-snapshot-runtime/README.md) |
| 教学执行轨迹、节点快照、统计查询 | `service-execution` |

## 并发、超时与停止

- 预检读取运行时状态，查询失败时 Lab 返回未运行。实际准入仍由执行入口裁决。
- 直调运行时按 Dify 工作区和学生使用 Redis `SET NX EX`。释放前对比本次持有的令牌。每个 Dify API 进程还有四个本地槽位，满载时返回 `runtime_busy`，同学生已有运行时可返回 `workflow_running`。
- Java 快照客户端默认总时限为 180 秒。浏览器离开时，Lab 持久化停止意图并保留同一上游观察器，继续收集终态；引擎链路本身断开或超时则保留 UNKNOWN，并尝试停止。
- 主动停止使用 `run_receipt` 中的平台运行 ID。Dify 在启动原生队列前绑定控制 ID，按学生和教学任务校验后接受命令。停止意图、命令接受、真实终态分别记录，前端保持 SSE 等待确认。
- Dify 私有容量接口按进程返回活动数和峰值。HTTP 连接额度与执行槽位分别配置。故障验证及容量对照见[停止确认与容量基线](workflow-stop-capacity.md)。

## 审计写入

Lab 先在 PostgreSQL 受理本次运行，再调用 Dify。收到确定的引擎终态后，Lab 在 `lab_workflow_run` 一次写入状态、终态事件和待投递的审计载荷。启动前的业务拒绝保留在运行单中。引擎终态不可确认时，运行单标记为 `UNKNOWN`。

`WorkflowRunAuditPublisher` 通过携带短期服务令牌的内部 Feign 契约，将审计载荷投递到执行服务，投递失败可重试。`ExecutionServiceImpl.saveTrace` 在同一事务中保存 `execution_trace` 和批量节点快照 `execution_snapshot`。Lab 在确认审计投递时依据图版本和运行序号推进最近运行指针。学生不能调用内部审计写入接口，公开轨迹和快照查询继承轨迹拥有者的访问权限。

运行幂等、状态查询、补偿及验证见[工作流运行单与审计补偿](workflow-run-reliability.md)。

## 配置

按 [Dify 运行时配置](../../../dify-snapshot-runtime/README.md) 启动 API 扩展，并向 Lab 注入运行时地址与服务密钥。

接口和联调顺序见[标准演练](standard-training.md)及[实训功能自测](../../../docs/guides/实训功能前端入口与测试说明.md)。

## 任务发布版本

Task 的发布快照隔离教师草稿与学生可见教学内容。Lab 在创建/重置进度时绑定发布版本，在运行受理时冻结版本编号并传入 Execution 审计。协议摘要包含发布版本，因此模板变更也要求旧进度明确重置。详见[任务发布与版本绑定](task-publication.md)，包含迁移与兼容策略。
