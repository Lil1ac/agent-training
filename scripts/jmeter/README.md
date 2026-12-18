# 工作流并发验证

[测试计划](agent-training-classroom-run-chain.jmx)为每个测试账号登录、保存一份平台工作流，再并发发起试跑。每个线程对应一名学生。仅使用隔离环境和合成输入，账号、响应和 JTL 全部放在 `.cache` 下。

## 固定输入

1. 准备独立的测试网关、Lab、资源服务、Task、User、Execution 和依赖。Lab 开启排队，测试实例和 `lab_run_queue_control` 的执行位、等待位分别一致。
2. 教师导入并发布[离线练习](../../docs/examples/offline-workflow.json)。用隔离测试账号替换[示例 CSV](classroom-run-chain-data.example.csv)中的用户名、密码和任务 ID，保存成 `.cache/jmeter/students.private.csv`。文件采用 UTF-8，每行含一个完整的 `graph_data_json` 和一份 `inputs_json`。示例按 50 个测试账号准备。
3. 在仓库根目录执行下面的命令。按测试环境填写网关端口、并发账号数及预期执行位数。`execution_limit` 只用于对账，不能修改服务端预算。默认示例只做本地计算，不访问模型。

```powershell
$jmeter = Join-Path $env:JMETER_HOME 'bin/jmeter.bat'
$runDir = Join-Path '.cache/jmeter' (Get-Date -Format 'yyyyMMdd-HHmmss-fff')
New-Item -ItemType Directory $runDir | Out-Null
& $jmeter -n -t scripts/jmeter/agent-training-classroom-run-chain.jmx `
  -Jstudents=30 -Jport=18080 -Jexecution_limit=4 `
  '-Jtest_data_file=.cache/jmeter/students.private.csv' `
  "-Jsummary_output=$runDir/result.json" "-Jraw_response_dir=$runDir/responses.private" `
  -l "$runDir/run.jtl" -j "$runDir/run.log"
```

测试数据库是运行在本机 Docker 中的 `verification` 库且容器内可由 `postgres` 读取时，传入 `-Jpostgres_container=容器名` 启用对账。比较两档容量时保持输入、学生数和网关配置一致，在两组之间排空运行并核对新的预算。

## 结果口径

| 指标 | 口径 |
| --- | --- |
| 受理 P95 | JMeter 发出请求到收到第一个 `run_receipt`。 |
| 排队 P95 | 已观察到引擎启动的运行单，取 `dispatched_at - created_at`。排队超时另计人数。省略 `postgres_container` 时此指标为空。 |
| 引擎启动到达 P95 | JMeter 发出请求到收到 `workflow_started`，包含传输、排队、启动和 SSE 中继。 |
| 引擎执行 P95 | `workflow_finished.data.elapsed_time`。 |
| 成功完成 P95 | JMeter 发出请求到收到成功终态。 |
| 排队超时、成功 | 分别按 `run_queue_timeout` 和成功终态计数。提供测试库时同时对账持久化状态与成功审计。HTTP 错误和客户端读超时单列。 |
| 模型限流人数 | 仅当改用模型图时有意义。按运行事件里可见的限流错误计数，HTTP 429 单列。 |

分位数使用 nearest-rank。以 JSON 中的准备人数、提交人数和发出时间跨度确认本组负载是否有效。JMeter 退出码仅说明工具进程执行情况，报告和 JTL 还需检查样本终态及对账。

原始响应仅保存至本机测试目录，使用请求 ID 对应报告。报告应注明输入、执行位、账号数量、测试时间和失败样本。实验数据不能直接当作线上容量。

运行与停止接口见[实训联调路由](../../agent-training-backend/docs/architecture/lab-frontend-backend-map.md)。
