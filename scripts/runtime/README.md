# 本地运行链路验证

运行 `python scripts/runtime/run_audit/verify_audit.py` 可复现消费者写库后退出、死信重放及积压恢复。参见[审计恢复报告](../../agent-training-backend/docs/verification/2026-11-18-rabbitmq-audit/README.md)。

验证真实百炼账号能承接的工作流流量时，先查询目标空间及模型的请求数和 token 限额，保留接口返回的两个计量周期。在隔离 Lab 用测试账号登录、保存工作流并按选定并发量发起运行。分别记录请求发出速率、执行位占用、启动延迟和供应商限流次数。持续流量与同时发起的突发请求分别报告。[百炼账号限额接口](https://help.aliyun.com/zh/model-studio/list-quotas) · [工作流突发压测](../jmeter/README.md)

## 交卷站内信验收

`python scripts/runtime/evaluation_slots/verify_notices.py` 在随机命名的 Compose 项目内检查交卷回执、自动评测、异常通知、运行审计和重投去重。测试中会暂时停止本轮 RabbitMQ，验证隐藏用例仍能执行。Dify 使用带并行用例入口的 `agent-training/dify-eval-cases:local` 镜像，模型响应和题目配置来自隔离夹具；Lab、Execution、User、PostgreSQL 和 RabbitMQ 均实际运行。

先打包四个服务。加 `--browser` 可用 Chrome 打开真实师生通知，此选项需要前端生产构建、Chrome 以及 Node 可解析的 Playwright。测试只绑定随机回环端口，并在结束时清理本轮容器。

## 隐藏评测与试跑混合负载

在仓库根目录依次执行以下命令。脚本启动双 Lab、PostgreSQL 15、Redis 及真实 Dify 引擎，使用固定延时的隔离 HTTP 模型，无需供应商凭据。Task 发布快照和审计回执由测试夹具提供。

```powershell
mvn -f agent-training-backend/pom.xml -pl agent-training-service/service-lab -am package
docker build -t agent-training/dify-eval-slots:local dify-snapshot-runtime
python -u scripts/runtime/evaluation_slots/run.py
```

每次使用随机 Compose 项目和独立数据库。对同一批成功运行重放正式交卷，比较单独试跑、1、2、4 个评测槽位，并注入执行前后进程退出。只复现故障时加 `--faults-only`。默认使用 8 份答卷，`--larger-burst` 单独使用 32 份答卷、每档 128 次试跑，延长集中判题窗口。每轮结果保存在启动时打印的目录，`measurements.json` 含逐请求试跑耗时、逐用例耗时与答卷统计，`faults.json` 记录中断恢复结果。测试完毕自动移除本轮容器和卷。[调度与指标](../../agent-training-backend/docs/architecture/standard-training.md#隐藏用例的集群槽位)

跨版本对照使用 `--compare-cases`。设置 `EVAL_BENCH_LAB_JAR`、`EVAL_BENCH_SCHEMA` 为待测版本 JAR 和 schema.sql 的绝对路径，并用 `AUDIT_DIFY_IMAGE` 指定配套 Dify 镜像。先运行下面第一条命令保留串行版本的冻结答卷，切换三个变量后再运行第二条。将示例目录替换为首轮实际打印的路径。

```powershell
python -B -u scripts/runtime/evaluation_slots/run.py --compare-cases
python -B -u scripts/runtime/evaluation_slots/run.py --compare-cases --replay-from .cache/evalslots首轮目录
```

两版本分别运行隔离环境，使用同一批 32 个已成功运行的工作流和相同运行 ID。单份答卷在 1、2、4 槽分别跑两轮；32 份集中提交的每档附带 128 次定速试跑，并有仅试跑对照。另验证同一学员在隐藏用例执行途中试跑，以及四份已入队的答卷争用四个空位。档内的领取记录、模型实际调用次数、每次试跑的时间和终态用于核对峰值与并行效果。只复核 32 份、2 槽这一档时，在带 `--replay-from` 的命令末尾加 `--confirm-two`。

分批并发交卷用同一快照，加 `--pair-waves` 替换 `--confirm-two`。32 名学生每 4 秒同时交 2 份，持续每秒 2 次试跑。先测 2、4 个固定评测位，再用相同引擎和账号单独发 128 次试跑作为对照。附加 `--control-first` 可将顺序反转为仅试跑、4 槽、2 槽。`measurements.json` 的 `answer_timings` 按答卷保存提交、首例启动和最终判完的数据库时间戳，可据此算个人等待分位数。`trial-control.json` 保存仅试跑档的逐请求结果。

## 发布包的网关和登录冒烟

在仓库根目录运行以下命令。需要 JDK 17、本机 Docker 和已缓存的 `postgres:15`。首次可用 `docker pull postgres:15` 准备镜像。

```powershell
mvn -f agent-training-backend/pom.xml -pl agent-training-service/service-user,agent-training-service/service-gateway -am verify
python -B scripts/runtime/verify_release_smoke.py
```

脚本从 User 启动包读取 schema，创建一次性 PostgreSQL，使用随机密钥和回环端口启动两个发布 JAR。请求经过 Gateway 包内的正式路由，服务发现用本地地址。检查健康状态、学生注册、登录、查看本人资料，以及未登录和角色不符时的 HTTP 状态。此冒烟中的 User 使用临时库的维护账号，生产的五个服务账号另在[数据库隔离回归](../database/README.md#隔离回归)中验证。需要验收其他构建目录时传入 `--backend <后端目录>`。

<a id="发布包课堂验收"></a>

## 发布包实训验收

用同一次构建的六个服务 JAR、Dify 1.11.2 和原生模板沙箱，验证会议纪要练习的发布、提交和自动评测。脚本为本轮创建两个数据库、Redis、Dify 工作区和测试账号。平台的五个业务服务启用 `prod,db-isolated`，网关和 Feign 经回环地址发现本轮服务。发布者使用隔离库中初始化的教师账号，发布者与学员的访问令牌均由正式登录接口签发。

从仓库根目录执行。需要 Python 3.10+、JDK 17、Maven 和可运行 Linux 容器的本机 Docker。首次先准备 Python 依赖及 Docker 镜像，本机已有对应版本时可直接使用。

```powershell
python -m pip install httpx==0.28.1 PyYAML==6.0.3
foreach ($image in @('langgenius/dify-api:1.11.2', 'langgenius/dify-sandbox:0.2.12', 'postgres:15', 'redis:7', 'nginx:latest')) {
    docker pull $image
}
mvn -B -ntp -f agent-training-backend/pom.xml verify
python -B -X utf8 scripts/runtime/verify_classroom_release.py
```

已有候选包时可传 `--backend <后端目录>`，目录结构与 Maven 工程一致。Dify 扩展从当前源码构建。Dify API、沙箱和存储运行在专用内部网络，通过绑定宿主回环地址的代理接收引擎请求。此项验收使用模板节点和确定性判分规则。

脚本通过网关发布同一版任务，让两名独立学生逐步搭图、试跑并交卷。第一份答卷根据输入排版，第二份在可自由填写的模板里写入固定的公开答案。两份都应正确输出公开示例。Lab 后台分别回放另一组隐藏输入，验收要求第一份通过四项规则，第二份只通过输出非空检查，并核对教师看到的实际纪要和逐项原因。学生端只看到评分摘要。第一名学生修改试跑、重置进度后，脚本还会再次读取教师保留的原卷与评分。

清理完成后，标准输出写入本轮聚合结果、实际启动的六个 JAR 的 SHA-256 和 Dify 扩展镜像 ID。GitHub Actions 的手动 `Verify` 工作流可勾选 `classroom_release`，在同一批通过后端检查的 JAR 上执行这项验收。

## 真实 Dify 运行链路

这组脚本复用本机 Dify 工作区，另建 PostgreSQL 测试容器和 Task / Lab / Execution 进程。适用于本仓库当前 Windows + Docker Desktop 开发环境。故障注入只连接名称为 `agent-run-verification-*` 的一次性数据库。

设置 `AGENT_VERIFICATION_FULL_STACK=true` 时，还启动 User、DifyAdmin 和真实网关，用于身份、资源归属、保存和统计联调。`AGENT_VERIFICATION_CACHE` 和 `AGENT_VERIFICATION_PORT_OFFSET` 可指定独立状态目录及端口偏移，避免多个会话互相停止服务；同一轮的所有命令必须使用相同环境变量。

前置条件：Python `httpx`、Java 17、Maven、Docker；现有 `docker-api-1`、`docker_default`、`docker_ssrf_proxy_network`、Redis 16379 可用；Dify 已配置工作区和私有接口令牌。运行脚本的终端需要有 Docker 访问权限。原生测试使用代码沙箱，不需要 LLM 密钥。

## 准备

从根目录执行。脚本使用各模块最新 `target/classes`，从已有 Boot jar 提取第三方依赖；不要在依赖版本不一致时复用旧 jar。首次构建需执行 `mvn package -DskipTests`；本次没有新增 Java 依赖，已有服务的 jar 被运行进程锁定时可仅更新 classes：

```powershell
mvn -f agent-training-backend/pom.xml -o -pl agent-training-service/service-task,agent-training-service/service-lab,agent-training-service/service-execution -am test -DskipTests
docker build -t agent-training/dify-run-verification:1.11.2 ./dify-snapshot-runtime
python scripts/runtime/local_environment.py prepare
python scripts/runtime/local_environment.py schema
python scripts/runtime/local_environment.py engine 64
```

`prepare` 创建随机名称的 tmpfs PostgreSQL，自动等待数据库启动。`engine 64` 克隆原 API 的网络、工作区环境和存储挂载，关闭入口数据库迁移，在 15001 启动独立 API：1 个 gevent worker、64 个 HTTP 连接、4 个执行槽位。不会替换原 API。工作区的原生运行、测试会话和测试文件会保留。

## 故障验证

```powershell
python scripts/runtime/local_environment.py proxy
python scripts/runtime/local_environment.py start
python scripts/runtime/local_environment.py engine-smoke
python scripts/runtime/local_environment.py verify --functional-only --output .cache/runtime-verification/functional.json
```

Task / Execution / Lab 分别监听回环地址 18081 / 18083 / 18084，禁用 Nacos 注册，使用测试数据库和专用随机 JWT 密钥。客户端携带签名的学生访问令牌，服务间 Feign 使用短期服务令牌；仅发送学生头会被拒绝。本脚本不测 JWT 网关性能。代理在 15002 转发至 15001，可暂缓首个事件或在首个事件转发前断开。

`verify` 校验真实审计写入失败后的补偿、迟到指针、并发重复提交、标准演练图版本提交、停止确认和两种断流窗口。审计约束故障在 `finally` 中解除。脚本断言失败时仍保存 JSON，并标记 `passed: false`；错误输出不能当作通过证据。

## 身份、连线保存和统计联调

以下示例使用另一套端口（网关 28080、Dify 25001），从空状态目录开始。先构建六个服务的 classes 和所需 Boot jar。知识库验证使用现有工作区的知识库 API Key，通过 `DIFY_API_KNOWLEDGE_API_KEY` 环境变量提供，或在本地 `.env` 中配置 `DIFY_KNOWLEDGE_API_KEY`；不要把密钥写入命令历史或测试报告。

```powershell
$env:AGENT_VERIFICATION_CACHE = '.cache/access-verification'
$env:AGENT_VERIFICATION_PORT_OFFSET = '10000'
$env:AGENT_VERIFICATION_FULL_STACK = 'true'
python scripts/runtime/local_environment.py prepare
python scripts/runtime/local_environment.py schema
python scripts/runtime/local_environment.py engine 64
python scripts/runtime/local_environment.py start
python scripts/runtime/local_environment.py engine-smoke
python scripts/runtime/verify_access_and_persistence.py
python scripts/runtime/verify_access_and_persistence.py knowledge-boundaries

# 在同一个隔离环境继续故障测试，只需重启 Lab 使其读取代理地址。
python scripts/runtime/local_environment.py proxy
python scripts/runtime/local_environment.py restart lab
python scripts/runtime/local_environment.py verify --functional-only --output .cache/access-verification/functional.json
```

`verify_access_and_persistence.py` 经过真实网关注册学生，再仅在专用库里准备教师角色。它验证角色注入、伪造身份头、刷新令牌、内部接口、跨用户工作流/轨迹/知识库访问，以及未授权图在入场前被拒绝。连线测试保持节点不变，保存后执行时省略 `graph`，强制使用数据库中的图；真实 Dify 输出应由 `before` 切换为 `after`。

统计测试包含草稿、已删除任务的历史、逻辑删除轨迹、运行中和未知终态，并在午夜及日期窗口边界放入样本。1、7、31 日每个日期桶与 PostgreSQL 独立聚合逐项比较，总量始终为累计口径。`knowledge-boundaries` 补测 40 字符名称、超长拒绝和不同学生同名；该命令复用上一次生成的 `fixtures.json`。

运行会创建少量真实 Dify 测试知识库。重跑完整脚本之前，先执行 `cleanup-datasets`，以免覆盖旧的清理清单。测试结果不含令牌；含签名密钥的 `state.json` 和浏览器登录存储文件只能保留在 Git 忽略目录。

2026-11-11 的本轮结果见本地文件 `2026-11-11-access-persistence.json`和本地文件 `2026-11-11-access-runtime-functional.json`。页面验证实际删除、新建连线并保存刷新，截图位于 `output/playwright/access-verification/`。该轮知识库结果对应当时已启动的同步实现；另一会话正在开发的异步同步改造应单独验证，不能沿用此通过结论。

## 直连容量基线及对照

故障测试结束后，容量测量切回直连，不经过故障代理。

```powershell
python scripts/runtime/local_environment.py stop
python scripts/runtime/local_environment.py direct
python scripts/runtime/local_environment.py start
python scripts/runtime/local_environment.py verify --capacity-only --output .cache/runtime-verification/capacity64.json

# 同一负载下对比 10 连接配置；只移除自己的验证 API。
python scripts/runtime/local_environment.py stop
python scripts/runtime/local_environment.py remove-engine
python scripts/runtime/local_environment.py engine 10
python scripts/runtime/local_environment.py start
python scripts/runtime/local_environment.py verify --capacity-only --output .cache/runtime-verification/capacity10.json
```

每组为 1、2、4、8、16 人各三轮，共 93 次请求。代码节点等待 1.5 秒，每次使用不同学生和输入。脚本验证每个成功结果、审计快照数量、积压清零以及进程活动峰值。不要同时进行构建、其他压测或模型负载；记录环境中的其他负载和波动。

容量接口是受私有令牌保护的 `/internal/agent-training/v1/engine/capacity`。`verify_run_chain.py` 也可单独运行，但须提供 `DIFY_SNAPSHOT_RUNTIME_TOKEN`、与隔离服务一致的 `JWT_SECRET`、测试库容器名和所需地址。测试客户端从环境读取密钥，不写入结果 JSON。`local_environment.py` 将隔离 JWT 密钥保存在被 Git 忽略的状态文件中，清理环境时随状态文件删除。

## Java 回归与清理

针对本次变更的数据库测试使用独立 schema，执行后删除该 schema。以下示例从脚本创建的状态文件读取测试数据库信息：

```powershell
$verification = Get-Content .cache/runtime-verification/state.json -Raw | ConvertFrom-Json
$env:LAB_RUN_TEST_JDBC_URL = 'jdbc:postgresql://127.0.0.1:' + $verification.pg_port + '/verification'
$env:LAB_RUN_TEST_DB_PASSWORD = $verification.pg_password
$env:MODEL_REGISTRY_TEST_JDBC_URL = $env:LAB_RUN_TEST_JDBC_URL
$env:MODEL_REGISTRY_TEST_DB_PASSWORD = $verification.pg_password
mvn -f agent-training-backend/pom.xml -o -pl agent-training-service/service-lab,agent-training-service/service-execution -am test '-Dtest=WorkflowRunPostgresTest,LabWorkflowExecutionServiceTest,ExecutionTracePostgresTest,ExecutionServiceImplTest,LabControllerTest,LabWorkflowServiceImplTest,StudentTaskProgressServiceImplTest,StudentTaskProgressConverterTest' '-Dsurefire.failIfNoSpecifiedTests=false'

python scripts/runtime/local_environment.py cleanup
```

清理前核验运行已结束。`cleanup` 校验进程命令行和测试容器名称后，只关闭本工具创建的实例、代理及 tmpfs 数据库，删除包含随机数据库密码的状态文件。保留 `.cache/runtime-verification/` 中的日志和测量结果，便于复盘；不清空工作区共享 Redis，不删除原 Dify 数据。

完整权限联调还需先清理登记的测试知识库，再移除本轮隔离环境：

```powershell
python scripts/runtime/verify_access_and_persistence.py cleanup-datasets
python scripts/runtime/local_environment.py cleanup
```

模型注册的 6 项 PostgreSQL 测试读取 `MODEL_REGISTRY_TEST_*`，运行单/审计的 9 项读取 `LAB_RUN_TEST_*`；只设置后者会跳过前者。浏览器测试结束后另外关闭本轮浏览器和前端进程，并删除本轮的私有登录存储文件。

## 架构收敛回归

`verify_architecture_refinement.py` 在已启动的隔离 Task、Lab、Execution、User、Gateway 和真实 Dify 上验证教学协议内容版本、三种运行入口及操作审计。不需要知识库数据或 Dify 管理服务；禁止将状态文件改成日常数据库地址。

```powershell
$env:AGENT_VERIFICATION_CACHE = '.cache/architecture-refinement'
$env:AGENT_VERIFICATION_PORT_OFFSET = '20000'
python scripts/runtime/verify_architecture_refinement.py

cd agent-training-web
node --experimental-strip-types --test tests/taskStore.test.ts tests/workflowRuntime.test.ts
```

协议用例验证同一 `v1` 标签、相同步骤数量下的内容变化会阻断保存、校验、步骤完成、执行和提交；重置后须重新完成步骤再运行提交，旧图与历史审计不会在拒绝请求时被覆盖。聊天用例经过普通流式、聊天流式、阻塞三入口，验证真实 Dify 会话递增及环境变量覆盖。操作审计用例仅携带有效 Bearer 令牌直连 Task，检查 User 的审计记录包含正确操作者。

脚本输出 `architecture-results.json`，并在忽略目录写入供浏览器验证的短期 `browser-session.json`；后者含测试令牌，验证后应删除，不能复制到报告目录。本轮依赖检查使用 Maven 生成的实际 classpath，未从旧 Boot jar 提取依赖来判断精简结果。验收结果见本地文件 `2026-11-12-architecture-refinement.json`。

实验数据与停止语义见[停止确认与容量基线](../../agent-training-backend/docs/architecture/workflow-stop-capacity.md)。

## 第 3 项：双 Lab PostgreSQL 有界队列

与其他验证错开运行，尤其不要在采集 `pg_stat_database` 时并行执行同一库的 JUnit 建表测试。本轮采用偏移 2000 的端口，所有平台数据只写一次性 PostgreSQL；Dify 复用本地真实工作区。

```powershell
$env:AGENT_VERIFICATION_CACHE = '.cache/queue-verification'
$env:AGENT_VERIFICATION_PORT_OFFSET = '2000'
$env:AGENT_VERIFICATION_LAB_PEER = 'true'
python scripts/runtime/local_environment.py prepare
python scripts/runtime/local_environment.py schema
python scripts/runtime/local_environment.py engine 64
# 先编译 task、lab、execution 及依赖，准备对应可执行 JAR，或提供已解压的依赖缓存。
python scripts/runtime/local_environment.py start
python scripts/runtime/verify_run_queue.py --state .cache/queue-verification/state.json --mode direct --output .cache/queue-verification/direct.json
```

队列对照前，在该 **隔离 state.json** 的 `overrides` 对象中设置 `WORKFLOW_RUN_QUEUE_ENABLED` 为字符串 `true`，然后只重启测试 Lab 和 Lab peer。`--mode` 只是测试预期，不会代替服务切换开关。

```powershell
python scripts/runtime/local_environment.py restart lab
python scripts/runtime/local_environment.py restart lab-peer
python scripts/runtime/verify_run_queue.py --state .cache/queue-verification/state.json --mode queued --output .cache/queue-verification/queued.json
# 只跑跨实例幂等、取消、断流、图版本、停止、标准提交：
python scripts/runtime/verify_run_queue.py --state .cache/queue-verification/state.json --mode queued --functional-only --output .cache/queue-verification/queue-functional.json
```

每种模式为 8 / 16 人各 3 轮、72 次请求。按请求 ID 逐条核对 SSE 回执、输出、运行单和审计轨迹。只有引擎启动前明确返回 `runtime_busy` 的请求计入容量拒绝。脚本全部断言通过后，报告标记 `passed: true`。`--lab` / `--peer` 可覆盖端口，默认为 `20084` / `20085`。双实例共享预算行。功能测试会修改自己的测试草稿。

不启动服务也可以运行对账回归，验证批次汇总一致时仍能识别回执与轨迹错配。

```powershell
python -B -m unittest discover -s scripts/runtime -p test_verify_run_queue.py -v
```

如果日常进程占用 `target/*.jar` 导致 Maven repackage 无法改名，使用 `mvn ... test-compile`，并将 `AGENT_VERIFICATION_LIB_CACHE` 指向同版本已解压的依赖目录（包含 `libs-task`、`libs-lab`、`libs-execution`）。项目 classes 仍取当前编译产物，不要为打包而重启日常服务，也不能用旧依赖缓存验证新增加的依赖。

本轮真实 PG 回归命令（先设置前文 `LAB_RUN_TEST_*`，不要漏掉而跳过数据库测试）：

```powershell
mvn -f agent-training-backend/pom.xml -o -pl agent-training-service/service-lab -am test '-Dtest=WorkflowRunQueuePostgresTest,WorkflowRunPostgresTest,LabWorkflowExecutionServiceTest,LabControllerTest,LabWorkflowServiceImplTest,LabRunPreparationTest' '-Dsurefire.failIfNoSpecifiedTests=false'
python scripts/runtime/local_environment.py cleanup
```

结果和迁移启用步骤见[有界排队设计与实测](../../agent-training-backend/docs/architecture/workflow-run-queue.md)。

### 日常本地队列与页面验收

日常环境于 2026-11-12 完成增量迁移并启用排队；备份、独立产物、页面结果和原有数据对账见本地验收记录《本地队列接入验收》。当前 5173 使用固定 Vite preview 产物；不要把隔离环境的 `schema` 或 `cleanup` 命令指向日常库，也不要删除当前服务依赖的 `.cache/queue-activation`。

`playwright/verify_code_editor.js` 是本轮新增的页面回归片段。在专用测试账号已打开该验收任务工作台、且代码节点“运行 10 秒（队列验收）”可见时执行；它连续两次打开逻辑面板并断言没有 CodeMirror 控制台错误，不创建或运行流程：

```powershell
$editorCheck = Get-Content scripts/runtime/playwright/verify_code_editor.js -Raw -Encoding utf8
playwright-cli -s=queue-local run-code $editorCheck
```

如果通过 Python 调用 CLI 保存中文证据，使用 `subprocess.run(..., stdout=subprocess.PIPE)` 并直接写入输出字节，避免经终端默认编码重新转码。账号密码和登录快照仅放忽略目录，不能复制到公共验收 JSON。

## 工作流可观测性与真实模型对照

日常本地环境的管理概览可直接查看运行指标，独立管理快照在 `127.0.0.1:8184` 启用并要求管理员访问令牌。页面和权限验收见本地验收记录《管理后台运行指标验收》。以下命令适用于另建的隔离环境，脚本使用该环境的专用 JWT 配置验证管理端点。

验证使用本地真实 Dify 工作区中已配置的模型。脚本发送合成提示词，每轮对照调用 4 次模型，`--smoke` 只调用 1 次短模型，可用供应商和模型由参数指定。实验对照与快照字段见[可观测性报告](../../agent-training-backend/docs/architecture/workflow-run-observability.md)。

先构建当前 Task、Lab、Execution 和依赖。日常进程占用 JAR 时可将后端源码复制到工作区内独立目录，在该目录打包，并用 `AGENT_VERIFICATION_BACKEND` 指向该目录。隔离环境会使用对应的 schema 和编译产物。本轮沿用 Dify `agent-training/dify-local-knowledge:20261112-v2`，可按实际镜像标签设置 `AGENT_VERIFICATION_ENGINE_IMAGE`。

```powershell
$env:AGENT_VERIFICATION_CACHE = '.cache/run-observability'
$env:AGENT_VERIFICATION_PORT_OFFSET = '4000'
$env:AGENT_VERIFICATION_LAB_PEER = 'true'
$env:AGENT_VERIFICATION_FULL_STACK = 'false'
$env:AGENT_VERIFICATION_LAB_MANAGEMENT = 'true'
$env:AGENT_VERIFICATION_ENGINE_IMAGE = 'agent-training/dify-local-knowledge:20261112-v2'
python scripts/runtime/local_environment.py prepare
python scripts/runtime/local_environment.py schema
python scripts/runtime/local_environment.py engine 64
```

在生成的隔离 `state.json` 的 `overrides` 中将 `WORKFLOW_RUN_QUEUE_ENABLED` 设为字符串 `true`，并按需配置 `WORKFLOW_RUN_QUEUE_MAX_WAITING` 和 `WORKFLOW_RUN_QUEUE_MAX_ACTIVE`。本轮使用默认 32 和 4。Lab 业务端口为 22084、22085，管理端口为 22184、22185。

```powershell
python scripts/runtime/local_environment.py start
python scripts/runtime/verify_run_observability.py `
  --state .cache/run-observability/state.json `
  --lab http://127.0.0.1:22084 --peer http://127.0.0.1:22085 `
  --management http://127.0.0.1:22184 `
  --provider langgenius/tongyi/tongyi --model qwen-flash --rounds 2 `
  --output .cache/run-observability/results.json
```

脚本保存分阶段耗时和汇总快照，逐条核对输出、运行单和审计。对照结束后，在隔离库临时拒绝该测试任务的审计写入，检查积压可见和补投恢复。对照结束后再跑 Java 定向回归，以免额外数据库活动影响计时。在回归前按上文配置 `LAB_RUN_TEST_JDBC_URL` 和 `LAB_RUN_TEST_DB_PASSWORD`。

```powershell
# 如果使用独立构建目录，将 -f 指向该目录下的 pom.xml。
mvn -f agent-training-backend/pom.xml -o -pl agent-training-service/service-lab -am test '-Dtest=WorkflowRunQueuePostgresTest,WorkflowRunPostgresTest,LabWorkflowExecutionServiceTest' '-Dsurefire.failIfNoSpecifiedTests=false'
python scripts/runtime/local_environment.py cleanup
```

清理通过本轮 `state.json` 核对进程和容器归属，保留日志和结果。 本地文件 `2026-11-12-run-observability.json`

## 任务发布版本验收

`verify_task_publication.py` 在独立全栈验证环境检查教师保存/发布隔离、两模式版本门禁、重置后真实 Dify 执行、历史审计版本及内部历史快照权限。设置 `AGENT_VERIFICATION_CACHE`（默认 `.cache/task-publication`）和 `AGENT_VERIFICATION_PORT_OFFSET`（默认 `30000`），读取对应的忽略目录 `state.json`；完成后清理其中的浏览器身份文件。

## 会议纪要任务配置

使用独立全栈验证环境，默认缓存目录 `.cache/training-task-builder`、端口偏移 `31000`。启动网关、Task、User、Lab、Execution 和 Dify 后运行下列命令。Python 需要 `httpx` 和 `PyYAML`。

```powershell
python scripts/runtime/verify_training_task_config.py
```

脚本从示例 DSL 和教学配方生成任务配置，核对内置示例，检查预览不写入、无效配置被拒绝、教师微调并发布、学生逐步完成六项操作，再通过真实 Dify 执行、核对纪要输出并提交。随后用教师接口检查交卷的图、输入、输出和节点轨迹，并对比学生试跑和重置前后的详情。

运行链路和架构验收夹具改用 Task 的真实发布入口，不能再直接插入 `PUBLISHED` 行代替发布；如 Task 端口不是 Lab 端口减 3，请显式设置 `AGENT_VERIFICATION_TASK_URL`。现有数据库启用新代码前，按[任务发布迁移说明](../../agent-training-backend/docs/architecture/task-publication.md)执行三个服务的迁移。

`local_acceptance.py prepare` 新建验收任务也走真实发布入口，需要通过 `AGENT_ACCEPTANCE_TEACHER_TOKEN` 提供教师或管理员访问令牌；已有验收任务的 `verify` 不需要此配置。令牌不要写入脚本或提交到仓库。
