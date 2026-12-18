# 标准演练

标准演练在工作流编辑和执行之上增加步骤协议。教师在 `task_repository.standard_step_protocol` 配置步骤。Lab 在 `student_workflow` 保存该学生、该任务的 `standard` 进度，包括 `graph_data`、`current_step_index`、`completed_steps`、`protocol_version` 和 `last_run_id`。自由实验使用同表的 `experiment` 进度。

## 步骤协议

`StandardStepProtocolDTO` 描述每步的操作策略和校验器。`StandardStepValidatorEngine` 支持 `NODE_EXISTS`、`EDGE_EXISTS`、`FIELD_EQUALS`。下面的示例要求图中存在指定 ID 的开始节点。

```json
{
  "mode": "STANDARD",
  "version": "v1",
  "steps": [
    {
      "stepId": "ADD_START",
      "index": 0,
      "title": "添加开始节点",
      "policy": {
        "targetNodeId": "start-1",
        "allowEditNodeIds": ["start-1"],
        "editableFields": { "start-1": ["data.variables"] }
      },
      "validators": [
        { "type": "NODE_EXISTS", "nodeId": "start-1", "nodeType": "start" }
      ]
    }
  ]
}
```

## 教师预览

进度图从模板副本开始。每一步先加入节点，再按参考图的 `port` 连接出口，最后按 `FIELD_EQUALS.fieldPath` 展示已配置的字段。多个出口通向同一节点时，步骤要用 `sourceHandle` 选中具体出口。未指定字段路径或找不到对应连线时，预览会提示检查。

例如，会议纪要第 4 步只填 `data.variables`，第 5 步才填 `data.template`。切回第 4 步时，可以看到变量映射，模板内容仍为空。步骤预览不修改模板和参考答案。

## 接口与流程

对外路径前缀为 `/agent/api/lab/standard`。网关转发到 `LabController` 的 `/api/lab/standard`。

| 方法及路径 | 输入和用途 |
| --- | --- |
| `GET /view` | `userId`、`taskId`，读取任务、步骤协议和进度 |
| `GET /workflow` | `userId`、`taskId`，获取或创建进度 |
| `POST /workflow` | `userId`、`taskId`、`graphData`，保存图 |
| `POST /step/validate` | `StepActionRequest`，校验当前步骤，可提交最新图 |
| `POST /step/complete` | `StepActionRequest`，校验后推进当前步骤 |
| `GET /run/preflight` | 使用网关注入的学生身份，查看是否正在运行 |
| `POST /execute/stream` | `LabRunRequest`，执行工作流并消费 SSE |
| `POST /execute/chat/stream` | `LabRunRequest`，执行聊天工作流，续写须提交会话和父消息 ID |
| `POST /execute` | `LabRunRequest`，阻塞执行并返回进度 |
| `POST /run/upload-file` | multipart 字段 `file`、`taskId`，返回文件 ID |
| `POST /runs/{runId}/stop` | 持久化当前学生的停止意图，返回运行单；终态另由 SSE 或查询确认 |
| `GET /runs/{runId}` | 查询当前学生的运行单状态、图版本和审计投递状态 |
| `POST /submit` | 查询参数 `taskId`，请求体可带当前图，学生身份来自网关 |
| `POST /reset` | 查询参数 `userId`、`taskId`，重置演练状态 |

前端先载入视图，按步骤编辑、校验和推进。步骤完成后可预检并运行。Lab 在受理时再次校验步骤并保存本次图版本。提交时检查当前图版本的最近运行是否成功，将 `submitted_run_id` 与已提交状态一同保存。学生端会带当前画布，未保存或未运行的修改也会被识别。

## 教师查看交卷

提交事务同时将 `submitted_run_id` 写入 `lab_workflow_submission`。学生试跑会产生新运行单，重置会清除当前进度中的交卷指针。教师的交卷入口由独立的交卷记录提供，学生再次正式交卷后更新为该模式的最新交卷。

| 教师接口 | 用途 |
| --- | --- |
| `GET /agent/api/lab/submissions` | 可按 `taskId`、`userId` 筛选，每位学生在每个任务、每种模式下返回最近一次交卷 |
| `GET /agent/api/lab/submissions/{submittedRunId}` | 按已交卷的运行 ID 读取其只读画布、输入输出和节点轨迹 |

Lab 从指定运行单读取图快照，执行数据取自同一运行单的待投递审计或 Execution 已保存的同 ID 轨迹。详情支持读取以前已登记的交卷 ID。既有数据库执行[交卷迁移](../../agent-training-service/service-lab/src/main/resources/db/migration/V20261118_preserve_workflow_submissions.sql)，可补登记仍能与成功运行单匹配的交卷指针。启用服务账号隔离的环境在迁移后还需按[数据库账号隔离说明](../../../scripts/database/README.md)更新权限。

