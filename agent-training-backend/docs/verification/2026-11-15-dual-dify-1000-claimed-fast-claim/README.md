# Lab 已占位任务短事务领取 · 千人复跑

2026-11-15，同一隔离压测脚本统一放行 1,000 个合成学生。两个真实 Dify 进程各 80 个执行位，共用一个固定配置延迟 7 秒、按 1,070 token 计量的模拟模型。Lab 与 PostgreSQL 的执行预算为 160，等待预算为 1,000，单条队列等待上限为 60 秒。沿用基线的 Dify 镜像、固定分流和模型额度，压测包只替换 `WorkflowRunQueueStore.class`。Lab 表结构与基线压测包内的 `schema.sql` 字节一致。 本轮配置与构建哈希（`configuration.json`） · [基线](../2026-11-15-dual-dify-1000-model-quota/README.md)

## 同口径结果

| 指标 | 基线 | 已占位短事务 |
| --- | ---: | ---: |
| 受理 | 1,000 | 1,000 |
| 放行后 8 秒内开跑 | 5 | 15 |
| 第 160 条开跑 | 12.771 秒 | 12.876 秒 |
| 放行后 60 秒内开跑 | 952 | 738 |
| 60 秒后开跑 | 47 | 157 |
| 排队 P95（已启动样本） | 51.975 秒（999 条） | 56.393 秒（895 条） |
| PostgreSQL 锁等待会话采样峰值 | 39 | 38 |
| 有锁等待的采样点 | 8 | 9 |
| 队列超时 / `UNKNOWN` / 最终成功 | 0 / 1 / 999 | 94 / 11 / 895 |
| Dify A / B 启动前忙退 | 127 / 27 | 505 / 8 |
| 模拟模型调用 / HTTP 429 / 额外重复调用 | 999 / 0 / 0 | 895 / 0 / 0 |

开跑取代理收到 Dify `workflow_started` 的时间，统一以负载发生器放行为起点。排队 P95 取启动样本的 PostgreSQL `dispatched_at - created_at`，使用 nearest-rank。两轮纳入 P95 的样本数不同，94 条超时另行统计。PG 锁等待数据是按同一 SQL 轮询的会话数，采样间隔受采样命令实际耗时影响。 本轮结果（`results.json`） · 基线结果（`../2026-11-15-dual-dify-1000-model-quota/results.json`）

## 逐请求对账

- 1,000 条正式请求均有 PostgreSQL 运行单。895 条成功单各对应一个 Dify 启动和一次模拟模型调用。94 条 `FAILED` 均为 `run_queue_timeout`。两轮都未发现重复启动，模型也未触发限流。
- 11 条 `UNKNOWN` 均可对到代理转发报 `ClientOSError`，A 有 9 条，B 有 2 条。这些请求没有对应的 HTTP 状态、引擎启动或模型调用记录。日志粒度只能定位到代理到 Dify 的传输阶段。
- 前 160 个实际开跑的请求中，建单到 Lab 派发中位数从 7.323 秒降到 6.507 秒，派发到 Dify 启动中位数从 1.825 秒增至 2.312 秒。第 160 条整体开跑时间仍接近基线。
- Dify 原生执行耗时中位数，A 从 8.193 秒升至 11.220 秒，B 从 8.057 秒到 7.852 秒。A 执行耗时和忙退同向上升。一次复跑能确认本轮端到端退化，A 耗时和传输错误的触发原因仍需采样定位。

## 代码与证据

`CLAIMED` 单读取共享预算配置后，用运行单行锁领取或恢复租约。新增占位继续持有预算行锁，派发器遇到已锁预算行时下轮再尝试。Maven 定向回归在独立 PostgreSQL 跑完 34 项，全部通过。新增的双连接用例覆盖预算行锁定时 `CLAIMED` 仍可派发，以及 `QUEUED` 必须等锁释放后才能新增占位。 [领取代码](../../../agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/runtime/WorkflowRunQueueStore.java) · [回归用例](../../../agent-training-service/service-lab/src/test/java/com/agent/training/lab/common/runtime/WorkflowRunQueuePostgresTest.java) · 回归日志（`regression.log`）

逐请求 JSONL（`requests.jsonl`） · 独立对照（`comparison.json`） · SSE、两台 Dify、Lab、PostgreSQL 日志及运行配置（`raw-evidence.zip`） · SHA-256 清单（`manifest.json`）
