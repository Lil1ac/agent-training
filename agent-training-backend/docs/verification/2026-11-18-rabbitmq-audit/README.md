# 第二期 · RabbitMQ 审计补偿与故障恢复

13 次真实 Lab 阻塞运行，经 Dify 原生单 LLM 节点访问隔离 HTTP 模拟模型，最终落库 13 条轨迹、39 个节点快照。每条运行都核对平台 runId、Dify 运行数和节点索引，轨迹缺失 0、重复 0，审计恢复引起的额外模型调用为 0。Lab 和 Execution 使用独立数据库。RabbitMQ 使用单节点 quorum 队列；本次覆盖客户端及 Broker 进程故障，集群多数派丢失、生产模型配额及生产容量不在本轮样本内。逐运行结果与构建指纹（`audit-result.json`）

| 隔离场景 | 观测结果 |
| --- | --- |
| 正常投递 1 条 | Broker 确认后，Execution 写入 1 条轨迹、3 个节点快照，Lab 收到回执后清除载荷。 |
| 写库后终止消费者 1 条 | 回执代理在写库后拦住请求，实际向 Execution 进程发送 SIGKILL。恢复后收到同一 runId 的第二次投递，日志从 `redelivered=false` 变为 `true`。前后都是 1 条轨迹、3 个快照、1 次 Dify 运行。 |
| 暂停 Execution，连续运行 6 条 | 6 份审计全部获 Broker 确认且仍在 Lab 保留载荷。启动 Execution 到 Lab 全部确认用时 **9.109 秒**，含 JVM 启动和轮询观测延迟。6 条送达、6 条落库，缺失 0、重复 0。 |
| 读取载荷失败 1 条 | 消费端用尽 3 次处理机会，消息进入死信队列。修复依赖后管理员按 runId 重放，同一份载荷成功落库。 |
| 不可路由 1 条 | 隔离队列移除后，mandatory 退回，运行单保持成功、未标记已发送、载荷仍可读。队列重建后补投并落库。 |
| Broker 停机 1 条 | 用户阻塞请求仍拿到运行结果；数据库保留待投递载荷。Broker 恢复后补投，得到落库回执。 |
| 发布确认超时 1 条 | 通过 Broker 内存告警阻塞发布，Lab 确认等待超时，仍保留载荷。解除告警后原消息到达并完成落库。业务回执可以先于 Lab 成功记录发布确认。 |
| 切换在途消息 1 条 | 暂停消费者后产生已发布未落库单，切换 Feign，按 runId 重放补齐轨迹。再启用 RabbitMQ 消费遗留通知，仍为 1 条轨迹、3 个快照。 |

表内计数按独立 runId。JSON 的 `sends` 是当前重放批次的 Lab 领取次数，包含发送失败。消费者崩溃后的 Broker 重投不会增加这个计数。确认超时意味着发送结果待核对，因此不能用尝试次数推算网络上恰好发了多少份消息。

## 同一条运行的页面与数据库证据

`6a340289-8003-4027-a83d-4f2276571c23` 的阻塞响应返回本次 runId 和 `auditDelivered=false`。学生完成交卷。回执被拦住时，Execution 已有轨迹，Lab 仍保留载荷；教师打开“节点轨迹”看到同步提示。消费者恢复并补齐回执后，同一页点击“重新加载”可以查看三个节点。Chrome 验收使用本次 Vite 构建和同一份交卷两次真实详情接口响应；外围名册与任务列表由页面夹具提供。同步中截图（`teacher-pending.png`） · 落库后截图（`teacher-ready.png`）

## 部署与切换

