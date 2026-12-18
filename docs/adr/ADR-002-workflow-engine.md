# ADR-002 工作流引擎选型与局部重执行

工作流采用平台的 Java DAG 引擎。Task 和 Lab 共用同一个编译器，资源服务负责模型和资料。恢复粒度取决于业务上可以复用的证据。

| 场景 | 怎么恢复 | 限制 |
| --- | --- | --- |
| 试跑中断 | 按运行单和节点实例恢复已提交的结果 | 已派发、结果未知的外部请求不自动重发 |
| 评分超时 | 在已冻结的原作答上重新评分 | 只有作答和证据已提交的用例可以补评 |
| 调整检索参数 | 通过 `baseRunId` 查找上一轮中依赖和配置都没变化的产物 | 需要同一用户、入口、任务版本和资源授权 |

## 学生工作流

```mermaid
flowchart LR
    T[任务发布] --> L[实验或标准演练]
    L --> C[编译并校验资源]
    C --> Q[冻结请求并创建运行单]
    Q --> D[调度就绪节点]
    D --> J[记录节点事件和结果]
    J --> S[转发 SSE]
    J --> X[提交终态和审计]
```
### 编译与执行约束

- [编译器](../../agent-training-backend/agent-training-common/src/main/java/com/agent/training/common/workflow/plan/WorkflowCompiler.java) 直接读取 `nodes` 和 `edges`。草稿允许未接完的边，执行前校验首尾、作用域、控制流和变量类型。图格式见 [ADR-003](ADR-003-independent-workflow.md)。
- [变量解析](../../agent-training-backend/agent-training-common/src/main/java/com/agent/training/common/workflow/plan/NodeBindings.java)按拓扑顺序建立每个节点的输出类型表。引用必须指向可达的上游，非相邻引用也会加入直接数据依赖。模板只做一次变量替换。模型的 `{{#context#}}` 引用检索片段，学员输入中的同形字符串不会再次求值。
- Lab 受理时冻结运行图、输入、资源 ID 和修订。资源校验在数据库事务之外，在恢复前复查。模型调用和知识检索通过资源服务的内部契约完成。
- 标准演练和自由实验共用准入。隐藏用例使用独立的领取任务和证据表，不能把教师答案写入学生可见的试跑事件。

### 节点恢复与停止

[协调者](../../agent-training-backend/agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/runtime/student/StudentRunWorker.java)每 250 毫秒检查可领取运行单。排队与直接受理共享同一个执行器，学生互斥和预算见[运行排队](../../agent-training-backend/docs/architecture/workflow-run-queue.md)。

[运行单与事件存储](../../agent-training-backend/agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/runtime/student/StudentRunStore.java)使用数据库时间和 `FOR UPDATE SKIP LOCKED` 领取。租约为 20 秒，每 5 秒续期。最多 4 次领取可进入执行，第 5 次只做收尾。重启不会重置整图执行预算。超过执行预算后另有 60 秒用于终态核对。过期写入即使来自先完成的请求也会被拒绝。

| 中断点 | 再次领取时的处理 |
| --- | --- |
| 尚未记录节点开始 | 继续调度就绪节点 |
| 开始、模板、结束节点只写了开始事件 | 使用冻结输入或上游产物重算，不重复发开始事件 |
| 模型、检索、脚本、HTTP、第三方工具已记录开始，缺少可信结果 | 标记 `UNKNOWN`，不自动重发。即使实际请求还没发出，也按可能已经发出处理 |
| 节点输出已提交，后继还未完成 | 校验节点指纹，恢复输出和令牌统计，只调度未完成部分 |
| 已提交终态，审计尚未送达 | 重试投递同一运行 ID 的审计，模型不会重跑 |
| 收到停止请求 | 排队时直接取消。运行中不再启动新节点，等待已调度节点返回。有未确认的远端调用时保留 `UNKNOWN` |

节点开始和结束事件都受租约、事件数量和字节上限保护。试跑结束后短期事件保留约一小时，正式结果及审计单独持久化。可按实例观察 `lab.dag.recovery`、`lab.dag.nodes.restored`、`lab.dag.lease.lost`、`lab.dag.unknown`。这些计数描述协调者观察到的事件，排查单次故障仍需查询运行单和节点日志。

## 原卷补评

```mermaid
flowchart LR
    R[领取 RUN 执行学生图] --> C{规则检查}
    C -->|已有明确结论| E[写回本例]
    C -->|需要语义评分| P[原作答落库并归还执行位]
    P --> G[新令牌领取 GRADE]
    G -->|有效结论| E
    G -->|模型超时| X[评测异常 保留原作答]
    X -->|教师重评原答案| G
```

