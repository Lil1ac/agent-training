# 本地运行链路验证

## 平台工作流

默认构建使用六个 JAR、本机 Docker 的 `postgres:15` 和 `redis:7`。事先准备 Python 3.10+、httpx 和 PyYAML。脚本使用临时空库、随机回环端口和合成账号，不读取日常工作区模型密钥。

```powershell
mvn -f agent-training-backend/pom.xml clean verify
python -B -X utf8 scripts/runtime/verify_independent_workflow.py --offline
python -B -X utf8 scripts/runtime/verify_independent_workflow.py
```

如果只验收数据库直读路径，可在下列三个入口加 `--postgres-bin`，指定本机 PostgreSQL 工具目录。目录需包含 `initdb`、`postgres`、`pg_ctl` 和 `psql`。脚本在仓库的 `.cache` 下新建临时实例，使用随机端口和口令，按同一份服务授权清单建表授权，退出时停止并清理。该模式不访问已有数据库，不覆盖 Redis 缓存与榜单。选用脚本执行或二进制文档解析时仍需 Docker。

```powershell
$pgBin = 'D:\PostgreSQL\16\bin'  # 替换为本机工具目录
python -B -X utf8 scripts/runtime/verify_independent_workflow.py --postgres-bin $pgBin
python -B -X utf8 scripts/runtime/verify_native_extensions.py --postgres-bin $pgBin --tools-only
# verify_ecnu_workflow.py 也可加同一选项，真实推理仍须显式指定 --live
```

`--offline` 不注入模型配置或 HTTP 端点，也不启动这些端点。检查模型和教学端点目录为空，验证未配置脚本与 MCP 时拒绝调用、文档仅接收文本，再验证离线练习、标准演练、规则评分、文本资料和账户隔离。已有本机镜像与依赖时可完全在本机执行。

省略 `--offline` 时额外启用合成端点，验证教师发布、学生试跑、隐藏用例、错误引用、分支跳过、调用重放、分类提取、数值表达式、列表、自由实验三轮问答、标准演练六轮问答与四轮窗口、跨模式和重置后的续写拒绝、过期父消息、跨账号拒绝、新会话隔离、全文与向量索引、段落顺序、停用段落、资料权限和证据复用。模型、向量与练习 HTTP 端点由本机程序模拟。

附加浏览器检查需要本机 Chrome 和 Node 能解析的 Playwright。先构建前端，浏览器只从本地读取静态资源，API 走同一组真实网关和业务服务。用本轮的临时登录态导入并发布四份练习，检查学员页面十次运行结果，含聊天面板追问、刷新后从运行记录续写和新建会话。组合图还会核对 Agent 的决策与工具顺序，在历史记录中切换到第九轮，并下载 Markdown 报告检查主题和答案。两种浏览器验收都会在教师端打开会议纪要示例，前后切换演练步骤，检查变量与模板的显示时机。加上 `--offline` 时只发布无模型练习，验证两次试跑。

```powershell
pnpm --dir agent-training-web build
python -B -X utf8 scripts/runtime/verify_independent_workflow.py --browser
```

本机同时启动六个 JAR、容器和浏览器遇到系统内存不足时，可仅在验收终端设置 `TRAINING_VERIFY_COMPACT=1`，为测试 JVM 降低初始堆、线程和连接池的空闲占用。此选项只影响本地发布包验收，不能用来推算生产容量。

多份前端构建共用一个工作区时，可把完整的 `agent-training-web/dist` 复制到 `.cache/resource-web-YYYYMMDD-HHmmss`，再把 `TRAINING_UI_SNAPSHOT` 设置成该目录名，例如 `resource-web-20261215-151824`。未设置时直接使用 `dist`。仅用于本机合成课程的浏览器验收。

### 私有桶、向量和临时附件

按上方流程准备 JAR、浏览器、Redis 及 Python 环境。脚本创建一次性 PostgreSQL 15 + pgvector 和 SeaweedFS S3，使用真实数据库、对象读写与合成向量及重排。所有容器只发布本机回环端口，测试后清理。以下两个镜像须事先拉取。

```powershell
docker pull pgvector/pgvector:0.8.1-pg15@sha256:94aee7e88f98125114657cab98e28c5dfa8dd517a6bf83fd98b503439f1e3de6
docker pull chrislusf/seaweedfs@sha256:ac75168c58bd25cb9a01ae7e41647373c53a20894ed5696f3aa2d17f12a29e6f
python -B -X utf8 scripts/runtime/verify_resource_workflow.py --browser
python -B -X utf8 scripts/runtime/verify_search_indexes.py
```

