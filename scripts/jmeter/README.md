# Dify 工作流并发压测

压测先通过网关登录并保存工作流，再让独立测试账号同时发起运行，用于测量突发负载下的排队和启动耗时。并发请求数由 `-Jstudents` 指定。准备账号不足或重复时，运行线程会跳过请求。下例复现历史的 30 个并发请求对照。[JMeter 测试计划](agent-training-classroom-run-chain.jmx)

## 复现 30 个并发请求的对照

1. 按 [隔离运行说明](../runtime/README.md) 准备测试网关、Lab 和独立 PostgreSQL。导入同一份已发布任务及其工作流，使用同一模型和输入。可用「角色型 Agent」的已发布参考图及 `qwen-flash`，输入 `{"topic":"校园图书馆的借阅建议"}`。
2. 准备 30 名测试学生，按 [示例 CSV](classroom-run-chain-data.example.csv) 的表头填写数据。`graph_data_json` 是完整学生图，`inputs_json` 是运行入参。将示例密码和任务 ID 替换为本次测试值。测试账号文件放到 `.cache`，新建 UTF-8 文件时传 `-Jdata_encoding=UTF-8`。仓库旧示例使用 GB2312。
3. 第一组在测试环境开启排队，执行 `python scripts/runtime/local_environment.py engine 64 4`，Dify 使用单 API worker。Lab 的 `WORKFLOW_RUN_QUEUE_MAX_ACTIVE` 与隔离库 `lab_run_queue_control.max_active` 也设为 4。等待上限使用 32 条、60 秒。核对实际容量后执行脚本。
4. 第一组运行和审计完成后，停止测试 Lab，使用 `local_environment.py remove-engine`、`local_environment.py engine 64 8` 重建测试 Dify API。把 Lab 配置与隔离数据库预算改为 8，再启动测试 Lab。保持其余参数、测试数据和工作流一致，复跑同一 JMeter 计划。`-Jexecution_limit` 标记本组配置并用于核对数据库，服务端上限由实际启动配置和队列预算决定。

从仓库根目录执行。下面示例假定两组依次使用同一测试网关端口。填写隔离环境登记的 PostgreSQL 容器名，脚本用 `docker exec` 批量查询 `verification` 数据库。每次对照生成新的结果目录，并在切换或清理容器前保存对应时间窗的引擎和插件日志。

```powershell
$jmeter = Join-Path $env:JMETER_HOME 'bin/jmeter.bat'
$plan = 'scripts/jmeter/agent-training-classroom-run-chain.jmx'
$postgres = '你的隔离数据库容器名'
$engine = "${postgres}-engine"
$runDir = Join-Path '.cache/jmeter' (Get-Date -Format 'yyyyMMdd-HHmmss-fff')
New-Item -ItemType Directory $runDir | Out-Null
$jmeterParams = @('-Jstudents=30', '-Jport=18080', '-Jdata_encoding=UTF-8',
  '-Jtest_data_file=.cache/jmeter/students.private.csv', "-Jpostgres_container=$postgres")

function Invoke-WorkflowLoad([int]$slots) {
    $prefix = Join-Path $runDir "arm-$slots"
    $startedAt = [DateTimeOffset]::UtcNow.ToString('o')
    & $jmeter -n -t $plan @jmeterParams "-Jexecution_limit=$slots" `
      "-Jsummary_output=${prefix}.json" "-Jraw_response_dir=${prefix}-responses.private" `
      -l "${prefix}.jtl" -j "${prefix}.log"
    $jmeterExit = $LASTEXITCODE
    $endedAt = [DateTimeOffset]::UtcNow.ToString('o')
    docker logs --timestamps --since $startedAt --until $endedAt $engine *> "${prefix}-dify.private.log"
    $engineLogExit = $LASTEXITCODE
    docker logs --timestamps --since $startedAt --until $endedAt docker-plugin_daemon-1 *> "${prefix}-plugin.private.log"
    @{ started_at = $startedAt; ended_at = $endedAt; execution_limit = $slots
       jmeter_exit = $jmeterExit; engine_log_exit = $engineLogExit; plugin_log_exit = $LASTEXITCODE } |
      ConvertTo-Json | Set-Content -Encoding utf8 "${prefix}-metadata.json"
}
```

三处上限均为 4 时执行 `Invoke-WorkflowLoad 4`。按上面的步骤切换三处上限并确认均为 8 后，再执行 `Invoke-WorkflowLoad 8`。

## 结果口径

| 指标 | 口径 |
| --- | --- |
| 受理 P95 | JMeter 发出请求到收到第一个 `run_receipt`。 |
| 排队 P95 | 已观察到引擎启动的运行单，取 `dispatched_at - created_at`。排队超时另计人数。省略 `postgres_container` 时此指标为空。 |
| 引擎启动到达 P95 | JMeter 发出请求到收到 `workflow_started`，包含传输、排队、启动和 SSE 中继。 |
| 引擎执行 P95 | `workflow_finished.data.elapsed_time`。 |
| 成功完成 P95 | JMeter 发出请求到收到成功终态。 |
| 排队超时、成功 | 分别按 `run_queue_timeout` 和成功终态计数。提供测试库时同时对账持久化状态与成功审计。HTTP 错误和客户端读超时单列。 |
| 模型限流人数 | 每名学生最多计一次，识别工作流、LLM 节点或重试事件中可见的限流错误。网关 HTTP 429 单列。若需核查供应商内部重试，还需对照本轮 Dify 和模型插件日志。 |

分位数使用 nearest-rank。以 JSON 中的准备人数、提交人数和发出时间跨度确认本组负载是否有效。JMeter 退出码仅说明工具进程执行情况，报告和 JTL 还需检查样本终态及对账。

客户端收到的 SSE 正文保存至读到终态或断连为止，同时保存 HTTP 错误正文。目录由 `-Jraw_response_dir` 指定，默认 `.cache/jmeter/raw-responses`。报告用请求 ID 关联文件，并统计 `raw_responses_saved` 和 `raw_response_save_failures`。原始正文含测试输入及回答，只放在本地缓存。归档时保留每档 JSON、JTL、时间窗及脱敏日志副本，同时记录发布版本、工作流和输入、模型及实际并发配置。保留失败组和冒烟组的证据，给每组注明用途。共享模型插件的日志按时间窗核对。 [30 个并发请求的历史对照](../../agent-training-backend/docs/verification/2026-11-14-classroom-30/README.md)

运行与停止接口见[实训联调路由](../../agent-training-backend/docs/architecture/lab-frontend-backend-map.md)。
