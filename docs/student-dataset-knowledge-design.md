# 平台知识库与 Dify 检索副本

阶段状态（2026-11-12）：本阶段解耦工作结束，保留已实现能力；扩展项暂缓，不安排自动续做。完成清单、架构和验收范围见[解耦阶段总结](dify-decoupling-summary.md)。

## 当前边界

平台持有知识库名称、描述、归属、共享权限、模型绑定、检索与分段设置、原始文件、解析正文、当前分段和同步任务。新建、上传、编辑、保存设置和重建先提交平台数据库事务，再异步同步。文件解析、切分与索引继续使用 Dify 能力；正文提取后即可回存，完整分段生成后再补齐，不等待索引成功。文本快照完整且运行索引成功才确认文档 READY，后续索引重建消费平台分段快照；READY 不代表图片等全部解析产物已经归档。

按开发期新项目处理，不导入或恢复旧 Dify 资料；没有平台配置记录的旧知识库不再出现在可选列表。移除历史补档、SDK 读取回退和 shadow 映射，不删除旧业务数据库行。工作流引用新建平台知识库后，可继续使用既有 `dataset_ids` 格式。

正文和分段预览、文本/QA 答案/父子分段编辑、分段启停均由平台提供，Dify 离线时已保存内容仍可读取。向量索引和检索仍在 Dify，首次文件解析也依赖它。插件安装和模型首次发现仍需运行端，已有可用模型目录保存在平台。

### 已确认的解耦目标与计划

平台拥有权威业务数据与管理入口，Dify 提供能力并保存必要的运行副本。继续使用 Dify 解析、模型调用、向量索引、检索和工作流执行符合此边界；不把脱离 Dify 运行作为完成标准。

1. 已落地：平台模型配置和加密凭据、知识库及原件、处理设置、正文与分段编辑、异步副本同步和手动重建。
2. 本轮已落地：解析结果及时回存，正文提取、分段生成与索引成功成为独立可观察的阶段；失败、重试和旧回执隔离已验证，见[知识库集成测试](../dify-snapshot-runtime/test_knowledge_copy_integration.py)。
3. 已完成核查：图片、附件及页码的归档缺口，见[解析产物核查与暂缓方案](knowledge-artifact-archive-plan.md)。核查完成不等于资源归档功能完成。
4. 暂缓且未实施：图片/附件归档、OSS 接入、页码/来源结构回存、副本自动健康检查与自动恢复、文档/分段级增量同步。现有手动重建与失败重试保留；这些扩展项不作为本阶段完成条件。
5. 不纳入当前范围：自研解析器、独立向量库、替换工作流引擎、旧资料恢复。不再默认推进下一轮解耦，后续有实际需求再评估。

## 数据与编号

- `student_dataset`：平台知识库，`dataset_id` 是平台生成的 UUID。
- `knowledge_dataset_configuration`：平台设置、运行配置快照、当前副本代数 `generation` 和 `rebuilding` 门禁。Embedding / Rerank 绑定平台模型 UUID，通过平台只读模型契约解析供应商和模型名称，不下发凭据。当前源码的模型管理归 `service-dify-admin`，服务内使用本地实现；早期部署曾由 Lab 提供，切换见[模型归属说明](../agent-training-backend/docs/architecture/model-ownership.md)。
- `student_dataset_document`：平台上传记录。新文档的 `document_id` 与兼容字段 `batch` 使用同一平台 UUID。
- `knowledge_document_archive`：原件以 BYTEA 保存在平台 PostgreSQL，记录文件名、大小和 SHA-256。保留现有每文件 10 MiB 限制，以及 PDF、DOCX、TXT、Markdown 支持。
- `knowledge_document_content`：JSONB 保存初次解析正文、分段 UUID、内容、答案、子段和启用状态；revision 用于编辑冲突检测，edited 防止分段规则变化覆盖人工编辑。原件与初次解析正文不随分段编辑变化。

内容 JSON 的 `stage` 区分 `EXTRACTED`（正文已提取，分段未完成）和 `SEGMENTED`（完整分段已生成）；既有无此字段的完整快照按 SEGMENTED 读取。EXTRACTED 只提供正文查看，不作为空分段索引输入，不允许编辑分段。首次补齐完整分段使 revision 增加一次；相同回执不重复增加版本。此升级复用既有 JSONB 表，无新增数据库迁移。
- `knowledge_sync_job`：资源类型、公开编号、配置快照、运行副本编号、版本、状态、错误、重试时间和领取租约。新建/上传与任务入队在同一个事务提交。

