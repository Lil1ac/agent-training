# Agent 学习平台

学员在画布上搭建工作流，边运行边检查节点输出。发布者可以把练习组成公开测试，用隐藏用例评测学员提交的工作流。平台保存交卷时的任务版本和运行记录，方便双方核对当次结果。

## 从练习到公开测试

| 使用场景 | 操作 | 进一步了解 |
| --- | --- | --- |
| 练习工作流 | 在学习区选择自由实验，或按标准演练的步骤搭建、试跑和提交。 | [实训操作指南](docs/guides/实训功能前端入口与测试说明.md) |
| 发布测试 | 教师在「测试管理」选择已发布且配置了通用判题的任务，设置每题满分并发布。 | [任务发布快照](agent-training-backend/docs/architecture/task-publication.md) |
| 参加测试 | 登录后进入「公开测试」，点击「参加测试」获取参与编号。每题可反复试跑，只能正式提交一次。 | [前端入口](agent-training-web/README.md) |
| 查看结果 | 从通知铃铛查看交卷回执和评测结果。公开榜显示前 50 名，已核分的参与者还可查看本人名次。 | [计分和并列排名](agent-training-backend/docs/architecture/exam-leaderboard.md) |

例如，一题满分 30 分，两个隐藏用例通过一个，得 15 分。若评测发生异常，该题暂缓计分。发布者可以查看答卷和判题证据，其他参与者只能在榜单上看到参与编号、总分和已核分题数。

## 工作流如何运行

学生提交的图和输入由 `service-lab` 转为本次运行的请求。Lab 通过内网把请求交给扩展后的 Dify API。Dify 原生 Workflow / Chatflow 生成器直接执行图，SSE 事件经 Lab 和网关返回前端。平台另外保存执行轨迹和节点快照，用于教学审计。

直调模式在 Dify 请求上下文中构造临时的 App 与 Workflow 配置，使用指定工作区的模型、知识库、插件和沙箱。配置方法见 [Dify 运行时](dify-snapshot-runtime/README.md)。

- **试跑**由 Lab 控制准入。PostgreSQL 有界队列默认关闭，开启后可限制等待人数、并发执行数和最长等待时间。[运行排队](agent-training-backend/docs/architecture/workflow-run-queue.md)
- **评测**由 Lab 从 PostgreSQL 领取。多个实例共享评测并发上限，通用评测和知识问答可并行执行同一答卷的多个用例，汇总时保留用例顺序。[隐藏用例调度](agent-training-backend/docs/architecture/standard-training.md#隐藏用例的集群槽位)
- **通知与审计**分别投递。Lab 通过 RabbitMQ 把交卷和评测通知发给 User。运行审计由 Execution 落库，代码默认使用 Feign，加载仓库环境模板后使用 RabbitMQ。[投递与故障恢复](agent-training-backend/docs/architecture/workflow-run-reliability.md)

## 本地启动

1. 准备 JDK 17、Maven、Docker Compose、Node.js 22.12+ 和 pnpm。教师端 AI 生成任务还需要给 Task 服务配置 Python 3.10+。
2. 首次启动时，将根目录的 [.env.example](.env.example) 复制为 `.env`，填写数据库连接信息和 RabbitMQ 的独立账号、密码。运行 `docker compose up -d`，启动 PostgreSQL（5434）、Redis（16379）、Nacos（8848）和 RabbitMQ（5672）。
3. 按 [本地运行说明](docs/ops/本地运行说明.md) 初始化平台数据库与 Nacos 配置、准备 Dify 扩展镜像，并以 `dev` profile 启动后端。Maven 单独启动时需显式加载环境变量。
4. 在 `agent-training-web` 运行 `pnpm install` 和 `pnpm dev`。打开 `http://localhost:5173/agent/`。开发代理将 `/agent/api/**` 转发到网关（8080）。

已有数据库请先核对[增量迁移顺序](docs/ops/本地运行说明.md#已有数据库升级)。本机配置、浏览器会话、数据库备份和原始压测记录请保存在仓库外或已忽略的目录中。提交前按[隐私检查清单](docs/README.md#提交前的隐私检查)核对暂存内容。

## 自动回归

[GitHub Actions 工作流](.github/workflows/verify.yml) 配置了三组检查，覆盖拉取请求及 `dev`、`main` 的推送。

- 后端在临时 PostgreSQL 15 上回归任务发布、运行排队、提交与执行轨迹，用五个受限服务账号验证表授权。Maven `verify` 打包六个 Spring Boot 服务后，工作流启动 Gateway 和 User 的 JAR，通过网关验证注册、登录和权限，再用同一份 Gateway JAR 构建镜像。[数据库验证](scripts/database/README.md) · [发布包冒烟](scripts/runtime/README.md#发布包的网关和登录冒烟)
- 前端按已提交的锁文件安装依赖，依次执行 TypeScript 类型检查、画布和 SSE 用例、Vite 生产构建。
- Python 用例验证 Dify 流关闭、排队压测结果的逐请求核对、固定答卷评分的一致性统计。真实引擎的启动和验收条件见[运行时验证](scripts/runtime/README.md)。已有评分回放的样本和指标口径见[知识库问答评分复算](agent-training-backend/docs/verification/2026-11-18-knowledge-qa-calibration.md)。

## 验证记录与适用范围

会议纪要练习覆盖了从搭建工作流到提交和自动评测的完整流程。两名测试学员对同一版本的公开示例都给出了正确输出。后台换一组输入回放后，按输入生成纪要的答卷通过全部四项检查，固定输出示例答案的答卷仅通过“输出非空”。发布者可以核对原卷、实际输出与评分原因，学员可以查看本人的评分摘要。[实训复测命令](scripts/runtime/README.md#发布包实训验收) · [六个发布包的本地验收记录](agent-training-backend/docs/verification/2026-11-18-classroom-release.json)

以下压测使用隔离环境，账号数仅代表当次负载。评估线上运行容量时，统计高峰期每秒新发起的工作流、每次占用执行位的时长，以及从点击运行到收到启动事件的延迟。[Dify 容量配置](dify-snapshot-runtime/README.md#运行容量) · [工作流突发压测](agent-training-backend/docs/architecture/workflow-run-queue.md#实测条件与结果)

参加公开测试、查询排名和查看任务统计各有独立接口，分别测量请求吞吐和延迟。[参加与查榜压测](agent-training-backend/docs/verification/2026-11-19-public-tests.md) · [任务统计查询对照](agent-training-backend/docs/verification/2026-11-16-teacher-statistics-query.md)

## 仓库导航

| 位置 | 内容 |
| --- | --- |
| [前端](agent-training-web/README.md) | Vue 3、TypeScript、Vue Flow，教师端、学生端和管理端 |
| [后端](agent-training-backend/README.md) | Java 17、Spring Boot 3.2、Spring Cloud 2023，含网关、任务、实训、执行、用户和 Dify 管理 |
| [工作流架构](agent-training-backend/docs/architecture/workflow-architecture.md) | 工作流保存、标准演练门禁、Dify 执行、停止与审计 |
| [Dify 运行时](dify-snapshot-runtime/README.md) | Dify API 扩展镜像、配置和冒烟测试 |
| [文档索引](docs/README.md) | 开发、部署和联调入口 |

使用 Dify 及其他依赖时遵循各项目的许可证。
