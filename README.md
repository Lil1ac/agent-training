# Agent 学习平台

学员在画布上搭建工作流，边运行边检查节点输出。发布者可以把练习组成公开测试，用隐藏用例评测学员提交的工作流。平台保存交卷时的任务版本和运行记录，方便双方核对当次结果。

## 运行截图

本地课堂验收使用测试账号和会议纪要示例题。 点击图片可查看原图。

| 试运行 | 节点回放 | 隐藏用例 |
| :---: | :---: | :---: |
| [![修改会议主题后重新运行，检查右侧纪要是否采用了新主题。](assets/screenshots/workflow.png)](assets/screenshots/workflow.png) | [![从交卷记录逐步核对输入、模板转换结果和节点耗时。](assets/screenshots/trace.png)](assets/screenshots/trace.png) | [![另一份答卷写死了示例内容。换一组输入后，评分页列出了缺失的主题、决议和待办。](assets/screenshots/grading.png)](assets/screenshots/grading.png) |

## 从练习到公开测试

| 使用场景 | 操作 | 进一步了解 |
| --- | --- | --- |
| 练习工作流 | 在学习区选择自由实验，或按标准演练的步骤搭建、试跑和提交。 | [实训操作指南](docs/guides/实训功能前端入口与测试说明.md) |
| 发布测试 | 教师在「测试管理」选择已发布且配置了通用判题的任务，设置每题满分并发布。 | [任务发布快照](agent-training-backend/docs/architecture/task-publication.md) |
| 参加测试 | 登录后进入「公开测试」，点击「参加测试」获取参与编号。每题可反复试跑，只能正式提交一次。 | [前端入口](agent-training-web/README.md) |
| 查看结果 | 从通知铃铛查看交卷回执和评测结果。公开榜显示前 50 名，已核分的参与者还可查看本人名次。 | [计分和并列排名](agent-training-backend/docs/architecture/exam-leaderboard.md) |

例如，一题满分 30 分，两个隐藏用例通过一个，得 15 分。若评测发生异常，该题暂缓计分。发布者可以查看答卷和判题证据，其他参与者只能在榜单上看到参与编号、总分和已核分题数。

## 工作流如何运行

平台使用[自研工作流引擎](docs/adr/ADR-003-independent-workflow.md)。Java 编译条件分支、循环、数组迭代、工具、HTTP 和 Agent 等节点。Lab 冻结输入并按依赖调度，节点输出持久化后可复用。外部请求结果无法确认时，运行单进入 `UNKNOWN`，避免重复执行。

文件、图片和知识库的保存位置、回填与混合检索设置见[部署指南](docs/ops/文件存储与混合检索.md)。可直接导入[附件摘录](docs/examples/attachment-workflow.json)，用一个本地文件验证权限和正文提取。