工作流继续保存 `data.dataset_ids`。Dify 用工作区、资源类型、平台 UUID 和代数派生副本编号；执行前映射知识库编号，检索结果还原平台知识库和文档编号。每次重建使用新一代副本，旧副本异步清理不会误删新索引。

## 平台配置与重建

高质量索引必须显式选择平台 Embedding 模型，不读取 Dify 默认模型。支持语义、全文及带重排模型的混合检索；经济索引使用关键词检索。设置还包括 Top K、分数阈值、文档语言、自动/自定义/父子分段，以及分段长度、重叠和预处理参数。

普通上传沿用知识库设置，高级上传仅覆盖该文件的处理参数。点击“重建索引”保留各文件覆盖参数；点击“保存并重建”将新设置应用到全部在用文档。修改设置会重建整个库，暂不做增量差异计算。

编辑或启停分段在同一事务中更新正文版本并发起全库重建。索引只消费启用分段，检索结果还原平台分段编号；禁用内容仍保留在平台。变更模型或检索参数保留内容快照；变更实际文件的分段规则、格式或语言需要重新解析。存在人工编辑时拒绝重新解析并提示新建库，避免静默丢失编辑。重建进行中可查看正文，重复编辑会提示等待或重试。

重建在平台事务内检查原件完整性、增加代数并更新所有有效同步任务。已有租约保留，旧响应必须通过版本检查才能确认；Dify 端同时检查代数、版本和删除标记，旧请求/旧队列任务不能复活旧副本。重建过程中禁止新上传和新检索，所有有效文档 READY 后才解除门禁；原件仍可下载。失败时可重试，或修正配置后发起新一代重建。

## 同步、重试与删除

正常状态为 `PENDING → SYNCING → INDEXING → READY`（库容器没有 INDEXING 阶段）。失败为 `FAILED`，后台约 60 秒后再尝试，也可在页面重试。索引本身失败时，手动重试增加版本并重新派发索引。

库列表另外聚合文档就绪情况：容器 READY 但无文档时展示 EMPTY，有文档但无就绪文档时展示 INDEXING 或 FAILED；EMPTY 仅是列表状态，不写入同步任务。向已有可用库追加失败文件时，既有就绪文档仍可检索。

后台按数据库租约领取任务，先同步库容器，再同步文档。HTTP 请求不持有平台数据库事务。完成确认必须匹配领取令牌和版本；进程中断后，过期租约可重新领取。

首次解析在 Dify 原生提取完成处保存 EXTRACTED 快照，在原生切分完成、token 计数/分段写入/向量索引之前保存 SEGMENTED 快照。私有内容接口对尚未产生结果返回 204；一旦有快照，不论索引中还是失败都可读取。平台在后续轮询中回收并持久化（通常约 5 秒轮询间隔，并非同步推送），不等待 READY。失败任务同样回收，网络中断时依赖持久快照和重试补收。

正文回执与任务状态在同一平台事务确认，并受代次任务版本和领取令牌约束。已完成分段和人工编辑不可被解析回执覆盖。首次索引失败后，同代重试允许携带与 Dify 已生成快照完全一致的平台内容，仍拒绝同代内容修改；完整切分结果直接用于重试索引，保留分段编号。

Dify 的 `agent_training_knowledge_copy` 表保留代数、版本和删除标记，同一代固定 UUID 避免请求超时产生重复文件。API 和索引 worker 用同一个 PostgreSQL advisory lock 串行操作同一库。文件提交后消息投递失败，可由平台再次请求补投；重复索引消息会跳过已完成文档，处理中断则通过 Dify 原生重试清理旧分段后重建。

删除先在平台隐藏资料、提交墓碑，再清理远端。删除在途的知识库不能用于新运行，防止仍检索到已删除内容；已有运行不会被强制中断。单个文档清理失败会在所属知识库显示状态并可重试。整库删除后不可再选择，后台继续重试清理。墓碑和原件软删除记录保留，便于核查，不提供还原入口。

新库至少有一份 READY 文档才可运行；向已有可用库追加文档时，已有 READY 文档仍可检索。所有创建、上传、删除和重试沿用身份与归属检查，学生无法修改教师共享库。

## 页面与接口

知识检索节点中显示库和上传记录的同步状态、重建进度、错误提示、重试按钮及原件下载。选中自己创建的知识库可打开“知识库设置”或“重建索引”。页面串行轮询状态，组件关闭后停止。知识库详情和文档列表只从平台读取。

