# PostgreSQL 有界运行排队：设计、实测与面试材料

2026-11-12，第 3 项改造。承接[运行单与审计补偿](workflow-run-reliability.md)、[停止确认与容量基线](workflow-stop-capacity.md)。源码仍是 Lab 直调 Dify Engine，没有应用池或执行前同步。

第 3 项初轮实现队列、跨 Lab 调度和事件观察，在独立 PostgreSQL 15、两个 Lab JVM、真实本地 Dify 工作区验证。代码的开关默认关闭。**2026-11-12 后续已接入日常本地环境：保留原数据完成增量迁移，更新 Lab 与前端并启用排队，Playwright 页面验收通过。** 部署、页面实测与修复见本地验收记录《本地队列接入验收》。下文容量对照仍指初轮隔离环境，不与后续页面样本混算。

## 要解决的具体问题

原先 16 名学生同时运行，4 个引擎执行槽位满后，其余请求立即返回 `runtime_busy`。学生反复点击会把等待变成持续重试。现在请求先获得持久化运行单，在有界队列中等待，空出槽位后自动运行；页面显示“排队中”，允许取消。

选 PostgreSQL 是因为运行单、图版本与审计意图已经保存在同一数据库，可以把“保存图、幂等复查、容量准入、冻结输入”放在一个事务中。当前课堂规模不需要为排队再引入消息代理。代价是数据库轮询和事件中继写入，实测成本见后文。

## 状态、边界与数据库约束

```mermaid
stateDiagram-v2
    [*] --> QUEUED: 等待执行位并冻结请求
    [*] --> CLAIMED: 受理并预留执行位
    QUEUED --> CLAIMED: 按顺序占用执行位
    CLAIMED --> CLAIMED: 领取或接手过期租约
    CLAIMED --> RUNNING: 领取令牌通过写前校验
    CLAIMED --> QUEUED: 模型窗口额度不足或 Redis 暂不可用，释放执行位
    QUEUED --> STOPPED: 取消等待
    CLAIMED --> STOPPED: 发起前取消
    QUEUED --> FAILED: 等待超时
    CLAIMED --> FAILED: 等待超时
    RUNNING --> QUEUED: 引擎明确未启动且容量拒绝
    RUNNING --> SUCCEEDED: 确认成功终态
    RUNNING --> FAILED: 确认失败终态
    RUNNING --> STOPPED: 确认停止终态
    RUNNING --> UNKNOWN: 终态丢失或进程失联
```

| 约束 | 实现与含义 |
| --- | --- |
| 等待有界 | 普通等待位默认 32。配额延期允许已受理的运行让出执行位，瞬时等待数可超过普通等待位。等待、占位、执行总数始终受 `maxWaiting + maxActive` 限制，满额后新请求返回 `run_queue_full`。 |
| 执行有界 | `CLAIMED + RUNNING <= maxActive`，默认 4。所有 Lab 在同一预算行下核算容量。取得执行位后进入 `CLAIMED`，发起引擎调用前用领取令牌转换为 `RUNNING`。 |
| 学生公平性 | 一个学生最多一个等待或执行中的请求。不同 requestId 不能抢占多个等待位置；相同 requestId 先走原有幂等返回。 |
| 等待有限 | 默认从入队开始最多 60 秒，不因重排重新计时；超时 `FAILED/run_queue_timeout`。后台扫描会引入调度误差，不承诺精确到毫秒。 |
| 领取可恢复 | 占位后可以由任一 Lab 领取。默认 5 秒领取租约，到期可以用新令牌接手同一个执行位，发起前验证令牌和等待截止时间。 |
| 请求不漂移 | 原生调用参数、输入、图和 `graph_revision` 同事务冻结；后台不重新读取可变草稿。旧图运行完成后仍受最近运行指针的版本检查。 |

