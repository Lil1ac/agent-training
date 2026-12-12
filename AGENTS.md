# AGENTS.md

本文件约定 AI 编码助手在本仓库中的工作方式。适用于整个仓库；子目录有专属规则时一并遵循。用户当前明确指令优先。

## 1. 协作与改动范围

- 始终用中文沟通，说明行为变化、原因和验证结果。
- 修改前查看当前分支、工作区差异和相关实现。保护已有未提交改动，不覆盖、回退或清理与本次任务无关的内容。
- 对目标明确的任务直接执行；只有缺失信息会影响结果或操作超出授权范围时才询问，已明确授权的事项不重复确认。
- 代码添加适当注释，重点解释业务约束、状态转换、资源释放和兼容原因，避免逐行复述。
- 下载优先保存到 D:\Codex\Downloads，缓存和临时文件也尽量放 D 盘；用户指定路径时按指定路径执行，不把临时产物混入源码。
- 完成后说明修改位置、实际执行的检查和未验证项。构建通过、隔离环境测试通过、本地页面验收和生产生效分别报告。

## 2. 项目与代码入口

Agent 学习平台是面向学员自主使用的在线实训系统。学员可随时选择练习、编辑并执行工作流，或参加公开测试。发布者（教师账号）配置任务、发布内容并查看自动评测结果。自由实验（experiment）和标准演练（standard）共用执行链路，标准演练额外施加步骤协议约束。

描述容量时注明负载来源。隔离压测的并发账号数只描述当次实验。线上容量以高峰期实际到达的运行请求、占位时长和启动延迟为依据。

- 前端：Vue 3、Vite 7、TypeScript、Pinia、Vue Router、Element Plus、Vue Flow、ECharts。
- 后端：Java 17、Spring Boot 3.2、Spring Cloud、Nacos、MyBatis-Plus、MapStruct-Plus。
- 数据与执行：PostgreSQL、Redis，以及 dify-snapshot-runtime/ 中的 Dify API 扩展。
- 依赖及版本以各模块 package.json、锁文件和 pom.xml 为准；架构事实以当前代码、配置和相关文档交叉核对。

| 位置 | 职责 |
| --- | --- |
| agent-training-web/src/views/、components/ | 页面、通用组件与工作流编辑器 |
| agent-training-web/src/api/、stores/、router/ | HTTP 客户端、状态与路由 |
| agent-training-web/src/utils/ | 图数据适配、SSE 解析等共用逻辑 |
| agent-training-web/src/style.css | 主题与组件样式变量 |
| agent-training-backend/agent-training-common/ | 公共类型、认证、异常和基础工具 |
| agent-training-backend/agent-training-api/ | 服务间 Feign 契约和平台 DTO |
| agent-training-backend/agent-training-infrastructure/ | Dify Console 与 Published SDK |
| agent-training-backend/agent-training-service/ | 各业务服务，见下表 |
| dify-snapshot-runtime/ | Dify 引擎私有接口及模型、知识库桥接 |
| scripts/、docs/ | 运行、迁移、验证脚本与专项文档 |

以下为本地默认端口，实际值以启动配置为准：

| 服务 | 端口 | 职责 |
| --- | --- | --- |
| service-gateway | 8080 | 显式路由、入口认证与转发 |
| service-task | 8081 | 教学任务、教师草稿和发布快照 |
| service-execution | 8083 | 执行轨迹、节点快照与统计 |
| service-lab | 8084 | 学生进度、步骤校验与运行编排 |
| service-user | 8086 | 用户、认证与操作审计 |
| service-dify-admin | 8088 | Dify 应用、平台模型配置及知识库管理 |

## 3. 分支与发布