创建请求增加必填 `settings`；已有列表、上传、下载和编号格式保持。新增：

- `POST /api/knowledge/student/datasets/{datasetId}/retry?userId=...`
- `POST /api/knowledge/student/datasets/{datasetId}/documents/{documentId}/retry?userId=...`
- `GET /api/knowledge/student/datasets/{datasetId}/settings?userId=...`
- `PUT /api/knowledge/student/datasets/{datasetId}/settings?userId=...`
- `POST /api/knowledge/student/datasets/{datasetId}/rebuild?userId=...`
- `GET /api/knowledge/student/datasets/{datasetId}/documents/{documentId}/content?page=1&size=20`
- `PUT /api/knowledge/student/datasets/{datasetId}/documents/{documentId}/content/segments/{segmentId}`：正文 revision 必填，可更新 content、answer、enabled、children；身份取自登录上下文。父段编辑需同时提交子段。

上述 `userId` 必须与登录用户一致。同步错误只返回固定说明，不返回 Dify 原始错误、模型凭据或文档内容。

## 启用顺序

1. 备份平台数据库、Dify 数据库、当前镜像和服务 JAR。
2. 在平台数据库依次执行 `service-dify-admin/src/main/resources/db/migration/` 中的 `V20261114_knowledge_sync.sql`、`V20261115_knowledge_configuration.sql`、`V20261116_knowledge_content.sql`。新安装使用更新后的 `schema.sql`。启用数据库账号隔离时按 `scripts/database/ownership.json` 为新表重新授权与校验。Dify 副本回执表首次调用会补充 generation 字段。
3. 构建 `dify-snapshot-runtime/Dockerfile`，将 Dify **API 和 worker** 一起切到同一扩展镜像，沿用原数据库、存储卷和任务队列配置。只更新 API 会导致专用索引任务无法处理。
4. 配套部署资源服务的模型目录/内部解析接口及知识库功能、Lab、网关和前端。内部调用使用现有服务鉴权。admin 使用与 Lab 相同的 `DIFY_SNAPSHOT_RUNTIME_URL`、`DIFY_SNAPSHOT_RUNTIME_TOKEN`；知识库功能本身无需新增加密密钥。模型由旧 Lab 迁移到资源服务时，按[模型归属说明](../agent-training-backend/docs/architecture/model-ownership.md)迁移原模型密钥与数据库权限。
5. 验证新建库、上传、下载、索引、检索、修改设置、丢失副本后重建和失败重试。高质量索引所选模型需已完成凭据同步。

本轮提供分段编辑和单库全量重建，不提供跨工作区一键迁移或自动发现副本丢失。切换运行工作区前需安装相同插件并恢复模型副本，再逐库重建；此场景尚未做完整验收。READY 是最近一次同步结果，不代表 Dify 实时可用。历史未保存正文的文档不自动回填，可主动重建；开发阶段无需恢复旧数据。当前回存协议覆盖文本正文、文本分段、QA 答案和父子分段；图片/附件二进制及来源结构的缺口已核查，补齐暂缓。原件当前仍为平台 PostgreSQL BYTEA，尚未接入 OSS。不能据此声称所有多模态数据已归档或所有运行文件都能从平台恢复。

## 验证

- `StudentKnowledgeDatasetServiceImplTest` 与既有归档、权限测试：本地保存、不调用 Dify、参数兼容和权限。
- `KnowledgeSyncPostgresTest`：真实 PostgreSQL + MyBatis + 事务代理，验证原件与任务原子提交、失败重试、租约恢复、并发领取、删除/重建旧响应隔离、全库就绪门禁、缺原件回滚和权限。配置 `KNOWLEDGE_TEST_JDBC_URL`、`KNOWLEDGE_TEST_DB_USER`、`KNOWLEDGE_TEST_DB_PASSWORD`，每个用例创建并删除随机 `knowledge_it_` schema。
- `InternalModelControllerTest`：可用模型类型、平台编号解析和无凭据返回契约。
- `dify-snapshot-runtime/test_knowledge_copy_integration.py`：在隔离数据库、Redis 和存储中测试原生索引、同名文件、消息补投、墓碑、跨代重建、旧任务隔离及平台编号还原。使用 economy 索引，不调用付费模型。

前端执行 `vite build`；全仓库类型检查如有既有错误，应单独记录，不把构建通过写成全仓类型检查通过。
