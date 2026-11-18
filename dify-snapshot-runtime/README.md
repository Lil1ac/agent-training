# Dify 工作流运行时

平台通过扩展后的 Dify API 直接执行 Lab 传入的图。扩展使用 Dify 原生 Workflow / Chatflow 生成器、工作区资源和代码沙箱。临时 App 和 Workflow 保存在本次运行上下文，执行历史、会话及文件仍由 Dify 管理，平台另存教学审计。

## 启用 Dify 引擎直调

启用课堂模型配额时，先升级所有处理课堂运行和插件回调的 Dify API 进程，
在进程环境中设置 `AGENT_TRAINING_MODEL_QUOTA_REDIS_URL`，指向各 Lab 使用的同一个 Redis 实例和库号。
支持 `redis://` 和 `rediss://`，凭据由部署环境注入。再在所有 Lab 启用
`WORKFLOW_MODEL_QUOTA_ENABLED`。启用后 Lab 使用版本化私有入口 `/engine/runs/quota-v1/stream`。
窗口和预计 token 配置、回退和验证见[逐调用模型配额](../agent-training-backend/docs/verification/2026-11-18-model-call-quota/README.md)。

1. 从仓库根目录构建扩展镜像。Dockerfile 固定 Dify API 1.11.2，`patch_dify.py` 在补丁锚点未匹配时会中止构建。

   ```powershell
   docker build -t agent-training/dify-snapshot-api:1.11.2 ./dify-snapshot-runtime
   ```

2. 在同版本的自托管 Dify 环境中，将 API 服务镜像设为刚构建的镜像，沿用 Dify 的启动命令、数据库、Redis、worker 和插件配置。给 API 容器注入以下环境变量。

   | 变量 | 用途 |
   | --- | --- |
   | `AGENT_TRAINING_ENGINE_WORKSPACE_ID` | 已配置所需模型、知识库和插件的 Dify 工作区 UUID |
   | `AGENT_TRAINING_SNAPSHOT_TOKEN` | 与 Lab 共用的私有运行接口密钥 |
   | `AGENT_TRAINING_ENGINE_MAX_CONCURRENT` | 每个 API 进程的执行槽位，默认 4 |
   | `SERVER_WORKER_CONNECTIONS` | gevent 每 worker 的 HTTP 连接额度；本机验证 64 可避免 10 连接配置下的突发排队，不代表可执行 64 个工作流 |

3. 给 `service-lab` 注入以下变量后启动。用容器部署时，URL 应指向 Java 进程可访问的 API 地址。

   | 变量 | 值 |
   | --- | --- |
   | `DIFY_SNAPSHOT_RUNTIME_URL` | 扩展 Dify API 的根地址，如 `http://127.0.0.1:5001` |
   | `DIFY_SNAPSHOT_RUNTIME_TOKEN` | 与 Dify 侧 `AGENT_TRAINING_SNAPSHOT_TOKEN` 相同 |
   | `DIFY_ENGINE_TIMEOUT_SECONDS` | Java 到 Dify 的总运行时限，默认 180 秒 |

`POST /internal/agent-training/v1/engine/runs/stream` 及同前缀下的接口均使用 Bearer 密钥。该前缀只向调用它的平台内网服务开放，外网反向代理应拒绝该路径。

## 运行语义

- 直调使用工作区、教学任务和工作流类型派生作用域 ID。Dify 的 `sys.app_id` 返回该 ID。旧草稿产生的 Chatflow 会话需重新开启。
- Dify Redis 为同一工作区内的学生提供跨进程运行互斥与预检。每个 Dify API 进程默认有四个并发槽位，`GET /internal/agent-training/v1/engine/capacity` 返回该进程的活动数、峰值和拒绝计数，仍需私有令牌。
- 停止使用平台预先分配的运行 ID：在原生队列启动前绑定控制任务 ID，因此不依赖首个 SSE。HTTP 202 只表示命令接受，找不到任务归属返回 404；Lab 持久化停止意图并重试。真实终态在原生 worker 退出后转发，之后归还槽位。
- 运行时校验会话、父消息、本地上传文件的归属。模型、知识库和工具使用所配置工作区的资源。聊天语音使用该工作区的默认语音识别和语音合成模型。