本机同时启动六个服务内存不足时，可仅在验收终端设置 `$env:TRAINING_VERIFY_COMPACT = "1"` 缩小测试 JVM。该变量只影响脚本启动的临时服务。

第一条 Python 命令验收同一运行请求的重放、临时附件到期及跨账号访问，还会在浏览器中导入附件和检索示例，从资料集切到参数页，选择策略并运行。第二条独立运行，无需 JAR、浏览器和对象桶。它先收紧数据库账号权限，再安装 pgvector，核对维护脚本可重复应用、向量权限缺失及未知函数均会被发现。

索引脚本在 4 个库中各生成 1024 条合成分段，总计 4096 条。默认组保留优化器选择，诊断组仅在事务内调高显式排序代价，核对 HNSW 路径。每组比较相同问题、同一授权库中前 10 项和精确排序结果的交集，并用 `EXPLAIN ANALYZE` 报告实际使用的索引。只用于检查执行逻辑，不能推断线上容量。

可按[原生扩展](#原生扩展)准备本地文档解析镜像，追加 `--documents $env:RUNNER_DOCUMENT_IMAGE` 验证图片归档、OCR、附件重放。未传此参数时只验证文本。对照语料和模拟向量固定在 `resource_storage_fixture.py`，只验证算法与引用的一致性，不衡量线上模型准确率。升级和恢复见[操作手册](../../docs/ops/文件存储与混合检索.md)。

### 华东师大模型

先按[本地说明](../../docs/ops/本地运行说明.md#华东师大模型)准备 `ECNU_API_KEY`。仅以下显式入口加载本项目的校方设置，向校方发送合成数据，可能消耗额度。普通回归、浏览器验收和持续集成都不应添加 `--live`。

```powershell
python -B -X utf8 scripts/runtime/verify_ecnu_workflow.py --live
```

如只需检查新重排协议，运行 `python -B -X utf8 scripts/runtime/verify_ecnu_workflow.py --live --rerank-only`。仅用全文召回两条合成资料，向重排模型发起一次请求并核对原运行单重放。

默认脚本启动独立测试平台，在私有资料集中建立高质量索引，核对语义检索返回的文档和段落。再发布聊天练习并连续提问两轮，核对答案、回执重放和轨迹。可改为执行 `python -B -X utf8 scripts/runtime/verify_ecnu_workflow.py --live --visit`，用研学活动卡的三次有效问答替换基础对话。该模式另需按[原生扩展](#原生扩展)准备 Python 和文档容器、环境变量 `RUNNER_DOCUMENT_IMAGE` 与官方 MCP SDK。

校方令牌只交给资源服务，直接请求固定 HTTPS 地址，不经测试代理。结果只报告通过的业务断言和包摘要，不记录密钥、原始对话或校方账单。此入口不统计实际推理次数。需要逐条核对重放期间的请求时使用回环验收。

### 其他本机模型

使用本机真实模型时，需另外启动兼容服务，端口和模型名替换为已加载的值。

```powershell
python -B -X utf8 scripts/runtime/verify_independent_model.py --model qwen2.5:0.5b --port 11434 --structured --combined --count-calls
```

该命令只连接 `127.0.0.1`，不安装模型。校验一轮问答和两道 Agent 算术题，每道题要求两轮决策且只调用一次计算器。`--structured` 另行发布结构化练习，校验三种输入的分支和计算结果，每次都以同一请求重放。`--combined` 会启动一个临时的教学 HTTP 服务，它仅回传算式。模型按工具协议选择计算器，脚本核对两组逐轮累计结果以及超出轮数时的分支。两种选项可独立使用。模型需要能按协议输出 JSON。

`--count-calls` 在本机的随机回环端口记录请求路径，只将合成的聊天请求体转交给指定端口的 `/v1/chat/completions`，不转发认证头、不跟随重定向。用不需要密钥的独立本机测试服务。该模式分别检查首次运行与同一请求重放。三个选项全开时，普通问答和两道计算题共 5 次请求，结构化练习 5 次，组合图 4 次。8 个原请求分别重放，预期不增加模型或教学端点请求。模型按样本协议执行才能通过，测试不代表模型准确率。省略计数选项时平台直接连接模型，报告里未测量的模型请求数为 `null`。[验证范围](../../docs/verification/workflow-platform.md)

## 原生扩展

[架构与限制](../../docs/adr/ADR-005-native-chat-sandbox-tools-documents.md) · [镜像和独立服务](../../workflow-runner/README.md) · [验证记录](../../docs/verification/workflow-platform.md)

先用默认 Maven 构建六个服务，并按照隔离执行服务说明拉取固定版本的脚本镜像、构建文档镜像。为 Python 验收环境准备 httpx、PyYAML 和 Pillow。以下命令自行启动执行服务、课程目录与全新平台，使用回环地址与独立令牌。文档样本需要本机安装 Arial 或 DejaVu Sans 字体。

```powershell
$parser = docker image inspect training-documents:local --format '{{.Id}}'
python -B -X utf8 scripts/runtime/verify_native_extensions.py --documents $parser
python -B -X utf8 scripts/runtime/verify_native_extensions.py --documents $parser --sdk --browser
```

- 默认用带认证的本机协议端点，检查会话初始化、通知、工具调用、释放与原单重放。加 `--sdk` 换成[课程目录示例](course_catalog.py)提供的官方 MCP Python SDK 服务，需要另装 `mcp==1.30.0`。两种方式都走真实 HTTP。该脚本内模型使用合成回复。
- 在首个脚本已完成、结果尚未到达 Lab 时发送停止请求，检查下游脚本没有启动。故意触发语法、入口、运行和输出错误，检查失败提示和轨迹记录。
- `--tools-only` 单独验收 MCP，要求脚本能力列表为空，不启动执行服务。可与 `--sdk`、`--browser` 和 `--postgres-bin` 组合使用，不可与 `--documents` 同时使用。浏览器只发布并试跑工具练习。
- 默认验收脚本与 MCP。启用 `--documents` 时增加检查文字与扫描页混合 PDF、Word 表格、PNG、JPEG、损坏文件、修订、原文保留、文档提取、检索和跨账号拒绝。
- `--browser` 使用已打包的前端与 Chrome，发布并试跑脚本和 MCP，检查脚本行号、切换节点与撤销，核对工具别名、第三方提示、Agent 的 `ecnu-plus` 选择和参数上限。启用文档时额外检查混合 PDF 的页码和识别来源、最新修订内容，导入文档练习，新建资料集、上传 Word、选择和读取正文。最后导入研学助手，上传文本活动卡，刷新后继续对话，核对地点、组名和推荐章节。浏览器验收只用本次生成的短期登录态。
- 启用文档时还会以 Word 活动卡运行[组合练习](../../docs/ops/本地运行说明.md#一次串起四种能力)。修改正文后旧会话必须在脚本、工具和模型调用前被拒绝。
- 用 `--browser` 时，可在本机单独设置 `TRAINING_UI_PREVIEW=1`，将合成练习的局部页面保留在已忽略的 `.cache/native-preview/`。默认不生成截图。
- 按[本机示例](../../docs/ops/本地运行说明.md#接入第三方工具)可手动体验已登记的 MCP 服务。演示用 HTTP 端点不需要上传真实资料。

要用本机真实模型验证多轮对话和第三方工具，另行启动兼容模型服务。按本机地址替换端口和名称。该命令无需文档和脚本容器。

```powershell
python -B -X utf8 scripts/runtime/verify_independent_model.py --model qwen2.5:0.5b --port 11434 --structured --combined --chat --mcp --sdk --count-calls
```

`--chat` 和 `--mcp` 都会启用逐次计数。相对前面的 14 次基础推理，聊天再发 4 次，两个课程查询各发 2 次，共 22 次，重放 14 份请求。第三轮用恢复接口返回的会话头续写，第四次请求改用新会话。通过角色和消息摘要检查新对话未向模型发送此前的问答。课程查询还核对每次 Tool 与 Agent 的实际入参。脚本拒绝模型重复请求工具、跳过工具或未按约定输出 JSON 的答案。工具服务可用 `--mcp` 的默认端点或 `--mcp --sdk` 启动官方 SDK。短样本只证明本次调用结果。

用真实模型一起验证文档、脚本、课程工具和多轮聊天时，预先按执行服务说明准备本地镜像，然后执行以下命令。相较上面一次运行，组合练习增加 3 次推理及 3 份重放。单份合成活动卡只解析一次。该命令自行生成 Word 测试样本。

```powershell
$env:RUNNER_DOCUMENT_IMAGE = docker image inspect training-documents:local --format '{{.Id}}'
python -B -X utf8 scripts/runtime/verify_independent_model.py --model qwen2.5:0.5b --port 11434 --structured --combined --chat --mcp --sdk --visit --count-calls
```


## 双实例运行链路

`local_environment.py` 使用本轮构建的六个服务包，另启一个 Lab 实例。启动 PostgreSQL、Redis 和只监听回环的模型与延迟 HTTP 端点。测试库及运行账号都在本轮创建。日志和结果默认写到根目录 `.cache/workflow-verification-随机值`，结束后只回收本轮服务和容器。可用 `--backend` 指向具有相同目录结构的其他构建。

```powershell
python -B -X utf8 scripts/runtime/local_environment.py chain access queue metrics publication architecture authoring
python -B -X utf8 scripts/runtime/local_environment.py load
python -B -X utf8 scripts/runtime/local_environment.py --direct chain load
```

| 参数 | 验收内容 |
| --- | --- |
| `chain` | 幂等、重复订阅、审计重试、标准演练交卷、停止和断流 |
| `access` | 登录身份、角色、资源隔离、图保存与重载 |
| `queue` | 两个 Lab 共同领取、等待取消、图版本与提交指针 |
| `metrics` | 运行中继时序、共享指标和待投递审计恢复 |
| `publication` | 任务发布、不可变版本和进度约束 |
| `architecture` | 步骤变化后的写入拦截、会话恢复和操作审计 |
| `authoring` | 使用平台任务包发布、检查协议和配置 |
| `load` | 两个入口并发受理，按请求 ID 核对运行单、执行结果和审计 |
| `--direct` | 关闭等待队列，容量已满时必须在创建运行单前返回 `runtime_busy`。不能与 `queue` 或 `metrics` 一起使用 |

`load` 默认运行 8、16 个合成账号各三轮。测试任务调用本地延迟服务，测量的是这个配置的准入和排队过程。需要从真实网关发起一批离线练习时，见 [JMeter 说明](../jmeter/README.md)。

## 审计故障与通知

下列脚本以独立的 Docker Compose 项目运行。先构建可执行包，并确保本机有 `postgres:15`、`redis:7`、`rabbitmq:4.1-management` 和 `eclipse-temurin:17-jre-alpine`。构建下面的测试镜像时需要 Python 依赖源。检查通知页面时另需已构建的前端、Chrome 和 Playwright。

```powershell
docker build -t agent-training/runtime-probes:20261215 scripts/runtime/run_audit
python -B -X utf8 scripts/runtime/run_audit/verify_audit.py
python -B -X utf8 scripts/runtime/evaluation_slots/verify_notices.py --browser
```

审计脚本模拟消息投递与确认中断，核对模型调用、轨迹唯一性、节点快照及审计补偿。通知脚本检查站内信去重、读取权限和学生页面。模型和教学数据使用本轮测试替身。不要把临时配置或原始日志复制到部署环境。

## 隐藏评测与试跑混合负载

先准备上一节的镜像和服务包。两个 Lab 使用同一份评测预算。执行测试前确认 `.cache` 有足够空间，执行结束后保留报告及必要日志供复核。

```powershell
python -B -X utf8 scripts/runtime/evaluation_slots/run.py --faults-only
python -B -X utf8 scripts/runtime/evaluation_slots/run.py
```

第一条命令验证准备阶段的恢复以及执行结果未知时禁止重发。第二条还生成固定答卷，观测评测位占用与同时试跑的完成情况。测量时注明测试账号数、评测预算和模拟调用时长。评分超时与原卷补评另见[评分事务测试](../../docs/adr/ADR-002-workflow-engine.md#原卷补评)。

## 发布包的网关和登录冒烟

在仓库根目录运行以下命令。需要 JDK 17、本机 Docker 和已缓存的 `postgres:15`。首次可用 `docker pull postgres:15` 准备镜像。

```powershell
mvn -f agent-training-backend/pom.xml -pl agent-training-service/service-user,agent-training-service/service-gateway -am verify
python -B scripts/runtime/verify_release_smoke.py
```

脚本从 User 启动包读取 schema，创建一次性 PostgreSQL，使用随机密钥和回环端口启动两个发布 JAR。请求经过 Gateway 包内的正式路由，服务发现用本地地址。检查健康状态、学生注册、登录、查看本人资料，以及未登录和角色不符时的 HTTP 状态。此冒烟中的 User 使用临时库的维护账号，生产的五个服务账号另在[数据库隔离回归](../database/README.md#隔离回归)中验证。需要验收其他构建目录时传入 `--backend <后端目录>`。

## 发布包实训验收

```powershell
mvn -B -ntp -f agent-training-backend/pom.xml verify
python -B -X utf8 scripts/runtime/verify_classroom_release.py
```

使用同一次构建的六个 JAR、PostgreSQL 和 Redis，经过网关导入会议纪要任务包、发布、逐步保存、运行和交卷。两名合成学生分别提交按输入生成结果的图和写死公开样例的图。两份答卷都能通过公开样例，隐藏用例应识别出固定答案。脚本核对交卷证据、评分结果和包摘要。第一节工作流验收也会运行这套基础检查。

同目录下的 `test_*.py` 可用 `python -B -m unittest discover -s scripts/runtime -p "test_*.py"` 执行。部分测试需要本机 Git Bash、Java、Docker 或可用的数据库工具，具体以测试输出为准。