- main：生产和演示分支，只放可汇报、可部署的代码，不直接开发。
- dev：日常开发分支，普通开发成果提交到这里。
- feature/*：较大功能的可选短期分支，完成后合入 dev。
- report-*：从 main 创建的部分汇报候选分支。

按用户授权范围提交、推送、合并和部署；修改代码本身不代表要求发布。提交前核对暂存范围，避免夹带其他工作。

1. dev 的全部改动均可汇报时，合入 main，验证后从 main 部署。
2. 仅部分可汇报时，从 main 创建 report-YYYY-MM-topic，只挑选本次应展示的提交，验证后合入 main。
3. 混合了可汇报与暂缓内容的提交，先拆分，或使用 cherry-pick -n 后整理出本次范围，再提交。
4. 未完成或留待后续汇报的功能，例如工具节点 MCP/plugin 集成，不随本次发布带入。

## 4. 必须保持的架构边界

### 服务、SDK 与认证

- 业务代码通过 Dify SDK 的 Client 调用能力，不直接使用 SDK 内部 Feign、Manager。Console 包为 com.dify.infra.console，Published 包为 com.dify.infra.app；引擎私有入口由 Lab 的 GraphSnapshotRunClient 负责。
- 跨服务调用在 agent-training-api 中定义契约与平台 DTO，不将 SDK 实现类型带入契约。各服务显式声明依赖，保持单向依赖，避免 common 或父 POM 扩散基础设施依赖。
- 内部 Feign 使用 FeignInnerConfig；Dify 的认证、重试和错误处理限定在 SDK 客户端中，不能污染内部客户端或形成登录刷新递归。
- 平台公开 API 由网关和业务服务校验访问令牌；用户和角色从验证后的 RequestIdentity 获取，不信任请求参数或未验证的 X-User-Id / X-User-Role。
- 服务间 /internal/** 使用服务令牌，不对外开放；普通用户令牌及 X-Inner-Action 不能替代内部认证。
- 查询、保存、运行、删除及知识库访问都要校验角色和资源归属。不能只靠前端隐藏按钮，也不能为兼容旧图放宽资源权限。
- 服务只读写自己拥有的表，跨服务读取通过内部 API。表归属见 scripts/database/ownership.json；迁移与授权使用维护账号，业务运行账号不承担 DDL。

### 教学状态与运行链路

1. 教师保存草稿不改变学生可见教学内容；显式发布生成或复用不可变任务发布快照。
2. Lab 按学生、任务、模式维护进度，完整图存入 student_workflow.graph_data（JSONB）。任务发布版本和标准演练协议共同约束进度，版本不兼容时需明确重置，历史执行轨迹保留。
3. LabWorkflowServiceImpl.prepareAndAdmit 统一准备有效图和输入；先校验引用资源，再由 WorkflowRunAdmissionService 在事务中保存有效图、校验进度并创建运行单。
4. 事务提交后分发。GraphSnapshotRunClient 深拷贝图并转换为 Dify DSL，通过私有接口交给 Dify Engine；LabWorkflowExecutionService 处理上游事件与结果。
5. Lab 持久化确定的终态与审计载荷，WorkflowRunAuditPublisher 向 service-execution 投递；Execution 保存轨迹和节点快照。

修改上述链路时遵守：

- 学生运行采用 Dify 引擎直调，不重新引入“分配应用池 → 同步草稿 → 执行”的旧路径。
- 普通工作流、聊天工作流及两种训练模式复用准备、执行和事件解析逻辑。前端共用 WorkflowEditor.vue 的 executeWorkflowRun 和 utils/difySSE.ts，避免各入口重复维护。
- 区分教学任务 ID、平台运行 ID、Dify 执行任务 ID 和平台轨迹 ID，不互相代用。
- 引擎终态无法确认时保留 UNKNOWN，不伪装成成功、失败或已停止，也不盲目重跑可能产生外部副作用的图。
- 运行中的停止请求被接受不代表执行已经停止；前端继续等待终态或查询运行单。排队取消按队列状态处理，不伪造引擎执行记录。
- PostgreSQL 有界排队按配置启用；代码默认值不代表当前环境已开启。变更时核对请求幂等、冻结输入、领取租约、等待/执行容量及审计补偿。
- 不将网络调用放进长数据库事务，不将 HTTP 连接额度当作引擎执行槽位。
- 模型配置和知识库以平台数据为主，Dify 负责运行副本及执行能力；“平台保存成功”“副本同步成功”“可运行/可检索”是不同状态。

## 5. 编码与界面约定

- Java 使用 UTF-8、LF、4 空格缩进；类名 PascalCase，方法和变量 camelCase，常量 UPPER_SNAKE_CASE。
- Entity / DTO 对象映射使用 MapStruct-Plus（@AutoMapper 或已有 Mapper），不新增 BeanUtils 或逐字段 setter 搬运代码；业务状态赋值按领域逻辑处理。
- 分页统一使用 PageResult<T>，字段为 items、total、page、pageSize。
- 日志使用 SLF4J，记录业务 ID、状态及必要异常上下文，不输出密码、完整 API Key、令牌或敏感凭据。
- 前端颜色、主题及已有通用尺寸使用 src/style.css 中的 CSS 变量，禁止在组件中硬编码颜色。优先复用 --think-*、--node-card-*、--node-type-*、--status-*、--context-*、--config-control-height 等变量；新增主题变量集中定义。
- 优先用留白、对齐、字号和分区表达信息层级。避免不必要的次要标签和描述，仅保留有助于操作、判断状态或理解风险的文字。
- 相邻配置控件、增删操作及错误提示保持一致；修改工作流图时同时考虑节点、连线、变量与保存状态。
- 修改接口、协议、数据库结构或配置时，同步更新相关 DTO、调用方、迁移脚本和专项文档。已有数据库使用增量迁移，不用重建库代替升级。

## 6. 本地命令与验证

以下命令均从仓库根目录执行，按任务选择，不要求每次全量运行。前端使用 pnpm，后端使用 JDK 17 和 Maven；前端现有测试脚本使用 Node.js 类型剥离能力，建议 Node.js 22.12+。

### 开发环境

~~~powershell
# PostgreSQL 5434、Redis 16379、Nacos 8848
docker compose up -d
.\scripts\init-nacos-config.ps1

# 前端默认地址：http://localhost:5173/agent/
pnpm --dir agent-training-web install
pnpm --dir agent-training-web dev
~~~

新环境数据库初始化、Nacos 配置及 Dify 扩展启动按[本地运行说明](docs/ops/本地运行说明.md)执行。Lab 需注入 DIFY_SNAPSHOT_RUNTIME_URL 和 DIFY_SNAPSHOT_RUNTIME_TOKEN；根目录 .env 不会被单独启动的 Maven 自动加载，需使用 scripts/run-with-env.ps1 或显式注入环境变量。

~~~powershell
# 安装仓库依赖，供单模块启动解析；此命令跳过测试
mvn -f agent-training-backend/pom.xml -DskipTests install

# 启动 Lab 示例；其他服务替换模块名，并另开终端
$env:SPRING_PROFILES_ACTIVE = 'dev'
mvn -f agent-training-backend/agent-training-service/service-lab/pom.xml spring-boot:run
~~~

### 按改动选择检查

~~~powershell
# 前端打包；只执行 Vite build，不代表完整类型检查或页面验收
pnpm --dir agent-training-web build

# 图状态或运行逻辑改动时执行对应回归
pnpm --dir agent-training-web test:graph
pnpm --dir agent-training-web test:runtime

# 后端定向测试：将 service-lab 替换为本次涉及的模块
mvn -f agent-training-backend/pom.xml -pl agent-training-service/service-lab -am test

# 涉及多个模块的集成或发布验证
mvn -f agent-training-backend/pom.xml clean install
~~~

- 文档修改检查路径、链接、命令和内容一致性，无须因此启动全部服务。
- 逻辑修改运行相关回归测试；需要真实 PostgreSQL、Dify、模型或插件的测试，按专项文档在隔离环境准备依赖，明确报告跳过项。
- 界面修改在可用的本地环境检查真实页面和关键交互；构建不能代替视觉及交互验收。
- 运行链路改动按影响覆盖普通/聊天、实验/标准及停止、断连、审计等相关场景；使用[运行时验证脚本](scripts/runtime/README.md)和[Dify 冒烟测试说明](dify-snapshot-runtime/README.md)。

## 7. 路由与排查

浏览器使用 /agent/api/**，网关移除 /agent 后转发，下游 Controller 使用 /api/**。主要业务前缀包括 task、lab、models、app、knowledge、executions、execution-trace、auth、users；教师和管理员管理入口按显式路由配置。新增路由时核对网关 application.yml、环境覆盖配置与权限规则。

| 现象 | 优先检查 |
| --- | --- |
| 404 / 503 | 请求路径、网关路由、Nacos 服务名与实例注册 |
| 401 / 403 | 访问/服务令牌类型、JWT 配置、角色与资源归属；再按 Console、Published 或引擎私有接口检查对应凭据 |
| SSE 无事件或提前结束 | 代理缓冲、网关/Lab 时限、上游日志、运行单状态 |
| workflow_running / runtime_busy | 学生互斥、引擎容量和排队配置；预检只供提示，实际运行入口决定准入 |
| 平台保存后仍不可用 | 模型/知识库同步与索引状态，以及实际运行端配置 |

## 8. 按需阅读

| 修改内容 | 文档 |
| --- | --- |
| 文档导航与领域术语 | [文档索引](docs/README.md)、[CONTEXT.md](CONTEXT.md) |
| 后端与依赖边界 | [开发手册](agent-training-backend/docs/DEVELOPER_GUIDE.md)、[架构原则](agent-training-backend/docs/architecture/ARCH_PRINCIPLES.md)、[ADR](docs/adr/) |
| 工作流与标准演练 | [保存与执行](agent-training-backend/docs/architecture/workflow-architecture.md)、[步骤协议](agent-training-backend/docs/architecture/standard-training.md) |
| 任务发布与进度版本 | [任务发布快照](agent-training-backend/docs/architecture/task-publication.md) |
| 幂等、审计与停止 | [运行可靠性](agent-training-backend/docs/architecture/workflow-run-reliability.md)、[停止与容量](agent-training-backend/docs/architecture/workflow-stop-capacity.md) |
| 排队与运行指标 | [有界排队](agent-training-backend/docs/architecture/workflow-run-queue.md)、[可观测性](agent-training-backend/docs/architecture/workflow-run-observability.md) |
| Dify、模型与知识库 | [运行时说明](dify-snapshot-runtime/README.md)、[知识库设计](docs/student-dataset-knowledge-design.md) |
| 数据库权限与迁移 | [服务账号隔离](scripts/database/README.md) |
| 本地联调与部署 | [本地运行](docs/ops/本地运行说明.md)、[实训自测](docs/guides/实训功能前端入口与测试说明.md)、[生产部署](docs/ops/生产环境部署说明.md) |

本文件保留稳定的工作规则和架构边界；详细设计、故障复现和某次验收结果放在对应专项文档，避免把历史环境状态写成永久规则。