模型配置由平台持有，Dify 保存执行副本。`platform_model_provider` 保存供应商公开定义及同步版本，`platform_model_credential` 保存 AES-256-GCM 加密凭据，`platform_workflow_model` 保存模型目录。`workflow_model_default` 仍保存新建 LLM / 重排节点的默认选择；它不修改已有节点或 Dify 的默认语音模型。

## 平台模型配置升级

1. 先构建并部署包含 `model_registry_bridge.py` 的同版本扩展镜像。旧的私有凭据新增/切换接口已由 `GET /engine/model-registry` 和 `PUT /engine/model-registry/providers/{平台供应商ID}` 替代；这些接口仍由统一的私有 Bearer 密钥保护。
2. 当前源码的模型管理归 `service-dify-admin`，新库使用资源服务 `schema.sql`。从旧 Lab 版本升级时按[模型归属与切换说明](../agent-training-backend/docs/architecture/model-ownership.md)执行 `V20261116_model_ownership.sql` 并调整表权限。Lab 中的 `V20261113_platform_model_registry.sql` 保留为历史迁移；项目不会自动执行这些迁移。
3. 为 `service-dify-admin` 注入 `MODEL_CREDENTIAL_ENCRYPTION_KEY`：32 个随机字节的 Base64 编码。密钥独立于 JWT 和 Dify 令牌，不写入数据库或代码仓库；与数据库分开备份。首次新安装可用 `python -c "import base64,secrets; print(base64.b64encode(secrets.token_bytes(32)).decode())"` 生成。资源服务所有实例使用同一密钥；从旧 Lab 迁移必须沿用原密钥。已有凭据后不能直接换密钥，否则需恢复原密钥或重新录入凭据。
4. 重启资源服务（service-dify-admin），在管理端“模型配置”点击“更新供应商与模型目录”。这只导入公开定义和可用模型元信息，不读取历史密钥。普通目录读取、凭据保存和默认模型设置使用平台数据库，Dify 离线时仍可操作已有供应商。
5. 重新录入需要接管的历史凭据，或新增供应商通用凭据/自定义模型凭据。支持供应商声明的 LLM、Embedding、Rerank、TTS、STT 类型。插件仍需在 Dify 安装；本功能不负责插件安装。历史 Dify 凭据保留，不会自动删除。

平台保存成功不代表运行端校验成功。同步状态区分“待录入、待同步、已同步、同步失败”；后台领取已提交配置，失败后约 60 秒自动重试，也可手动重新同步。凭据不回显，编辑时不勾选重新录入只修改名称。删除立即清除平台密文，保留删除标记以补偿运行副本删除。

同步以平台凭据 UUID 派生固定的 `atp_` 名称，只维护自己创建的副本。Dify 按供应商加锁并拒绝旧版本，本地以租约和版本校验确认结果，防止请求超时重试重复创建、旧响应覆盖新配置。同步不是跨库事务：失败时 Dify 可能仍使用上次副本或部分已更新配置，应修正失败后重试。凭据通过内网接口传输，跨不可信网络部署时该连接需使用 TLS。

恢复到新 Dify 工作区时先安装相同插件、配置新的运行时地址/工作区，再对平台已有供应商点击重新同步。平台数据库和加密密钥齐全即可重新生成受管凭据副本；历史未接管凭据不在恢复范围。模型目录反映最近一次发现/同步的结果，并不表示实时在线健康。

定向测试：在隔离 PostgreSQL 设置 `MODEL_REGISTRY_TEST_JDBC_URL`（用户 `postgres`），运行 `PlatformModelRegistryPostgresTest`；它为每个用例创建并清理独立 schema。运行端用 `test_model_registry_bridge.py` 在固定 Dify 镜像中验证幂等、旧版本拒绝、删除和重建，测试不使用真实模型密钥。

## 平台知识库副本

