# Agent 实训平台

面向 Agent 开发教学的实训平台。教师发布任务和步骤协议，学生在画布中编辑、运行工作流并交卷。交卷保留当时的任务版本、工作流和运行记录。对于配置了自动评测的标准演练，平台用隐藏用例回放交卷，教师可以核对输出、检索证据和待复核的评分项。教学示例见[师生实训流程](docs/guides/实训功能前端入口与测试说明.md)。

## 一堂课怎样开展

| 角色 | 可以完成的工作 |
| --- | --- |
| 教师 | 手工配置、导入或由 AI 生成任务草稿，预览并发布固定版本。授课时查看学生进度和运行统计，课后查看交卷时的工作流，逐项复核评分。 |
| 学生 | 在自由实验中搭建自己的工作流，或按标准演练逐步完成任务。在画布中查看节点输出和运行状态，交卷后查阅自己的评测反馈。 |
| 管理员 | 配置运行模型，查看知识库原件、正文和分段的同步状态，检查运行队列和待投递的审计记录。 |

## 工作流如何运行

学生提交的图和输入由 `service-lab` 转为本次运行的请求。Lab 通过内网把请求交给扩展后的 Dify API。Dify 原生 Workflow / Chatflow 生成器直接执行图，SSE 事件经 Lab 和网关返回前端。平台另外保存执行轨迹和节点快照，用于教学审计。

直调模式在 Dify 请求上下文中构造临时的 App 与 Workflow 配置，使用指定工作区的模型、知识库、插件和沙箱。配置方法见 [Dify 运行时](dify-snapshot-runtime/README.md)。

课堂集中提交时，Lab 可启用 PostgreSQL 有界队列，并通过 Redis 在多个实例间共享模型配额。运行结束后，Lab 先保存终态和审计数据，再投递给 Execution 写入轨迹。默认通过 Feign 投递，也可配置 RabbitMQ 并在故障恢复后补投。[运行排队](agent-training-backend/docs/architecture/workflow-run-queue.md) · [审计与故障恢复](agent-training-backend/docs/architecture/workflow-run-reliability.md)

## 本地启动

1. 准备 JDK 17、Maven、Docker Compose、Node.js 22.12+ 和 pnpm。教师端 AI 生成任务还需要给 Task 服务配置 Python 3.10+。
2. 首次启动时，将根目录的 [.env.example](.env.example) 复制为 `.env`，设置 `POSTGRES_PASSWORD`，并按数据库账号填写应用连接信息。运行 `docker compose up -d`，启动 PostgreSQL（5434）、Redis（16379）和 Nacos（8848）。
3. 按 [本地运行说明](docs/ops/本地运行说明.md) 初始化平台数据库与 Nacos 配置、准备 Dify 扩展镜像，并以 `dev` profile 启动后端。给 `service-lab` 注入直调运行时环境变量。
4. 在 `agent-training-web` 运行 `pnpm install` 和 `pnpm dev`。打开 `http://localhost:5173/agent/`。开发代理将 `/agent/api/**` 转发到网关（8080）。

## 自动回归

[GitHub Actions 工作流](.github/workflows/verify.yml) 配置了三组检查，覆盖拉取请求及 `dev`、`main` 的推送。

- 后端在临时 PostgreSQL 15 上回归任务发布、运行排队、提交与执行轨迹，用五个受限服务账号验证表授权。Maven `verify` 打包六个 Spring Boot 服务后，工作流启动 Gateway 和 User 的 JAR，通过网关验证注册、登录和权限，再用同一份 Gateway JAR 构建镜像。[数据库验证](scripts/database/README.md) · [发布包冒烟](scripts/runtime/README.md#发布包的网关和登录冒烟)
- 前端按已提交的锁文件安装依赖，依次执行 TypeScript 类型检查、画布和 SSE 用例、Vite 生产构建。
- Python 用例验证 Dify 流关闭、排队压测结果的逐请求核对、固定答卷评分的一致性统计。真实引擎的启动和验收条件见[运行时验证](scripts/runtime/README.md)。已有评分回放的样本和指标口径见[知识库问答评分复算](agent-training-backend/docs/verification/2026-11-18-knowledge-qa-calibration.md)。

发布候选可执行一堂会议纪要课。两名学生在同一任务版本完成六步并答对公开示例，后台用另一组输入回放交卷。使用变量排版的答卷通过全部四项检查，固定输出公开答案的答卷只通过“输出非空”。教师保留原卷、实际输出与评分原因，学生只能查看自己的评分摘要。[课堂复测命令](scripts/runtime/README.md#发布包课堂验收) · [六个发布包的本地验收记录](agent-training-backend/docs/verification/2026-11-18-classroom-release.json)

运行容量和查询性能的复测条件见[有界排队容量对照](agent-training-backend/docs/architecture/workflow-run-queue.md#实测条件与结果)和[教师统计查询对照](agent-training-backend/docs/verification/2026-11-16-teacher-statistics-query.md)。

## 仓库导航

| 位置 | 内容 |
| --- | --- |
| [前端](agent-training-web/README.md) | Vue 3、TypeScript、Vue Flow，教师端、学生端和管理端 |
| [后端](agent-training-backend/README.md) | Java 17、Spring Boot 3.2、Spring Cloud 2023，含网关、任务、实训、执行、用户和 Dify 管理 |
| [工作流架构](agent-training-backend/docs/architecture/workflow-architecture.md) | 工作流保存、标准演练门禁、Dify 执行、停止与审计 |
| [Dify 运行时](dify-snapshot-runtime/README.md) | Dify API 扩展镜像、配置和冒烟测试 |
| [文档索引](docs/README.md) | 开发、部署和联调入口 |

使用 Dify 及其他依赖时遵循各项目的许可证。
