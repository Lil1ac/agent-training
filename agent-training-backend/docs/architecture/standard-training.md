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
| `POST /execute/chat/stream` | `LabRunRequest`，执行 Chatflow，可携带会话信息 |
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

## 会议纪要自动判题

教师在任务配置的「预览与发布」启用自动判题并填写最多六个隐藏用例，可以用参考工作流试判。保存草稿后发布，判题才对学生生效。每例含会议主题、会议决定及后续待办，决定和待办每行一条。三个输入变量均有值，无待办可填「本次无新增待办」。使用内置会议纪要模板时，学生用模板转换节点和简单变量插值输出 `minutes`，程序核对主题及每一条决定和待办，忽略常见的 Markdown 排版差异。

Task 随发布版本冻结正式用例。学生交卷事务按交卷运行 ID 登记评测，后台用冻结图执行正式用例。普通运行的输出可用于练习，正式评测另有状态。学生只能读取自己的检查结果。教师可在交卷详情读取隐藏用例及输出，系统异常进入待复核。隐藏输入和输出存于 Lab 的评测记录，普通执行历史不会包含正式用例。

| 路径（含网关前缀） | 用途 |
| --- | --- |
| `GET /agent/api/task/manage/{taskId}/grading`、`PUT /agent/api/task/manage/{taskId}/grading` | 教师读取与保存会议纪要判题草稿 |
| `POST /agent/api/lab/meeting-notes-evaluation/preview` | 教师用参考工作流和一个隐藏用例试判 |
| `GET /agent/api/lab/standard/evaluation?taskId=...` | 学生查询本人当前交卷的评测状态和脱敏检查项 |
| `GET /agent/api/lab/submissions/{submittedRunId}/evaluation` | 教师读取交卷评测详情 |
| `POST /agent/api/lab/submissions/{submittedRunId}/evaluation/review` | 教师复核待复核的交卷，记录结论与原因 |

已有库先执行交卷迁移，再执行 [Task 判题配置迁移](../../agent-training-service/service-task/src/main/resources/db/migration/V20261119_meeting_notes_grading.sql) 与 [Lab 判题记录迁移](../../agent-training-service/service-lab/src/main/resources/db/migration/V20261119_meeting_notes_evaluation.sql)，并刷新独立数据库账号权限。

## 知识库问答判题

### 教师配置与发布

在知识检索节点中新建知识库时勾选「设为课程共享知识库」，上传带有条款编号的课程资料，并等待文档索引就绪。教师可以维护自己创建的共享知识库，学生可以选择共享知识库进行检索。为知识库问答准备普通工作流的标准演练，参考流程依次连接开始、知识检索、大模型和结束节点。开始节点声明必填文本 `question`，知识检索读取该问题，大模型使用检索结果作为上下文并在提示词中引用 `question`，结束节点输出大模型文本 `answer`。参考检索采用多路检索，Top K 为 1 至 10，关闭元数据过滤。

在「预览与发布」启用「知识库问答判题」，选择课程共享知识库和评分模型，添加 1 至 6 个隐藏用例。有资料依据的用例填写问题、预期事实、可被检索到的资料原文和条款编号，例如 `L-01`，要求作答流程使用 `[L-01]` 引用。资料未覆盖的用例将条款编号留空，并在「预期事实或回应」中写明应如何说明资料范围。普通练习可单独配置公开测试用例。

从便携任务配置导入时，知识检索节点的 `dataset_ids` 留空。Task 发布时用判题配置所选知识库填充参考图的检索节点，并冻结用例、资料修订和评分模型修订。学生模板保留原配置。若学生需要自行选择资料库，标准演练步骤应允许编辑检索节点的 `data.dataset_ids`，可通过不带 `equalsTo` 的 `FIELD_EQUALS` 要求填写，正式判题会核对所选库与发布配置是否一致。保存判题草稿后须发布才能供学生使用。同一发布版本只启用一种正式判题。

### 交卷、判题和复核

学生完成步骤并成功运行当前图后提交。Lab 使用已交卷的图快照和该版本的隐藏问题在后台逐例运行。规则检查核对 `answer`、引擎返回的真实检索来源和条款引用。有依据时，检索内容须命中配置的条款及原文，答案须引用该条款，其他引用也须来自本次检索。无依据用例要求答复里没有条款引用，是否恰当地说明资料未覆盖由教师确认。