知识库新建、上传、配置和重建先保存平台数据库，再由 `service-dify-admin` 异步同步。启用需先执行 `V20261114_knowledge_sync.sql`、`V20261115_knowledge_configuration.sql`，同时升级 **Dify API 和 worker** 到本 Dockerfile 生成的镜像，部署资源服务的模型目录/内部解析接口，并向 `service-dify-admin` 注入私有运行 URL / token。API 与 worker 需要连接同一 Dify PostgreSQL、Redis 和原件存储。

扩展使用每代固定副本 UUID、持久代数/版本与删除标记、数据库互斥和可重投索引任务。重建更换 Dify 副本，平台工作流中的知识库和文档编号保持不变；旧队列消息不能写入新代。高质量索引必须传入平台选定的模型，不使用 Dify 默认 Embedding。

按新项目处理，不导入旧数据；运行路径不再读取历史 shadow 映射文件或通过 SDK 回退读取旧资料。正文升级需执行平台 `V20261116_knowledge_content.sql` 并更新 API、worker 和知识库服务。首次原生解析通过私有 `/documents/{id}/content` 导出正文和分段；平台确认保存后，重建传入 `platform_content`，运行端仅为启用分段生成索引，并还原平台分段编号。同一代配置与内容不可修改，失败重试清理残留分段。父子索引使用独立只读会话获取账号，避免原生账号加载关闭索引事务会话。解析、向量索引与检索继续使用 Dify 能力。完整边界、部署顺序与测试见 [知识库设计](../docs/student-dataset-knowledge-design.md)。

及时回存升级同时更新 API、worker、知识库服务和前端，无新增表迁移。提取后保存 `EXTRACTED` 快照，切分后、索引前保存 `SEGMENTED` 快照；内容接口在无结果时返回 204，有结果时索引中/失败均返回快照。平台轮询独立回收已产出的内容，不将“正文已保存”视为“可检索”。同代首次索引重试可携带已生成且完全一致的快照，worker 复用完整切分结果继续索引。此功能沿用 Dify 原生解析器，没有引入自研解析器。

## 解耦阶段状态

2026-11-12：模型配置与加密凭据、知识库原件与设置、正文分段回存/编辑、异步副本同步、失败重试及手动重建作为本阶段已完成范围保留。解耦扩展工作停止，完整清单见[阶段总结](../docs/dify-decoupling-summary.md)。

图片/附件归档、OSS 接入、页码来源回存、自动健康检查/自动恢复及增量同步暂缓。现有 READY 只表示文本快照与索引上次同步就绪，不证明图片完整或运行端实时健康。图片及其绑定仍可能仅在 Dify；Dify 会话、运行上传文件等也未因知识库解耦自动归档平台。自研解析器、独立向量库、替换执行引擎不在当前范围。

## 在隔离环境验证

安装 `httpx`，在执行脚本的环境中设置 `DIFY_SNAPSHOT_RUNTIME_TOKEN`，然后在仓库根目录运行。

```powershell
python dify-snapshot-runtime/smoke_engine.py --url http://127.0.0.1:5001
python dify-snapshot-runtime/smoke_engine.py --url http://127.0.0.1:5001 --code-sandbox
```

基础脚本覆盖图执行、并发请求隔离、Chatflow 会话和文件校验。沙箱测试还覆盖运行中预检、重复准入和停止。可用 `--llm-provider` 与 `--llm-model`、`--dataset-id`、`--plugins` 验证已配置的模型、知识库与插件。若要确认直调的持久化行为，在隔离 Dify 数据库比较运行前后的 `apps` 和 `workflows` 行数。

参见 [平台工作流架构](../agent-training-backend/docs/architecture/workflow-architecture.md)。

运行单与审计的真实故障注入、停止确认和容量对照见[实测与面试准备](../agent-training-backend/docs/architecture/workflow-stop-capacity.md)，复现入口见[本地验证脚本](../scripts/runtime/README.md)。停止协议升级需同时应用 Lab 停止字段迁移、升级 Lab 和前端。