1. 先在 Lab 数据库执行[增量迁移](../../../agent-training-service/service-lab/src/main/resources/db/migration/V20261124_run_audit_published.sql)，旧单继续沿用原投递时间。Lab 原子保存运行终态及审计载荷，PostgreSQL 短事务按令牌领取，网络发送不持有行锁。
2. 两服务默认 `WORKFLOW_AUDIT_TRANSPORT=feign`。启用 RabbitMQ 时两服务设置相同的 `SPRING_RABBITMQ_HOST`、`SPRING_RABBITMQ_PORT`、`SPRING_RABBITMQ_USERNAME`、`SPRING_RABBITMQ_PASSWORD` 和 vhost（`SPRING_RABBITMQ_VIRTUAL_HOST`）。配置 `WORKFLOW_AUDIT_TRANSPORT=rabbitmq`，先启动 Execution 声明主队列和死信队列，再切换 Lab。按部署需求以 `WORKFLOW_AUDIT_RABBIT_HEALTH_ENABLED=true` 启用 Actuator 的 Broker 健康检查。
3. Lab 向默认交换机的 `agent-training.run-audit.v1` 路由持久化 JSON，只发送 `version`、`runId`。保留 correlated confirms、publisher returns、mandatory 三项配置。等待确认上限 3 秒。失败指数退避，当前批次 8 次后暂停自动发送，记录和载荷仍保留。Broker 确认且未退回才记录 `audit_published_at`。消息确认与正交的消费确认语义见 [RabbitMQ 官方说明](https://www.rabbitmq.com/docs/confirms) 和 [Spring AMQP 发布退回说明](https://docs.spring.io/spring-amqp/reference/amqp/template.html)。
4. Execution 使用服务令牌从 `GET /internal/run-audits/{id}` 取载荷。在既有事务内按 runId 插入轨迹，首次插入者写节点快照。同一身份的重复记录复用已落库结果。事务返回后才请求 `POST /internal/run-audits/{id}/persisted`。该回执与更新学生进度指针在 Lab 的同一事务里提交，图版本和运行序号共同防止旧回执回退当前指针。监听方法正常返回后 Spring 才 ACK。监听器每次投递最多尝试 3 次，间隔 0.5、1 秒，反复崩溃还受 quorum 队列的投递限制。消费失败归入 `agent-training.run-audit.v1.dead`。
5. 切换前核对下表各状态与 Broker 的 ready、unacknowledged 和 dead-letter 数量。若可以排空，等已发送未落库数归零再切。需带积压切换时，保留这些 runId，在目标链路稳定后逐个重放。管理员使用 `POST /agent/api/lab/admin/run-audits/{runId}/replay`，返回 true 表示已安排。活跃发送租约和已落库的运行返回 false。重放从 Lab 的原载荷重新安排；死信原件保留供核对。切回 Rabbit 时继续消费原队列的遗留通知。

| 运行单审计状态 | 判断条件 |
| --- | --- |
| 已落库 | `audit_delivered_at IS NOT NULL`，优先判断 |
| 已发送，待回执 | 有载荷、`audit_published_at IS NOT NULL` |
| 待发送或正在发送 | 有载荷、尚无发布确认、`audit_next_at IS NOT NULL` |
| 发送次数耗尽，待人工重放 | 有载荷、无发布确认、`audit_next_at IS NULL` |

## 复跑

仓库根目录运行以下命令，需要可用的 Docker、项目 Dify 引擎镜像和 rabbitmq:4.1-management 镜像。隔离脚本启动独立的 Lab、Dify 和 Execution 服务，首条运行验证正常投递，随后依次执行宕机重投、批量积压和其他故障。模拟模型逐次记录收到的 HTTP 请求，用于核对审计恢复期间的模型调用次数。

```powershell
docker build -t agent-training/dify-snapshot-api:1.11.2 ./dify-snapshot-runtime
mvn -f agent-training-backend/pom.xml -pl agent-training-service/service-lab,agent-training-service/service-execution -am package
$env:PYTHONUTF8='1'
python scripts/runtime/run_audit/verify_audit.py
```

脚本打印本次输出目录，保存逐条结果、两份教师详情和隔离服务日志，结束时删除本次专用容器及卷。复查页面需要已构建的前端、Chrome 及 Node 可解析的 Playwright。将最后一个参数替换为脚本打印的目录。

```powershell
pnpm --dir agent-training-web build
node scripts/runtime/run_audit/verify_page.cjs .cache/<本轮目录名>
```

最终真实 PostgreSQL/Redis 回归中 Lab 110 项、Execution 11 项全通过。common 通过 13 项，另 2 项需要专用五服务账号隔离库而跳过。此前一轮验收到死信重放后，测试命令使用了 quorum 队列不支持的条件删除参数；脚本已改为先检查本轮队列无消息且无消费者，再删除空队列，随后完整复跑通过。

## 故障恢复结论

将运行审计接入 RabbitMQ，Lab 随运行终态保存待投递载荷，Execution 按 runId 在同一事务写入轨迹和节点快照，提交后回传落库结果。隔离测试中，消费者写库后宕机，重投后仍只有 1 条轨迹、3 个快照，工作流只执行 1 次。