Dify 对段落建立索引时可能去掉段首条款编号的左方括号。Lab 在比对已核验来源的检索片段时恢复这个段首标记，例如将 `L-01]` 识别为 `[L-01]`。学生答案仍须使用带方括号的完整条款编号。

规则通过的用例进入 `REVIEW_REQUIRED`，评分模型针对正确性、完整性和依据一致性给建议。教师打开交卷评测，查看学生答案、规则检查、检索证据和模型建议，逐项确认并填写复核原因。规则检查确定失败的用例直接记为失败。资料或模型修订变化、运行失败、证据无法核验等情况保留待复核，仍缺核验依据的用例不能确认为通过。全部用例通过后，学生端显示 `PASSED`。存在可确定的失败时显示 `FAILED`，同时保留教师已确认的判断。

| 路径（含网关前缀） | 用途 |
| --- | --- |
| `GET /agent/api/task/manage/{taskId}/knowledge-qa-grading`、`PUT /agent/api/task/manage/{taskId}/knowledge-qa-grading` | 教师读取与保存知识库问答判题草稿 |
| `GET /agent/api/lab/standard/evaluation?taskId=...` | 学生查询自己的公开评测摘要，含状态、聚合检查和用例计数 |
| `GET /agent/api/lab/submissions/{submittedRunId}/evaluation` | 教师查看交卷的用例、参考资料、答复、检索证据和语义判断 |
| `POST /agent/api/lab/submissions/{submittedRunId}/evaluation/review` | 教师提交原因及 `caseReviews`，按从零开始的 `caseIndex` 和判断 `code` 记录确认结果 |
| `POST /agent/api/lab/submissions/{submittedRunId}/evaluation/cases/{caseIndex}/retry` | 教师重跑缺少可核验证据的单个用例，`caseIndex` 从零开始 |

评测 `kind` 对知识库问答返回 `KNOWLEDGE_QA`。正式问题、预期事实、参考资料、正式运行输出、检索证据和模型判断由受教师权限保护的接口提供。学生 API 和普通执行历史不返回正式用例详情。

学生端按「未通过 > 待核验 > 通过」合并各用例的同类检查。检索证据缺失时，检索项显示「待核验」和通用提示。教师可以在交卷详情定位受影响的用例。

待复核的知识库问答已记录全部用例时，教师可对缺少可核验证据的单个用例点击「重跑该用例」。Lab 复用原交卷图、发布版本和正式问题入队，只替换目标用例的结果。重跑期间暂停整卷复核，取得可核验材料后继续逐项确认。评分模型不可用时仍可依据已有材料人工复核。

### 数据库迁移与隔离验证

完成交卷与会议纪要迁移后，执行 [Task 知识库问答配置迁移](../../agent-training-service/service-task/src/main/resources/db/migration/V20261120_knowledge_qa_grading.sql) 和 [Lab 知识库问答记录迁移](../../agent-training-service/service-lab/src/main/resources/db/migration/V20261120_knowledge_qa_evaluation.sql)，然后刷新独立数据库账号权限。已有评测记录沿用会议纪要类型。启用单用例重跑前执行 [Lab 单用例重跑迁移](../../agent-training-service/service-lab/src/main/resources/db/migration/V20261121_knowledge_qa_case_retry.sql)。

从仓库根目录执行规则和复核的定向测试。

```powershell
mvn -f agent-training-backend/pom.xml -pl agent-training-service/service-lab -am '-Dtest=KnowledgeQaRulesTest,KnowledgeQaReviewTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

在拥有独立 PostgreSQL、Dify 知识索引和可用模型的联调环境中，通过教师页面配置并发布。使用两名验收学生分别提交按条款作答的工作流，以及能完成普通运行但没有给出所需引用的工作流。观察第一名学生的「待复核」，用教师页面确认三项语义判断后查看「评测通过」。第二次交卷应在规则检查后显示「评测未通过」。用学生身份确认页面及接口只显示自己的评测摘要，并确认普通运行历史不出现正式用例。

联调参见[前端实训自测](../../../docs/guides/实训功能前端入口与测试说明.md)，运行细节参见[工作流保存与执行](workflow-architecture.md)。
