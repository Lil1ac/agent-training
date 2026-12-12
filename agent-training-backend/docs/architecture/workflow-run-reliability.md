# 工作流运行单与审计补偿

运行单是 Lab 对一次 Dify 执行的持久记录。它记录这次请求有没有被受理、用了哪版图、收到了什么终态，以及教学审计是否已投递。

| 场景 | 实现与取舍 |
| --- | --- |
| 客户端重发 | 前端为一次运行生成 `requestId`，重发沿用。后端按学生、任务、模式和请求 ID 查重，并比较排序后的请求 JSON 的 SHA-256 摘要。重复请求读原运行单，参数变化返回 `run_request_conflict`。PostgreSQL 唯一约束兜底。旧客户端省略 ID 时，每次请求由服务端生成一个 ID。 |
| 多实例同时受理 | 用 `FOR UPDATE` 锁定学生进度，锁内复查请求、校验步骤、保存图和创建运行单。事务提交后才发 Dify 请求。进度行锁约束受理顺序，不跨网络调用持有。 |
| 图版本与提交 | PostgreSQL 比较 JSONB 内容，图变化才推进 `graph_revision`，重置始终推进一次。运行单保存版本和图快照。标准演练在进度行锁内检查步骤和当前画布，对当前版本的最近运行要求 `SUCCEEDED`。Lab 在同一事务写入提交状态和 `submitted_run_id`，并登记交卷记录。已确认的引擎成功可以在审计待投递时提交。教师通过独立的交卷记录读取当次运行。 |
| 终态与审计 | 收到 Dify 终态后，Lab 在同一 SQL 更新中保存运行状态、终态事件和审计载荷，再转发终态 SSE。每次运行最多一份待投递审计，直接用运行单保存待投递载荷即可。 |
| 补偿与多实例投递 | 后台使用 `FOR UPDATE SKIP LOCKED` 领取到期记录，发放 60 秒租约及唯一令牌。Feign 调用在事务外执行，失败后按指数退避重试，最多等 300 秒。投递进程退出后记录可重新领取，旧令牌无法确认。 |
| 下游已提交但响应丢失 | 轨迹主键复用平台运行 ID。执行服务用 `INSERT ... ON CONFLICT (id) DO NOTHING` 接收重投，首次插入者才写节点快照，两项写入同事务提交。 |
| 最近运行指针 | Lab 在确认投递的事务里推进 `last_run_id`。条件是图版本仍匹配，且这条运行序号大于已记录序号。旧图的审计仍可入库，迟到结果和重置前的结果不会改变当前指针。 |

Lab 在 SSE 开头返回 `run_receipt`，其中有 `runId`、`status`、`graphRevision` 和 `auditDelivered`。`RUNNING` 表示 Lab 已受理且引擎终态待确认。阻塞入口的成功响应也带本次 `runId`。可用 `GET /agent/api/lab/{mode}/runs/{runId}` 查询自己的运行单。已收到终态的同键流式重发会返回原终态事件。浏览器断开时，Lab 请求协作停止并继续观察原上游；引擎链路断开或超时后仍缺少终态才进入 `UNKNOWN`。进程突然退出则由超期扫描标记。这种情况保留原运行单待核对，审计投递重试只写审计。

## 交卷与评测结果通知

Lab 在交卷写入或整卷评测状态变更的同一事务登记 `lab_submission_notice_outbox`。学生收到交卷回执和自动评测结果，评测异常也会通知提交人。普通试跑继续向 Execution 投递运行审计。旧的运行提醒及其已读状态可继续查阅，升级前积压的归档提醒仍按原传输配置投递。

Lab 从运行单确定提交人，写入待发表时固定收件人和事件 ID。发送器每轮最多领取 32 条，发布确认后删除对应记录。发送失败时保留记录，30 秒后可再次领取。User 声明持久化队列 `agent-training.submission-notification.v1`，写入个人收件箱后确认；重复投递保留原已读状态。消费连续失败进入同名 `.dead` 队列。评测用例由 PostgreSQL worker 领取。

已有库先执行 Lab 和 User 各自的 `V20261130_submission_notifications.sql`，并按服务账号清单更新授权；此前的评测、考试和运行收件箱迁移需已应用。Lab 和 User 连接同一 RabbitMQ vhost，使用 `SPRING_RABBITMQ_*` 连接参数。运行审计走 RabbitMQ 时，Lab 和 Execution 同时设置 `WORKFLOW_AUDIT_TRANSPORT=rabbitmq`。

前端按访问令牌读取本人的通知列表、未读数，通过 `POST /api/users/me/notifications/{noticeId}/read` 标记已读。学生可在铃铛里查看原答卷的公开结果及历史公开反馈。上述接口经网关访问时添加 `/agent` 前缀。

## 审计投递与故障验证

Lab 默认使用 Feign。可通过 `WORKFLOW_AUDIT_TRANSPORT=rabbitmq` 启用消息投递。Lab 先提交终态和载荷，再发送版本化的 runId 通知。Execution 落库之后回报 Lab，成功返回后由监听容器确认消费。两种投递方式共用落库幂等和进度指针保护。发布确认、消费重投、迁移、切换和按 runId 重放见[RabbitMQ 审计恢复验收](../verification/2026-11-18-rabbitmq-audit/README.md)。

- `WorkflowRunPostgresTest` 使用独立 PostgreSQL schema，覆盖并发重发、同键参数冲突、图版本推进、确认令牌、失败补偿和标准演练提交。
- `ExecutionTracePostgresTest` 验证节点快照写入失败时回滚轨迹，并在重复投递时读回原轨迹。`LabWorkflowExecutionServiceTest` 验证直调 SSE 的终态入库与断流处理。
- 故障回归应覆盖两种情况。Execution 已提交但响应丢失时，重投不能重复写入快照。旧运行的审计晚到时，不能覆盖新版本的运行指针。

2026-11-11 使用临时 PostgreSQL 15 运行 Lab、执行服务及依赖的 32 项测试，全部通过，其中 7 项使用真实数据库。前端生产构建通过。Dify 终态与断流由测试流模拟，真实工作区的模型和插件运行另按[运行时冒烟步骤](../../../dify-snapshot-runtime/README.md)验证。

升级已有平台库时先执行 [运行单迁移](../../agent-training-service/service-lab/src/main/resources/db/migration/V20261111_add_workflow_run.sql)。执行服务与 Lab 需要配套升级，因为内部审计入口是 `/internal/executions/save-trace`。旧轨迹可以继续查阅，未提交的标准演练要在升级后成功运行一次以绑定图版本。

第二阶段已经完成真实工作区联调：停止意图、终态确认和 186 次容量请求的测试结果见[停止确认与容量基线](workflow-stop-capacity.md)。回执新增 `stopRequested`、`stopCommandAccepted`，具体升级与复现步骤见该文档。