受理和新增占位在 PostgreSQL 预算行锁下核算容量。新请求优先把空闲执行位分给已在等待和已达到可派发时间的记录，然后给当前请求占位或入队。派发器优先领取已有执行位的 `CLAIMED` 单，读取预算配置并只锁待领取的运行单行，在短事务内写入令牌和租约。领取不到已占位单时才尝试获取预算锁并提升 `QUEUED` 单。预算行正在被锁定时，派发器结束本轮轮询，下轮优先再查已占位单。提交后通过写前校验，再调用 Dify。

2026-11-15 的 50 人实测使用旧口径。采样捕捉到 30 条 `QUEUED`、2 条 `CLAIMED` 和 0 条 `RUNNING`。旧受理路径按前两项之和判满，此时仍有 6 个执行位可分配。新口径把等待和执行位分别核算。监控的排队人数对应 `QUEUED`，进入 `RUNNING` 后计入运行人数。上线时共享同一队列的 Lab 实例须使用同一计数口径。 [课堂实测](../verification/2026-11-15-classroom-50/README.md)

隔离 PostgreSQL 受理回归在暂停派发时提交 50 条。旧逻辑只受理 32 条，新逻辑受理 40 条，其中 8 条占位、32 条等待。启动领取后，最早到达的 8 条先进入运行。 本地文件 `2026-11-15-queue-admission-slots.json`