教师可以直接导入[三轮学习计划](docs/examples/offline-workflow.json)并发布。在自由实验输入 `搜索,评估` 和每轮分钟数 `35`，系统返回整理后的主题、总时长 105 分钟和分段练习建议。该图离线即可运行。需要模型或向量检索时，由资源服务连接模型接口，资料来自平台数据库。可继续导入[结构化练习计划](docs/examples/structured-workflow.json)，组合分类、字段提取、数值表达式、列表和单轮回答。含模型的示例默认使用华东师大 `ecnu-plus`，只需在根目录 `.env` 配置 `ECNU_API_KEY` 并按[校方模型接入](docs/ops/本地运行说明.md#华东师大模型)启动资源服务。其他模型请在导入前调整名称。要检查六类优先节点的配合，可导入[练习时长复核](docs/examples/independent-workflow.json)，按[说明](docs/adr/ADR-003-independent-workflow.md#运行约束)登记教学端点。学员填写 13 分钟和 9 轮时，循环和 Agent 调用的计算器都应给出 117 分钟。改为 11 轮后，系统会请学员修改输入，跳过 HTTP 和 Agent。

| 练习 | 可以检查什么 | 运行条件 |
| --- | --- | --- |
| [记住练习主题](docs/examples/chat-workflow.json) | 先告诉助手主题是木星，下一轮追问。新建对话后检查上下文隔离 | 平台对话模型 |
| [双语言计算](docs/examples/code-workflow.json) | Python 把每轮 25 分钟换算为总用时，JavaScript 输出“三轮共 75 分钟” | [代码执行服务](workflow-runner/README.md) |
| [查询课程目录](docs/examples/mcp-workflow.json) | Tool 先按“天文”查到第一章，Agent 再按章节查到“行星” | 对话模型、[示例 MCP 服务](docs/ops/本地运行说明.md#接入第三方工具) |
| [研学预约助手](docs/examples/visit-workflow.json) | 读[活动卡](docs/examples/visit-card.txt)，用 Python 提取资料、查课程目录，再根据对话历史回答。修订活动卡后重开会话 | 对话模型、Python 和示例 MCP。Word 还需文档解析服务 |
| [按问题查找课程资料](docs/examples/hybrid-retrieval-workflow.json) | 选择你的资料集，先试全文检索，再在节点切到混合检索，核对命中的原文和分段 | 全文无需模型。混合检索需要高质量索引和向量模型，重排单独开启 |
| [文档提取](docs/examples/document-workflow.json) | 上传 PDF、Word 或图片，核对文字层与 OCR，修订后读取新正文 | [文档执行服务](workflow-runner/README.md)。TXT 和 Markdown 可直接上传 |

[节点能力与限制](docs/adr/ADR-004-native-node-coverage.md) · [会话、执行服务与工具](docs/adr/ADR-005-native-chat-sandbox-tools-documents.md) · [验收记录](docs/verification/workflow-platform.md)

- **过程评测**可检查 Agent 实际调用的工具、顺序、参数和预算。先执行规则，过程达标后才向模型请求语义评分。[计算器练习](docs/examples/agent-trajectory.task.json) · [配置与实验记录](docs/verification/agent-runtime/README.md)
- **增量试跑**允许沿用本人先前成功运行中未改变的上游结果。普通运行重新计算，标准演练交卷要求完整成功。[复用条件与模型用量](docs/adr/ADR-007-agent-evaluation-and-replay.md)
- **模型配额**由资源服务通过 Redis 和 Lua 统一管理。同一凭据下按模型为交互请求预留并发，可配置分钟请求数、令牌和费用上限。[额度设置](docs/ops/本地运行说明.md#共享模型额度) · [旧版切换](docs/ops/生产环境部署说明.md#模型额度切换)
- **试跑**由 Lab 控制准入。PostgreSQL 有界队列默认关闭，开启后可限制等待人数、并发执行数和最长等待时间。[运行排队](agent-training-backend/docs/architecture/workflow-run-queue.md)
- **原卷补评**适用于通用判题和知识库问答。若语义评分超时，教师可以重评已保存的作答，学员图无需重新执行。[补评与重跑的边界](agent-training-backend/docs/architecture/standard-training.md#评分超时后的原卷补评)
- **评测**由 Lab 从 PostgreSQL 领取。多个实例共享评测并发上限，通用评测和知识问答可并行执行同一答卷的多个用例，汇总时保留用例顺序。[隐藏用例调度](agent-training-backend/docs/architecture/standard-training.md#隐藏用例的集群槽位)
- **通知与审计**分别投递。Lab 通过 RabbitMQ 把交卷和评测通知发给 User。运行审计由 Execution 落库，代码默认使用 Feign，加载仓库环境模板后使用 RabbitMQ。[投递与故障恢复](agent-training-backend/docs/architecture/workflow-run-reliability.md)

## 本地启动

1. 准备 JDK 17、Maven、Docker Compose、Node.js 22.12+ 和 pnpm。教师端 AI 生成任务还需要给 Task 服务配置 Python 3.10+。
2. 首次启动时，将根目录的 [.env.example](.env.example) 复制为 `.env`，填写数据库连接信息和 RabbitMQ 的独立账号、密码。运行 `docker compose up -d`，启动 PostgreSQL（5434）、Redis（16379）、Nacos（8848）和 RabbitMQ（5672）。
3. 按 [本地运行说明](docs/ops/本地运行说明.md) 初始化平台数据库与 Nacos 配置，以 `dev` profile 启动后端。Maven 单独启动时需显式加载环境变量。
4. 在 `agent-training-web` 运行 `pnpm install` 和 `pnpm dev`。打开 `http://localhost:5173/agent/`。开发代理将 `/agent/api/**` 转发到网关（8080）。

使用独立的开发库，按[平台建库说明](docs/ops/本地运行说明.md#新建平台数据库)初始化。切换分支时请保留其他环境的数据和配置。本机配置、浏览器会话、数据库备份和原始压测记录请保存在仓库外或已忽略的目录中。提交前按[隐私检查清单](docs/README.md#提交前的隐私检查)核对暂存内容。

## 自动回归

[GitHub Actions 工作流](.github/workflows/verify.yml) 配置了三组检查，覆盖拉取请求及 `dev`、`main` 的推送。

- 后端在临时 PostgreSQL 15 上回归任务发布、运行排队、提交与执行轨迹，用五个受限服务账号验证表授权。Maven `verify` 打包六个 Spring Boot 服务后，工作流启动 Gateway 和 User 的 JAR，通过网关验证注册、登录和权限，再用同一份 Gateway JAR 构建镜像。独立运行验收先用空模型目录检查离线练习，再用本机模拟端点检查工作流、评分、资料和审计。[数据库验证](scripts/database/README.md) · [发布包冒烟](scripts/runtime/README.md#发布包的网关和登录冒烟)
- 前端按已提交的锁文件安装依赖，依次执行 TypeScript 类型检查、画布和 SSE 用例、Vite 生产构建。
- Python 用例验证隔离执行协议、服务凭据分离、排队压测结果的逐请求核对、固定答卷评分的一致性统计。真实引擎的启动和验收条件见[运行时验证](scripts/runtime/README.md)。已有评分回放的样本和指标口径见[知识库问答评分复算](agent-training-backend/docs/verification/2026-11-18-knowledge-qa-calibration.md)。

## 验证记录与适用范围

会议纪要练习覆盖了从搭建工作流到提交和自动评测的完整流程。两名测试学员对同一版本的公开示例都给出了正确输出。后台换一组输入回放后，按输入生成纪要的答卷通过全部四项检查，固定输出示例答案的答卷仅通过“输出非空”。发布者可以核对原卷、实际输出与评分原因，学员可以查看本人的评分摘要。[实训复测命令](scripts/runtime/README.md#发布包实训验收) · [发布包验收结果](docs/verification/workflow-platform.md)

[Agent 实验](docs/verification/agent-runtime/README.md)记录了修改提示词后的模型调用、进程恢复和并行执行的隔离对照，以及用华师大模型完成的合成作答评分。报告分别列出误放、误拒、无法判定和需要人工复核的部分。

[排队与容量验证](agent-training-backend/docs/architecture/workflow-run-queue.md)使用隔离环境，账号数仅代表当次负载。评估线上容量时，应统计高峰期每秒新发起的工作流、每次占用执行位的时长，以及从点击运行到收到启动事件的延迟。

参加公开测试、查询排名和查看任务统计各有独立接口，分别测量请求吞吐和延迟。[参加与查榜压测](agent-training-backend/docs/verification/2026-11-19-public-tests.md) · [任务统计查询对照](agent-training-backend/docs/verification/2026-11-16-teacher-statistics-query.md)

## 仓库导航

| 位置 | 内容 |
| --- | --- |
| [前端](agent-training-web/README.md) | Vue 3、TypeScript、Vue Flow，教师端、学生端和管理端 |
| [后端](agent-training-backend/README.md) | Java 17、Spring Boot 3.2、Spring Cloud 2023，含网关、任务、实训、执行、用户和资源服务 |
| [工作流架构](agent-training-backend/docs/architecture/workflow-architecture.md) | 工作流保存、标准演练门禁、执行、停止与审计 |
| [隔离执行服务](workflow-runner/README.md) | 按需启用 Python、JavaScript 和文档解析，临时容器执行 |
| [文档索引](docs/README.md) | 开发、部署和联调入口 |