[Worker](../../agent-training-backend/agent-training-service/service-lab/src/main/java/com/agent/training/lab/core/evaluation/MeetingNotesEvaluationWorker.java) 使用数据库确定的阶段，前端不能指定跳过学生图或强制补评。载荷、题库策略、发布版本和用例编号由[评分材料存储](../../agent-training-backend/agent-training-service/service-lab/src/main/java/com/agent/training/lab/core/evaluation/GradingCheckpoints.java)核验。展示摘要可能被截断，通用判题按语义规则保存模型实际使用的字段及证据。

[交接事务](../../agent-training-backend/agent-training-service/service-lab/src/main/java/com/agent/training/lab/core/evaluation/MeetingNotesEvaluationStore.java)校验领取令牌和有效期、插入只追加材料、更新用例阶段并释放原位置。交接失败则一起回滚。调用发出后进程中断，无法保证上游没有计费。过期结果不会被采纳，教师重评也不会再次执行学生图。若在原作答提交前中断，尚无材料可供补评。详见[三种重试模式与恢复限制](../../agent-training-backend/docs/architecture/standard-training.md#评分超时后的原卷补评)。

## 一张可复现实验的执行图

```mermaid
flowchart LR
    Q[自填问题与共享资料版本] --> A[全文检索 A]
    Q --> B[向量检索 B]
    A --> C[按文档和片段合并排名 C]
    B --> C
    C --> D[生成试答 D]
```

- [WorkflowDag](../../agent-training-backend/agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/runtime/dag/WorkflowDag.java) 在启动前拒绝缺失引用、重复依赖和环。计划来自服务端代码，不接收客户端上传的任意代码或节点结果。
- [DagRun](../../agent-training-backend/agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/runtime/dag/DagRun.java) 由一个协调线程更新依赖计数。就绪分支并行运行，只读取声明过的输入副本。汇聚节点按声明顺序读取结果，分支返回次序不影响排名。设置召回数为 0 即移除该分支。
- [试验计划](../../agent-training-backend/agent-training-service/service-lab/src/main/java/com/agent/training/lab/core/trial/KnowledgeTrialPlan.java) 借鉴 [RRF](https://www.elastic.co/docs/reference/elasticsearch/rest-apis/reciprocal-rank-fusion) 融合不同尺度的排名。本项目将两路贡献分别乘以权重。向量权重为 `w` 时，得分为 `(100-w)/(60+全文名次) + w/(60+向量名次)`。名次从 1 开始，未命中的一路贡献为 0。同一路重复命中取第一次。相同文档与片段 ID 出现不同正文则停止合并。
- [检索索引](../ops/文件存储与混合检索.md)按授权、知识库和修订隔离。试验计划只接收片段、文档标识与排名，不接收供应商凭据。

### 复用范围

每次主动运行使用新 `requestId`，可附上上一轮的 `baseRunId`。后端只读取本人的已完成记录。教师与学员入口、实验任务及版本、知识库及其修订、问题、试验协议共同限定复用范围。每个节点再校验 ID、算法与参数版本、依赖列表和所有上游是否都被复用。模型和资料在试验开始、推理之前、结果返回前复核。校验之间仍可能发生外部变更，失效时丢弃返回结果，无法撤销已经发出的调用。

| 本轮变化 | 复用 | 新执行 |
| --- | --- | --- |
| 只改提示词 | A、B、C | D |
| 只改向量权重或最终保留数 | A、B | C、D |
| 只改向量召回数 | A | B、C、D |
| A 成功而 B 繁忙 | 上一轮结束并保存后，可手动新建试验复用 A | B 成功后才运行 C、D |
| 上游超时或断连 | 对应节点显示 `UNKNOWN`。已结束试验只复用有明确产物的独立分支 | 不自动补发，重新运行可能再次计费 |
| 资料变更、撤权或任务换版 | 拒绝原记录。换题后页面清空试答 | 核对新资源后全量运行 |

[试验存储](../../agent-training-backend/agent-training-service/service-lab/src/main/java/com/agent/training/lab/core/trial/KnowledgeTrialStore.java) 按用户与请求 ID 去重，每个账号同时至多一个在途试验。相同请求可取回原结果，变更参数复用请求 ID 会被拒绝。单次图预算 80 秒，数据库领取时限 2 分钟。每个 Lab 实例有 4 个试验工作线程和 4 个等待位置，运行端另有共享执行位限制。网关运行请求时限 110 秒，浏览器 120 秒。

**断线时先查询，明确需要恢复时再继续。** [试验节点日志](../../agent-training-backend/agent-training-service/service-lab/src/main/java/com/agent/training/lab/core/trial/TrialNodeJournal.java)在每次节点启动和结果确定时保存进度。只有原请求的租约到期后才允许显式继续，恢复时重新核对资源、问题和参数。已提交的生成结果也可以恢复，纯合并可重算。若某个远端调用已开始却不知结果，则拒绝续跑。新建试验会放弃旧的超期领取，旧请求无法再续跑。完整试验结束后清空过程日志并保存可用分支。超过 30 分钟立即拒绝读取，后台每分钟清除过期产物，再保留约一天请求摘要用于拒绝迟到请求。试验与正式运行单、评测、成绩、通知表隔离。

## 入口与验证

准备过程见[本地运行说明](../ops/本地运行说明.md)。下列开关只控制检索对照试验。

| 入口 | 启用方式 | Lab API，网关前缀为 `/agent` |
| --- | --- | --- |
| 教师端知识库问答判题 → 隐藏用例 → 检索对照试验 | `WORKFLOW_KNOWLEDGE_TRIAL_ENABLED=true` | `POST /api/lab/knowledge-qa/trials` |
| 自由实验 → 知识检索节点 → 资料集 → 检索对照试验 | 在上项基础上设置 `WORKFLOW_KNOWLEDGE_TRIAL_EXPERIMENT_ENABLED=true` | `POST /api/lab/experiment/knowledge-qa/trials/{taskId}/{versionId}` |

查询时在对应运行路径末尾加 `/result`，用 POST 传原始请求，只读取结果。显式续跑使用同一路径加 `/resume`，同样传原请求。两种操作都不会创建新的请求 ID。开关查询路径分别为 `GET /api/lab/knowledge-qa/trials/enabled` 和 `GET /api/lab/experiment/knowledge-qa/trials/enabled`。两类运行都校验资源权限和可用模型。学员只允许在当前已发布版本、本人非考试的自由实验进度中使用已保存的知识检索节点。学员自填问题，教师的预期事实与参考答案不会带入试验请求。

1. 在隔离环境准备有效模型及带已知条款的高质量共享知识库。使用教师账号配置问题，运行试验，核对片段 ID、正文、两路排名与试答。关闭一路检查单路执行。
2. 只修改提示词，预期两路检索与合并均显示「已复用」。只改一路召回数，预期仅未改的一路显示「已复用」。用「全量重跑」对照输入。真实模型的输出允许有采样差异。
3. 学员在非考试自由实验中保存引用该知识库的检索节点。输入自己的问题，确认教师试验记录不可用。撤销权限或发布新版本后，原记录不能继续复用。查询已结束试验不新增调用，试验不修改成绩。
4. 用隔离的模型替身让正式评分首次超时，教师选择「重评原答案」。比对两次裁判输入和学员图调用数。数据库测试必须显式设置 `LAB_RUN_TEST_JDBC_URL` 与 `LAB_RUN_TEST_DB_PASSWORD`，只用可以创建临时 schema 的隔离测试库。

| 可重复检查 | 结果与限制 |
| --- | --- |
| [评分事务测试](../../agent-training-backend/agent-training-service/service-lab/src/test/java/com/agent/training/lab/core/evaluation/GradingCheckpointPostgresTest.java) | PostgreSQL 真实领取和结果汇总，模型及外部服务替身。裁判两次输入相同，学生图只执行一次。另覆盖超长展示截断、历史材料缺失、过期令牌、撤权及同卷中止 |
| [五轮对照](../../agent-training-backend/agent-training-service/service-lab/src/test/java/com/agent/training/lab/core/trial/KnowledgeTrialPlanTest.java) | 固定候选与确定性输入回显。依次初跑、改提示词、改权重、改向量召回数、改全文召回数。全量检索 10 次，复用后 4 次，均生成 5 次，逐轮证据与模型输入相同。不能推断真实延迟、计费或效果 |
| [试验数据库测试](../../agent-training-backend/agent-training-service/service-lab/src/test/java/com/agent/training/lab/core/trial/KnowledgeTrialPostgresTest.java) | 同一请求、跨账号、跨任务范围、材料修订、迟到写入和过期清理。运行端使用替身 |

## 设计参考

| 参考 | 参考的机制 | 本项目的取舍 |
| --- | --- | --- |
| [LangGraph 执行模型](https://docs.langchain.com/oss/python/langgraph/pregel)与[历史分叉](https://docs.langchain.com/oss/python/langgraph/use-time-travel) | 按步同步状态，从检查点建立新历史，后续模型调用可能产生新结果 | 只让汇聚节点等待必需的上游。调试时生成独立运行记录，标明沿用的输出和重新采样的输出 |
| [Spring AI Alibaba Graph](https://www.java2ai.com/docs/frameworks/graph-core/examples/parallel-branch/) | 并行分支使用独立输出键，显式定义汇聚和合并策略 | 用节点 ID 定位整份 JSON 输出，按声明顺序合并。[官方版本矩阵](https://java2ai.com/docs/versions/) 与[本项目 Boot 3.2.0](../../agent-training-backend/pom.xml) 有差距，直接引入前需验证兼容性 |

这一设计借鉴了 2026 年预印本 [REVISE](https://arxiv.org/abs/2609.00643) 的依赖传播与提交前复核，以及 [When Facts Change](https://arxiv.org/abs/2611.19859) 对实际读取记录遗漏备选路径的分析。第一版只从已结束的试验创建分支。切换问题、资料或任务版本后，页面忽略上一次请求的迟到响应。