## Agent 过程判题

通用判题的每个隐藏用例可以为顶层 Agent 配置一条 `TRAJECTORY` 规则。`expected.agentId` 定位节点，`paths` 提供 1 至 6 条允许路径，每步包含工具名称和参数，可附加标量引用字段 `cite`。第三方工具需要用例内模拟响应。教师在参考图试判，学生交卷后按发布快照检查。没有匹配规则的外部工具不执行。

过程规则与结果规则均通过后，才把需要语义评审的材料交给评分阶段。补评沿用当时的过程结论和作答，即便学生模型或工具已不可用，也不重新执行学生节点。通用语义判断按项目核对服务端生成的证据编号，未核实的结论交由教师复核。详见[规则约束](../../../docs/adr/ADR-007-agent-evaluation-and-replay.md#评分规则与证据)与[教师练习](../../../docs/verification/agent-runtime/README.md)。

## 隐藏用例的集群槽位

Lab 在交卷事务中登记一份评测任务。所有 Lab 实例共用 PostgreSQL 中的评测并发上限，试跑单独控制并发。通用评测和知识问答按冻结的发布版本展开独立用例。一个评测位一次执行一个用例的一个阶段。执行学生图与语义评分分别领取，交接后释放原评测位。只有一份就绪答卷时可同时领取其中多例。多份答卷就绪时，当前占用评测位最少的答卷优先，同占用时选择等待调度最久的答卷。后来提交的答卷可在下一次分配时获得机会，已开始的用例继续执行。

用例结果按答卷和原始用例编号保存。即使后面的用例先完成，最终仍按教师配置顺序汇总。会议纪要遇到评测异常会提前结束，保持逐例执行。教师发起的单例重判只替换选中的用例。各实例默认每 200 毫秒尝试补位，每轮最多领取 16 次，可通过 `workflow.meeting-notes-evaluation.poll-ms` 调节间隔。

新环境使用 Lab 的 `schema.sql`。评测预算的表授权见[服务账号说明](../../../scripts/database/README.md)。维护时可将评测位调为 0 暂停领取，等待已领取用例完成后再切换所有 Lab 实例。

新库预算默认为 1。运行账号只读预算，维护账号可在线调整，例如：

```sql
UPDATE lab_evaluation_budget SET max_active = 2 WHERE id = 1;
```

试跑和评测分别限制并发。两者会竞争模型配额和检索资源，调整评测位之前要同时观察试跑启动延迟、模型拒绝率和评测完成耗时。

**故障恢复。** 在调用判题 Runner 之前，Worker 持久化清除本次准备令牌。尚处于准备阶段的过期领取可以重排；清除令牌后的未知终态标记为评测异常。过期或被替换的领取令牌无法写入结果。明确的启动前容量拒绝以五秒间隔最多延后 12 次，持续拒绝将答卷标记为评测异常。迟到结果不能覆盖现有状态。

**观测。** Micrometer 的 `lab.evaluation.running` 统计运行中的答卷数，`lab.evaluation.active.slots` 统计正在占用的评测位，两者在同卷并行时可以不同。`lab.evaluation.pending`、`lab.evaluation.errors` 和 `lab.evaluation.oldest.wait` 同样每十秒刷新一次。最老等待按当前待判答卷的交卷时间计算。多个 Lab 导出同一队列快照，查看集群时取最大值。`lab.evaluation.capacity.refused` 统计容量拒绝次数。`lab.evaluation.case.duration` 按 `kind` 和 `phase` 记录取得执行权至交回结果的阶段耗时。`RUN` 含学生图和确定性检查，`GRADE` 含评分材料复核之后的独立语义判定与写回。计数按实例求和，一个含语义判断的用例通常有两条耗时记录。端到端耗时还需包含排队、阶段交接和重试等待。

下面的查询按交卷时刻选样，统计首例等待和自动判题耗时。应用入口的交卷响应时间和学生试跑的首个 `workflow_started` 延迟由 HTTP 客户端分别测量。升级前缺失的时间戳保留为空。

```sql
SELECT e.submitted_run_id, e.status,
       e.first_started_at - s.submitted_at AS first_case_wait,
       e.auto_finished_at - s.submitted_at AS auto_verdict_latency,
       e.capacity_refusals
  FROM lab_workflow_evaluation e JOIN lab_workflow_submission s USING (submitted_run_id)
 WHERE s.submitted_at >= now() - interval '1 day';
```

## 会议纪要自动判题

教师在任务配置的「预览与发布」启用自动判题并填写最多六个隐藏用例，可以用参考工作流试判。保存草稿后发布，判题才对学生生效。每例含会议主题、会议决定及后续待办，决定和待办每行一条。三个输入变量均有值，无待办可填「本次无新增待办」。使用内置会议纪要模板时，学生用模板转换节点和简单变量插值输出 `minutes`，程序核对主题及每一条决定和待办，忽略常见的 Markdown 排版差异。

Task 随发布版本冻结正式用例。学生交卷事务按交卷运行 ID 登记评测，后台用冻结图执行正式用例。普通运行的输出可用于练习，正式评测另有状态。学生只能读取自己的检查结果。教师可在交卷详情读取隐藏用例及输出，系统异常时答卷标记为评测异常。隐藏输入和输出存于 Lab 的评测记录，普通执行历史不会包含正式用例。

| 路径（含网关前缀） | 用途 |
| --- | --- |
| `GET /agent/api/task/manage/{taskId}/grading`、`PUT /agent/api/task/manage/{taskId}/grading` | 教师读取与保存会议纪要判题草稿 |
| `POST /agent/api/lab/meeting-notes-evaluation/preview` | 教师用参考工作流和一个隐藏用例试判 |
| `GET /agent/api/lab/standard/evaluation?taskId=...` | 学生查询本人当前交卷的评测状态和脱敏检查项 |
| `GET /agent/api/lab/submissions/{submittedRunId}/evaluation` | 教师读取交卷评测详情 |

已有库先执行交卷迁移，再执行 [Task 判题配置迁移](../../agent-training-service/service-task/src/main/resources/db/migration/V20261119_meeting_notes_grading.sql) 与 [Lab 判题记录迁移](../../agent-training-service/service-lab/src/main/resources/db/migration/V20261119_meeting_notes_evaluation.sql)，并刷新独立数据库账号权限。

## 知识库问答判题

### 教师配置与发布

在知识检索节点中新建知识库时勾选「设为判题共享知识库」，上传带有条款编号的参考资料，并等待文档索引就绪。教师可以维护自己创建的共享知识库，学生可以选择共享知识库进行检索。为知识库问答准备普通工作流的标准演练，参考流程依次连接开始、知识检索、大模型和结束节点。开始节点声明必填文本 `question`，知识检索读取该问题，大模型使用检索结果作为上下文并在提示词中引用 `question`，结束节点输出大模型文本 `answer`。参考检索采用多路检索，Top K 为 1 至 10，关闭元数据过滤。

在「预览与发布」启用「知识库问答判题」，选择判题共享知识库和评分模型，添加 1 至 6 个隐藏用例。有资料依据的用例填写问题、预期事实、可被检索到的资料原文和条款编号，例如 `L-01`，要求作答流程使用 `[L-01]` 引用。资料未覆盖的用例将条款编号留空，并在「预期事实或回应」中写明应如何说明资料范围。普通练习可单独配置公开测试用例。

从便携任务配置导入时，知识检索节点的 `dataset_id` 留空。Task 发布时用判题配置所选知识库填充参考图的检索节点，并冻结用例、资料修订和评分模型修订。学生模板保留原配置。若学生需要自行选择资料库，标准演练步骤应允许编辑检索节点的 `data.dataset_id`，可通过不带 `equalsTo` 的 `FIELD_EQUALS` 要求填写，正式判题会核对所选库与发布配置是否一致。保存判题草稿后须发布才能供学生使用。同一发布版本只启用一种正式判题。

### 交卷与判题

学生完成步骤并成功运行当前图后提交。Lab 使用已交卷的图快照和该版本的隐藏问题在后台逐例运行。规则检查核对 `answer`、引擎返回的真实检索来源和条款引用。有依据时，检索内容须命中配置的条款及原文，答案须引用该条款，其他引用也须来自本次检索。无依据用例要求答复里没有条款引用，评分模型判断回应是否恰当地说明资料未覆盖。

资料原文与学生答案都应包含完整的条款引用，例如 `[L-01]`。缺失左括号、引用来自其他资料集或把不同片段拼接成一条证据，均不能通过来源检查。

规则通过的用例由已绑定的评分模型检查正确性、完整性和依据一致性。规则检查确定失败的用例直接记为失败。资料或模型修订变化、运行终态未知、证据无法核验等情况标记为 `ERROR`。用例齐全并有明确结论后，全部通过的答卷为 `PASSED`，有用例未通过的答卷为 `FAILED`。

| 路径（含网关前缀） | 用途 |
| --- | --- |
| `GET /agent/api/task/manage/{taskId}/knowledge-qa-grading`、`PUT /agent/api/task/manage/{taskId}/knowledge-qa-grading` | 教师读取与保存知识库问答判题草稿 |
| `GET /agent/api/lab/standard/evaluation?taskId=...` | 学生查询自己的公开评测摘要，含状态、聚合检查和用例计数 |
| `GET /agent/api/lab/submissions/{submittedRunId}/evaluation` | 教师查看交卷的用例、参考资料、答复、检索证据和语义判断 |
| `POST /agent/api/lab/submissions/{submittedRunId}/evaluation/cases/{caseIndex}/retry` | 教师重试异常用例，由服务端选择补评或重新运行，`caseIndex` 从零开始 |

评测 `kind` 对知识库问答返回 `KNOWLEDGE_QA`。正式问题、预期事实、参考资料、正式运行输出、检索证据和模型判断由受教师权限保护的接口提供。学生 API 和普通执行历史不返回正式用例详情。

学生端按「未通过 > 核验异常 > 通过」合并各用例的同类检查。检索证据缺失时，检索项显示「核验异常」和通用提示。教师可以在交卷详情定位受影响的用例。

### 评分超时后的原卷补评

正式用例按交卷运行单中冻结的引擎版本执行。Java V1 重新校验模型和知识库修订，通用题可运行最多 10 个节点的有向无环图。知识问答保持四节点及引用约束。隐藏图的执行不生成学生可订阅的节点事件。语义评分始终使用发布时指定的评分模型和专用评审图。试跑节点日志、对照试验输出均不能作为补评材料。[完整执行边界](../../../docs/adr/ADR-002-workflow-engine.md#学生工作流)

通用判题和知识库问答使用同一套交接机制。确定性检查直接给出结论时无需调用模型。需要语义判断时，Lab 在同一个短事务中校验当前执行令牌和租约、写入 `lab_evaluation_answer`、把该用例改为待评分并释放原执行位。下一次领取使用新令牌。模型与资源服务调用都在数据库事务之外。

按交卷 ID 和用例编号唯一保存原材料、发布版本、材料摘要与评分策略摘要。策略摘要覆盖题库配置、题型、例号、评分指令及协议版本。通用题保留每条语义规则对应的字段与证据，教师页面的展示截断不影响评分。模型版本、资料修订和学员知识库权限在补评时重新核对。评分材料是隐藏数据，和交卷记录一起保留，运行账号只能追加与读取。

整卷为 `ERROR` 且用例齐全时，教师接口给出 `retryMode`。重试请求只传用例编号，服务端根据已保存的材料和原结论决定阶段。

| 模式 | 教师操作 | 行为 |
| --- | --- | --- |
| `GRADE` | 重评原答案 | 仅读取交卷身份、发布版本与评分材料。原图不参与执行。异常或迟到不能覆盖已经生效的判定 |
| `RUN` | 重跑该用例 | 未形成可用的待评作答，由教师明确发起一次原图执行。使用原版本与正式输入 |
| `UNAVAILABLE` | 不提供重试 | 历史判定缺少完整原材料。保留已展示的结果，不从摘要拼出作答 |

超过时限的已启动调用可能仍在上游执行。补评可能再次消耗评分模型额度，平台只允许有效令牌更新成绩。独立阶段的启动前容量拒绝只推迟当前阶段。待评同卷遇到另一用例中止时，已保存的原答卷仍可查看和补评。教师草稿试判使用同步调用，不写正式交卷表。

已有库按[升级顺序](../../../docs/ops/本地运行说明.md#已有数据库升级)执行[评分迁移](../../agent-training-service/service-lab/src/main/resources/db/migration/V20261214_evaluation_answer.sql)。在途数据禁止由不认识 `grade_only` 的旧版 Worker 领取。

### 数据库迁移与隔离验证

完成交卷与会议纪要迁移后，执行 [Task 知识库问答配置迁移](../../agent-training-service/service-task/src/main/resources/db/migration/V20261120_knowledge_qa_grading.sql) 和 [Lab 知识库问答记录迁移](../../agent-training-service/service-lab/src/main/resources/db/migration/V20261120_knowledge_qa_evaluation.sql)，然后刷新独立数据库账号权限。已有评测记录沿用会议纪要类型。启用单用例重跑前执行 [Lab 单用例重跑迁移](../../agent-training-service/service-lab/src/main/resources/db/migration/V20261121_knowledge_qa_case_retry.sql)。

从仓库根目录执行规则和自动评测的定向测试。

```powershell
mvn -f agent-training-backend/pom.xml -pl agent-training-service/service-lab -am '-Dtest=KnowledgeQaRulesTest,AutomaticEvaluationTest,MeetingNotesEvaluationAuthorizationTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

在拥有独立 PostgreSQL、平台知识索引和可用模型的联调环境中，通过教师页面配置并发布。使用两名验收学生分别提交按条款作答的工作流，以及能完成普通运行但没有给出所需引用的工作流。核对第一名学生的「评测通过」及教师详情中的三项自动评分。第二次交卷应在规则检查后显示「评测未通过」。用学生身份确认页面及接口只显示自己的评测摘要，并确认普通运行历史不出现正式用例。

联调参见[前端实训自测](../../../docs/guides/实训功能前端入口与测试说明.md)，运行细节参见[工作流保存与执行](workflow-architecture.md)。