按 `run_sequence` 优先领取，实际派发顺序也受行锁和容量退避影响。[PostgreSQL 15 SELECT 文档](https://www.postgresql.org/docs/15/sql-select.html)明确把 `SKIP LOCKED` 定位为适合多个消费者访问队列表的机制，不适合一般的一致性查询。容量核算仍通过预算行串行执行，派发器用 `SKIP LOCKED` 跳过被锁的运行单或延后本轮新增占位。

## 重试、停止与故障恢复

启用共享模型配额后，能确认只调用一次目标模型的图在派发前预约，额度不足时释放执行位，保留原运行单和截止时间。所有图在 Dify 发出受管模型调用时逐次核验同一份 Redis 预算。首次调用可核销当前窗口内的预约，分支、循环和重试按实际执行次数计数。图已启动时在调用处等待，继续占用原执行位；此前完成的节点只执行一次。见[逐调用配额设计与验收](../verification/2026-11-18-model-call-quota/README.md)及[派发预约首轮验收](../verification/2026-11-18-model-quota/README.md)。

只有在尚未观察到 `workflow_started`，且引擎明确返回 `runtime_busy` 时，运行才会退回队列，退避 500 毫秒。重新入队仍检查容量和原始截止时间；等待位置已被其他请求占满时明确失败，不突破上限。网络断开、超时或未知异常没有“未执行”的证据，进入 `UNKNOWN`，不自动重跑带外部副作用的图。

| 故障窗口 | 处理方式 |
| --- | --- |
| 受理前事务失败 | 整体回滚；使用原 requestId 重试，避免半保存的图或孤立运行单。 |
| 已领取，尚未写 `RUNNING` 时进程退出 | 租约到期重新领取；旧 token 的条件更新失败。真实 PostgreSQL 测试验证该时间窗口与旧领取者被隔离。 |
| 写入 `RUNNING` 后、网络发起前进程退出 | 无法原子提交 PostgreSQL 与远程调用；保守进入 `UNKNOWN`，可能牺牲一次未真正发起的运行，也不盲目重执行。 |
| 已发起但丢失终态 | 沿用停止意图与超期核对；没有自动恢复执行的承诺。 |
| 等待中取消 | 原子更新为 `STOPPED/queue_cancelled`，不会调用 Dify，不伪造教学执行轨迹；运行单本身保留。 |
| 正在执行时取消 | 保存停止意图；接口成功只是命令受理，最终状态由引擎事件确认。 |
| 审计服务暂时失败 | 沿用运行单中的审计载荷重投、唯一轨迹和最近指针保护，不把队列状态当成审计投递确认。 |

这不是端到端 exactly-once。可证明的是请求受理去重、领取令牌隔离和审计幂等；外部副作用仍受网络不确定性影响。

## 跨实例 SSE 与资源控制

请求可能连到 Lab A，任务却被 Lab B 领取。不能仅靠 A 内存中的订阅关系转发：B 将中间事件写入 `lab_run_queue_event`，A 按递增 ID 轮询。数据库提交完成后事件才可见，客户端不需要固定路由到领取实例。

- 每 250 毫秒读取最多 128 条事件；状态变化发送 `run_receipt`，空闲发送 SSE 注释心跳。
- 终态从运行单读取，中继只保存中间事件，避免末帧在两个来源重复出现。
- 单次运行最多 10,000 条、16 MiB 事件正文。超限或中继写失败时尝试标记 `UNKNOWN` 并协作停止；原上游观察器仍可收到真实终态并补齐审计。客户端应根据原运行单查询最终结果。
- 结束或 `UNKNOWN` 超过 1 小时的中继，每分钟最多删除 5,000 条。运行单、请求快照、终态及教学审计不随中继删除。该保留期不意味着提供无限历史流回放。
- 浏览器离开仍沿用主动停止语义：排队时取消等待，执行时协作停止。同一个运行的任一观察连接取消，都可能发起停止；尚未引入“所有观察者离线才停止”的引用计数策略。

因此单次事件流有上限，但未对整个数据库的长期运行单和审计体积设置配额。持续写入大于清理速率时仍需监控中继积压；不能把单运行 16 MiB 上限说成全库硬上限。

## 实测条件与结果

原始数据：本地文件 `2026-11-12-run-queue.json`。脚本：[verify_run_queue.py](../../../scripts/runtime/verify_run_queue.py)。

- 两个 Lab JVM、同一个独立 PostgreSQL 15；Task 与 Execution 也使用该测试库。
- 一个真实 Dify gevent worker，4 个执行槽、64 个 HTTP 连接；镜像 ID 随 JSON 保存。执行峰值 4，测量后活动数 0。
- 负载是 `start → code(sleep 1.5s，回显独立输入) → end`，不同学生并发；请求均携带真实签名的隔离 JWT。
- 关闭队列、启用队列各进行 8 人和 16 人突发，各 3 轮，共 **144 次容量对照请求**。预建学生进度；成功输出逐条核对，成功运行各有一条审计。
- 路径直接访问两个 Lab，未测 Gateway、浏览器、LLM 或知识库吞吐。复用真实 Dify 工作区及沙箱，其他本地服务仍在运行。

| 突发人数 | 关闭队列：成功 / 拒绝 | 启用队列：成功 / 拒绝 | 启用队列：等待 P95 | 启用队列：各轮完成 P95 范围 |
| --- | --- | --- | --- | --- |
| 8 人 × 3 轮 | 12 / 12（拒绝 50%） | 24 / 0 | 2,003.52 ms | 3,830.01–3,848.51 ms |
| 16 人 × 3 轮 | 12 / 36（拒绝 75%） | 48 / 0 | 5,610.07 ms | 7,414.15–7,702.65 ms |

等待 P95 合并该人数下所有运行的 `dispatched_at - created_at`，采用 nearest-rank；包括首次调度等待，非仅统计等待时间大于零的请求。完成 P95 是每轮 HTTP 发起到终态的指标，表中展示三轮范围，不将几个 P95 再平均成总体 P95。

队列将突发拒绝转换为可见、可取消的等待，**没有增加 Dify 的同时执行能力**。8 人组成功吞吐约 2.092 → 2.082 次/秒，16 人组约 1.902 → 2.104 次/秒。吞吐用成功总数除以各批墙钟时间之和，不含批次间对账；该小样本不能证明稳定吞吐改善，也不能转述为“性能提升 4 倍”。

数据库开销也真实增加：

| 突发人数（3 轮合计） | 提交事务数：关闭 → 启用 | 每个提交请求的事务数：关闭 → 启用 | 缓存块命中次数：关闭 → 启用 |
| --- | --- | --- | --- |
| 8 | 436 → 1,517 | 18.17 → 63.21 | 14,573 → 33,818 |
| 16 | 484 → 3,653 | 10.08 → 76.10 | 11,708 → 75,503 |

以上是每批前后 `pg_stat_database` 差值，含后台调度、事件轮询、审计及验证查询；启用队列组运行时间更长且实际成功更多。统计异步刷新，**不能当作每次请求精确 SQL 数、CPU、WAL 或 I/O 成本**。未观测到事务回滚、死锁、临时文件溢出。第一轮探索与 JUnit 同时访问测试库，已弃用，保留结果来自 Java 测试结束后的独立重测。

## 功能验证与回归

真实双 Lab / Dify API 验证：

1. 同一 requestId 从两个 Lab 同时提交，两条连接均读到结果，`dispatch_attempts=1`、审计行数 1。
2. 四个槽位被占用时从另一实例取消等待，`STOPPED`、发起次数 0、审计行数 0。
3. 浏览器在排队回执后断开，运行取消，发起次数 0。
4. 排队期间把草稿从版本 1 改到版本 2，实际执行仍使用版本 1；旧结果未推进新图的 `last_run_id`。
5. 执行中停止：停止受理约 32.21 ms，真实终态约 3,979.83 ms；证明长同步节点不会瞬间退出。
6. 标准演练仍只接受与当前图版本和成功结果匹配的提交，保存正确 `submitted_run_id`。

初轮 Java 回归 **36 项通过、0 失败、0 跳过**，包含 18 项真实 PostgreSQL 用例，涵盖并发满队列、并发领取上限、领取过期与 token 隔离、等待超时、取消竞态、快照冻结、明确容量拒绝重排、中继限额和清理、重复迁移保留历史结果，以及原有运行单、审计、控制器和标准提交行为。前端 Vite 构建及 3 项现有运行/SSE 测试通过。初轮未做浏览器验收；后续本地部署通过真实页面验证了排队提示、取消、自动运行、执行中停止与审计详情，证据见本地文件 `2026-11-12-local-queue-acceptance.json`。后续部署没有重复运行这 36 项 Java 测试。

初轮构建记录：`package` 曾因日常进程占用 Task JAR，导致 Spring Boot repackage 改名失败；改用 `test-compile` 和当前 classes 启动隔离服务，未为此重启日常服务。初轮未产出新部署包。pnpm 的自动依赖检查曾失败，前端通过现有 `node_modules` 中的 Vite/Node 直接构建与测试，保留已有大体积 chunk 提示；日志位于 `.cache/queue-verification/`。后续本地接入使用独立源码快照，完整 Maven package 成功并部署新 Lab JAR；前端修复 CodeMirror 重复核心依赖后构建、页面复验通过，详情见本地验收文档。

## 启用、变更容量与回退

增量脚本：[V20261114_add_run_queue.sql](../../agent-training-service/service-lab/src/main/resources/db/migration/V20261114_add_run_queue.sql)。新建库的 `schema.sql` 已包含相同定义。已有库只执行增量脚本，不重跑整套初始化 SQL。

1. 在目标库备份后，先确认运行单和停止迁移已经存在。用单个事务执行队列增量迁移（例如 `psql -1 -v ON_ERROR_STOP=1 -f ...`）；保留现有运行、图和审计。
2. 协调所有 Lab 在无旧版请求流入时统一升级。配置 `WORKFLOW_RUN_QUEUE_ENABLED=true`、`WORKFLOW_RUN_QUEUE_MAX_WAITING=32`、`WORKFLOW_RUN_QUEUE_MAX_ACTIVE=4`、`WORKFLOW_RUN_QUEUE_MAX_WAIT_SECONDS=60`。代码不会自动从根 `.env` 导入变量，须经实际启动方式注入。
3. `lab_run_queue_control` 首次初始化预算。所有实例的等待/活动上限必须相同；不一致会拒绝调度，避免静默超卖。调整上限前先停止新请求、排空运行，再在事务中更新该行，并一致更新实例配置。
4. Dify 的实际引擎容量至少应支持该活动预算；若工作区还有其他入口占用引擎，明确容量拒绝会退避重排。不要认为数据库预算能限制绕过 Lab 的外部入口。
5. 回退前先停止新请求、取消或排空 `QUEUED/CLAIMED/RUNNING`。关闭开关后保留新增列和表；不要删历史数据，也不要让启用与禁用队列的 Lab 混合处理新请求。

初轮仅迁移独立验证库；后续日常库已执行同一增量迁移，并通过启动参数注入 `32 / 4 / 60 秒` 的队列预算。迁移前后的原有 1,312 条业务记录内容一致，备份与页面验收结果记录在本地验收记录《本地队列接入验收》。

初轮隔离环境清理前检查：等待/领取/执行中的运行数 0，待投递审计数 0。专用 Lab、Task、Execution、Dify API 和一次性 PostgreSQL 已清理；测试 JSON 与日志保留。当时没有清空共享 Redis、删除 Dify 工作区或修改日常数据库数据。后续本地部署的 Lab、前端和新增验收数据继续保留，不属于该清理范围。

## 源码阅读入口

| 设计点 | 源码 |
| --- | --- |
| 入场事务与冻结快照 | [WorkflowRunAdmissionService](../../agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/runtime/WorkflowRunAdmissionService.java) |
| 预算、领取、退避和事件持久化 | [WorkflowRunQueueStore](../../agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/runtime/WorkflowRunQueueStore.java) |
| 提交事务后的异步调度 | [WorkflowRunQueueDispatcher](../../agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/runtime/WorkflowRunQueueDispatcher.java) |
| 跨实例观察与断流 | [WorkflowRunQueueStream](../../agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/runtime/WorkflowRunQueueStream.java) |
| 执行前屏障、停止和审计 | [WorkflowRunStore](../../agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/runtime/WorkflowRunStore.java)、[LabWorkflowExecutionService](../../agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/console/LabWorkflowExecutionService.java) |
| 真实数据库竞争与故障窗口 | [WorkflowRunQueuePostgresTest](../../agent-training-service/service-lab/src/test/java/com/agent/training/lab/common/runtime/WorkflowRunQueuePostgresTest.java) |

## 面试表达与可用简历描述

> 为 Dify 直调实训平台实现 PostgreSQL 有界运行队列，使用短事务领取、租约令牌和冻结图快照实现多 Lab 调度，支持排队取消、等待超时及跨实例 SSE。以双 Lab、4 个引擎执行槽进行 144 次本地突发对照，16 人组拒绝率由 75% 降至 0，排队 P95 约 5.61 秒，同时量化数据库轮询成本。

可以围绕这些问题展开，而非仅列技术名词：

- **为什么幂等键还不够？** 幂等键解决重复受理；领取 token 解决旧工作线程回归；审计唯一键解决重复投递。三个阶段、三个约束。
- **为什么用租约还不能随便重试 RUNNING？** 租约只证明工作线程失联，不证明外部图没有执行；网络与数据库无法同事务提交，必须承认 UNKNOWN。
- **为什么不直接给每台 Lab 一个信号量？** 多 JVM 的本地信号量会把总并发放大；共享控制行才是统一预算，Dify 的容量拒绝提供最后一道边界。
- **SKIP LOCKED 保证什么，不保证什么？** 跳过被锁任务以便其他消费者推进；不保证严格 FIFO，也不消除本方案共享预算行的串行部分。
- **为什么不能仅把任务放进线程池？** JVM 退出会丢内存任务，重试也没有稳定身份、图版本或查询依据；持久化运行单承担这些语义。
- **等待中的图被编辑怎么办？** 执行冻结版本，审计仍绑定原版本，最近结果指针不能覆盖新草稿。
- **怎样证明改造有收益？** 同引擎容量对照拒绝率与等待分位数，同时展示吞吐几乎不变、事务数增加。是否需要批量事件写入、通知唤醒或独立消息系统，应由更大规模测量决定。

下一步若继续增加规模，先测真实模型、插件和数据库瓶颈，再考虑批量事件提交、唤醒机制、分资源配额与管理员队列观测。现阶段没有实现优先级队列、集群自动扩容或生产 SLA，不应写进已完成能力。
