# 项目文档

| 任务 | 文档 |
| --- | --- |
| Agent 过程评测、增量试跑、模型配额、校准和上下文 | [架构与实施顺序](adr/ADR-007-agent-evaluation-and-replay.md) · [练习、实验与复测](verification/agent-runtime/README.md) |
| 附件、图片、索引和重排 | [存储与升级](ops/文件存储与混合检索.md) · [设计与计划](adr/ADR-006-resource-storage-and-retrieval.md) · [附件示例](examples/attachment-workflow.json) · [检索示例](examples/hybrid-retrieval-workflow.json) · [验收记录](verification/workflow-platform.md) |
| 启动本地环境 | [本地运行说明](ops/本地运行说明.md) |
| 部署到服务器 | [生产环境部署说明](ops/生产环境部署说明.md)、[云主机部署步骤](ops/部署到云主机步骤.md) |
| 理解当前工作流调用链 | [工作流保存与执行](../agent-training-backend/docs/architecture/workflow-architecture.md)、[领域术语](../CONTEXT.md) |
| 工作流协议、节点语义与示例 | [平台工作流与实施计划](adr/ADR-003-independent-workflow.md) · [节点契约与边界](adr/ADR-004-native-node-coverage.md) · [验收记录](verification/workflow-platform.md) · [离线图](examples/offline-workflow.json) · [组合图](examples/independent-workflow.json) · [结构化计划](examples/structured-workflow.json) |
| 华东师大模型 | [服务端配置](ops/本地运行说明.md#华东师大模型) · [验收方式](../scripts/runtime/README.md#华东师大模型) |
| 多轮聊天、隔离脚本、MCP、文档解析 | [架构与实施顺序](adr/ADR-005-native-chat-sandbox-tools-documents.md) · [执行服务](../workflow-runner/README.md) · [扩展验收](verification/workflow-platform.md) |
| 工作流、节点恢复与原卷补评 | [选型与执行边界](adr/ADR-002-workflow-engine.md) · [集成验收](verification/workflow-platform.md) |
| 文件与检索 | [知识库设计](student-dataset-knowledge-design.md) · [文件存储与混合检索](ops/文件存储与混合检索.md) |
| 配置 Agent 题库、作答和查分 | [Agent 题库与自动评测](guides/Agent题库与自动评测.md) |
| 运行节点实验、核对实时来源和发布记录 | [题库实时判题与独立实验](guides/题库实时判题与独立实验.md) · [8 道在架题本机验收](verification/agent-oj-practice-bank-20261216.md) |
| 自然语言批量出题、模拟环境、自动修正和升级 | [Agent 题库自动出题与试评](guides/Agent题库自动出题与试评.md) · [隔离验收记录](verification/agent-oj-authoring-20261216.md) · [真实模型逐题结果](verification/agent-oj-live-20261216.md) |
| 联调标准演练和自由实验 | [实训功能自测](guides/实训功能前端入口与测试说明.md)、[标准演练步骤协议](../agent-training-backend/docs/architecture/standard-training.md) |
| 参加公开测试、提交与查榜 | [公开测试与排行榜](../agent-training-backend/docs/architecture/exam-leaderboard.md)、[公开参加与查榜压测](../agent-training-backend/docs/verification/2026-11-19-public-tests.md) |
| 核对自动评测和站内信 | [评测并发与调度](../agent-training-backend/docs/architecture/standard-training.md#隐藏用例的集群槽位)、[交卷与评测结果通知](../agent-training-backend/docs/architecture/workflow-run-reliability.md#交卷与评测结果通知) |
| 升级已有数据库 | [迁移顺序](ops/本地运行说明.md#已有数据库升级)、[生产发布检查](ops/生产环境部署说明.md) |
| 开发后端 | [后端文档索引](../agent-training-backend/docs/README.md)、[架构决策](adr/) |
| 开发前端或维护教学任务 | [前端说明](../agent-training-web/README.md)、[实训指南](guides/README.md) |
| 维护环境和性能 | [运维文档](ops/README.md) |
| 隔离微服务数据库权限 | [账号、表归属及切换验收](../scripts/database/README.md) |
| 排查运行问题 | [运行单与审计](../agent-training-backend/docs/architecture/workflow-run-reliability.md)、[停止与容量](../agent-training-backend/docs/architecture/workflow-stop-capacity.md)、[有界排队](../agent-training-backend/docs/architecture/workflow-run-queue.md)、[运行指标](../agent-training-backend/docs/architecture/workflow-run-observability.md) |

## 提交前的隐私检查

- 只在 `.env` 或部署环境中配置真实凭据。更新 `.env.example` 时使用空值或占位符。工作流导出文件也要检查 HTTP 请求头、查询参数、示例输入和知识库内容。
- 把压测身份、原始响应、浏览器状态和截图放在仓库外或根目录 `.cache/`、`output/` 下。共享复测结果时只保留合成样例、实验条件和脱敏指标。
- 先用 `git status --short -uall` 核对文件，再用 `git diff --cached` 查看将要提交的具体内容。`git check-ignore -v -- 路径` 可定位命中的[忽略规则](../.gitignore)。`git ls-files -ci --exclude-standard` 可找出已被跟踪却命中忽略规则的文件。

忽略规则对已跟踪文件和历史提交无效。若凭据曾经推送到远端，先吊销或轮换，再处理仓库中的副本。
