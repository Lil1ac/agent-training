# 公开测试、自助参加和查榜压测

`verify.py` 验证公开发布、自主参加、真实 Dify 运行、自动判分和异常恢复，并检查历史试卷的访问权限。`participation.py` 经真实网关并发首次参加、重复参加并逐个校验编号，还会让同一账号同时访问三个 Lab 实例。`faults.py` 验证索引丢键、Redis 暂停和恢复。`browser.cjs` 用 Chrome 加载前端生产构建，并转发到真实的隔离后端。`bench.py` 启动 k6，用同一份考生成绩分布、同一个鉴权接口及同一组自动计分写入比较三种后端。

## 独立环境

PowerShell 命令使用 7.3 及以上版本运行。需要 JDK 17、已打包的 Task、Lab、Execution、User、Gateway 服务、Python 的 `httpx`、`psycopg[binary]`、`redis`、`psutil`、k6 和 Docker。浏览器验收还需要 `playwright` 与 Chrome。Dify 用例只有文本开始节点和结束节点。把本地快照运行环境的 `DIFY_SNAPSHOT_RUNTIME_URL` 与 `DIFY_SNAPSHOT_RUNTIME_TOKEN` 注入隔离 Lab。

以下 PowerShell 示例从仓库根目录执行。任选空闲回环端口，数据库名须为 `exam_bench`。容器前缀用于核验 CPU 采样和故障测试的目标。隔离网关监听 28480，业务服务使用 28481、28483、28486、28491 至 28493 端口。

```powershell
$benchPassword = [guid]::NewGuid().ToString('N')
$env:EXAM_BENCH_DIR = Join-Path $PWD '.cache/exam-ranking-local'
$env:EXAM_BENCH_REDIS_PORT = '26386'
$env:EXAM_BENCH_DSN = "postgresql://postgres:$benchPassword@127.0.0.1:25436/exam_bench"
$env:EXAM_BENCH_PG_CONTAINER = 'agent-exam-bench-pg-local'
$env:EXAM_BENCH_REDIS_CONTAINER = 'agent-exam-bench-redis-local'
$env:EXAM_BENCH_K6 = (Get-Command k6).Source
$env:PYTHONUTF8 = '1'
docker run -d --name $env:EXAM_BENCH_PG_CONTAINER -e POSTGRES_DB=exam_bench -e "POSTGRES_PASSWORD=$benchPassword" -p 127.0.0.1:25436:5432 --tmpfs /var/lib/postgresql/data postgres:15
docker run -d --name $env:EXAM_BENCH_REDIS_CONTAINER -p 127.0.0.1:26386:6379 redis:7-alpine redis-server --save '' --appendonly no
mvn -f agent-training-backend/pom.xml -pl agent-training-service/service-task,agent-training-service/service-lab,agent-training-service/service-execution,agent-training-service/service-user,agent-training-service/service-gateway -am -DskipTests package
pnpm --dir agent-training-web build
python scripts/runtime/exam_board/environment.py task execution user DATABASE TOP_CACHE ZSET
python scripts/runtime/exam_board/verify.py
python scripts/runtime/exam_board/environment.py gateway
$env:EXAM_BENCH_GATEWAY_URL = 'http://127.0.0.1:28480'
node scripts/runtime/exam_board/browser.cjs --submit
python scripts/runtime/exam_board/participation.py --people 3000 --duplicates 1000 --workers 64
python scripts/runtime/exam_board/faults.py
python scripts/runtime/exam_board/bench.py --profiles xlarge tenk5s --rounds 1 --warm 10 --seconds 60 --label public
python scripts/runtime/exam_board/report.py $env:EXAM_BENCH_DIR --labels public
python scripts/runtime/exam_board/bench.py --profiles class cohort parallel large giant --rounds 3 --warm 6 --seconds 20 --legacy-roster --label study
python scripts/runtime/exam_board/bench.py --profiles large --rounds 1 --warm 6 --seconds 30 --settlement-rate 30 --legacy-roster --label spike
python scripts/runtime/exam_board/bench.py --profiles xlarge --rounds 1 --warm 10 --seconds 300 --legacy-roster --label sustained
python scripts/runtime/exam_board/explain.py --sizes 300 3000 10000 30000
python scripts/runtime/exam_board/report.py $env:EXAM_BENCH_DIR --labels study spike sustained
```

`environment.json` 和每轮更新的 `roster.json` 含临时测试身份，保留在输出目录。结果文件 `<标签>-<规模>-<模式>-<轮次>.json` 只含性能指标，可汇总归档。k6 原始统计、浏览器证据和服务日志亦写入该目录。压力流量直达隔离 Lab，前端页面、数据预置、独立故障测试与功能验收各自执行。每轮的预热流量不进入延迟百分位。

集中结算使用 `--settlement-rate 30` 每秒向隔离库写入 30 份自动评测结论。`--profiles xlarge` 可以在每秒 600 次查榜下检验单场 30,000 人。按标签汇总和导出结果使用 `python scripts/runtime/exam_board/report.py $env:EXAM_BENCH_DIR --labels study`，可另传 `--csv` 选择输出路径。

`tenk5s` 模拟 10,000 名参与者每五秒刷新一次榜单，目标每秒 2,000 个请求。`xlarge` 为 30,000 人的成绩集合，固定每秒 600 次查榜。以成功数、超时数、未发出的请求及计量时长评估实际吞吐。

单独测 ZSet 时可以在上述三组比较完成后只保留 ZSet 模式的 Lab、PostgreSQL 与 Redis，运行 `python scripts/runtime/exam_board/bench.py --profiles large tenk5s --modes ZSET --rounds 1 --warm 15 --seconds 60 --label ranking_only`。用 `--labels public ranking_only` 汇总两类负载。

每份测试按参与编号生成确定性分数，保留同分、零分及未判分考生。历史三题的汇总成绩预置在数据库，本轮通过隔离库中的正式评分触发器结算新增用例结果。查榜返回前 50 和本人名次，轮前轮后均用 PG 排名函数校验榜首与代表考生，ZSet 全员逐行对账。A 和 B 期间实验驱动只挂起测试配置中记录的独立 ZSet 进程，恢复后继续下一组。这样可单独计量 C 的后台同步成本。

`faults.py` 会短时暂停并自动恢复名称、端口均已匹配的考试专用 Redis。结束后可按 `environment.json` 的进程及已指定的容器名停止本次实例。在 Windows 可通过 `EXAM_BENCH_JAVA` 指向真实 JDK 的 `java.exe`，便于准确计量 JVM CPU。
