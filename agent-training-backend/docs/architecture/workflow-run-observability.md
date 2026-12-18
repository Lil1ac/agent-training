# 工作流可观测性

## 积压快照

Lab 的共享数据库快照返回 `queued`、`claimed`、`running`、`auditPending`、`oldestWaitMs` 和 `oldestAuditMs`。`scope` 为 `shared_database`。最久等待时间从最早的 `QUEUED` 运行受理时间起算，`CLAIMED` 单列为已占执行位，审计积压年龄从最早的待投递运行完成时间起算。队列或审计无积压时，对应年龄为 `null`。快照位于 JSON 的 `data` 字段。 [WorkflowRunMetrics.java](../../agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/runtime/WorkflowRunMetrics.java)

端点用一条 PostgreSQL 查询读取活动运行和待投递审计，两组统计共享一个数据库快照，过滤条件分别对应已有部分索引。该设计复用运行单，不需要新增采样表或给每次运行增加写入。两个 Lab 查的是同一个数据库，汇总时按数据库采一份，避免将两份数据相加。索引能限制扫描范围，扫描开销仍随积压量增加。

管理员通过 `GET /agent/api/lab/admin/runtime-metrics` 读取快照。Lab 的 `/actuator/workflowruns` 端点按环境显式启用，需管理员访问令牌，响应带 `Cache-Control: no-store`。管理端口不对外开放。

## 延迟口径

| 指标 | 数据来源与含义 |
| --- | --- |
| 平台回执 | 客户端发起请求到收到 `run_receipt`，包括请求传输和 Lab 受理 |
| 排队时间 | PostgreSQL 的 `dispatched_at - created_at`，包括首次调度等待 |
| 引擎启动事件到达客户端 | 客户端发起请求到看到 `workflow_started`，包括受理、排队、引擎启动与 SSE 中继 |
| 派发到启动事件落库 | `workflow_started` 的中继写入时间减 `dispatched_at`，包含工作线程领取、资源校验和事件存储 |
| 执行时间与节点时间 | `workflow_finished`、`node_finished` 中的 `elapsed_time`，以秒为单位。模型节点包含供应商调用和本地处理 |
| 审计确认延迟 | `audit_delivered_at - finished_at`，包括后台调度、投递和确认 |
| 客户端完成时间 | 客户端发起请求到收到 `workflow_finished` |

并行节点的执行时间可以重叠，不能将节点耗时相加作为工作流总时长。`workflow_started` 表示工作线程已开始执行。模型首个 Token 的等待时间需要在模型客户端单独记录。

## 恢复与复用

`lab.dag.nodes.restored` 记录原运行单恢复的节点实例数。`lab.dag.nodes.reused` 记录从其他运行单沿用的节点实例数。若增量试跑自身发生崩溃恢复，两个计数可能重叠，不能相加推算节省了多少次推理。单次运行以 `workflow_finished` 和执行审计的 `restored_nodes`、`reused_nodes`、`base_run_id` 为准，命中的节点携带 `execution_metadata.reused_from_run_id`。实际模型调用及费用另查资源服务账本，见[用量规则](../../../docs/adr/ADR-007-agent-evaluation-and-replay.md#共享额度)。

## 隔离验证

执行 `python scripts/runtime/local_environment.py metrics`。脚本使用延迟调用和本地模型桩检查事件时序，制造审计未确认的情况，核对积压形成和恢复。隔离实验只说明该次配置和负载下的结果，线上容量还需结合实际请求到达率、占位时长及启动延迟。
