# 「角色型 Agent」1,000 人无 Redis 读取基线

2026-11-15 19:30（北京时间），在本机隔离 Docker 网络内，用仓库现有 JMeter 5.6.3 计划同步放行 1,000 个测试账号的请求。账号在窗口外经隔离 User 服务注册并登录。正式样本每人只发一次经 Gateway 的任务详情 GET，工作流运行请求为 0。Task 使用只读 PostgreSQL 角色，隔离网络没有 Redis。目标任务和快照与日常库按指纹核对一致，隔离库复制了 31 条任务及 33 条快照。Task 和 Gateway 构建与此前 30 个并发请求的基线不同。 配置和构建指纹（`environment.json`） · 登录与身份对账（`student-setup.json`） · [正式计划](plan.jmx) · 日常环境核查（`source-check.json`）

## 请求结果

| 指标 | 本轮 |
| --- | ---: |
| HTTP 200、当前发布版本、脱敏断言均通过 | 1,000 / 1,000 |
| HTTP 或 JMeter 超时 | 0 |
| 实际发送跨度，JFR 每线程首次 socket 写入起点 | 668.928 ms |
| 首次写入起点至最后一次写完 | 669.269 ms |
| JMeter 采样启动跨度 | 869 ms |
| HTTP P95 / P99 | 2.780 / 2.895 秒 |
| 实际首写到完整响应 P95 / P99 | 2.694 / 2.707 秒 |
| 单轮完成吞吐 | 341.53 条／秒 |
| 单条响应正文 | 6,364 字节 |

单轮完成吞吐以 1,000 除以首个 JMeter 采样起点到最后一个完整响应的 2.928 秒。HTTP 分位数从采样起点计到正文收完，使用 nearest-rank。JFR 只录 socket 写入时刻和长度，无请求头或正文。全部 1,000 个线程与 JTL 一一对应。此处吞吐描述一次突发的完成速度。 汇总与口径（`summary.json`） · 逐请求数据（`requests.json`） · 实际发流（`wire-sends.json`）

## Task 连接池与 PostgreSQL

Hikari 在正式窗口记录到 2,000 次连接借用。借用耗时 P50 约 0.011 ms，P95 为 72.51 ms，P99 为 185.30 ms，最长 400.73 ms。活动连接峰值达到配置上限 10，采样时最多 61 个线程同时等待，连接池超时为 0。隔离测试探针通过 Hikari 的度量接口收集真实 Task 借用数据，保留全程时间序列。 连接池汇总（`hikari-summary.json`） · 原始采样（`task-pool-metrics.jsonl`）

| 表 | 查询次数 | 执行累计 | 单次平均执行 | 单次最长执行 | 计划累计 |
| --- | ---: | ---: | ---: | ---: | ---: |
| `task_repository` | 1,000 | 372.718 ms | 0.373 ms | 11.742 ms | 54.946 ms |
| `task_publication` | 1,000 | 245.875 ms | 0.246 ms | 13.896 ms | 20.738 ms |

正式轮前将 `agent_task` 在隔离库的 `pg_stat_statements` 归零。两条查询均由共享缓冲满足，`shared_blks_read` 均为 0。表中耗时是服务器端累计或单次统计。 归零后基线（`pg-stats-before.json`） · 实际 SQL 和执行统计（`pg-stats-after.json`）

## 瓶颈判断

取客户端首次 socket 写入为 t0，末次写入完成时 1,000 条请求都已从客户端写出，此时 Task 日志里只有 19 条已进入详情控制器。第 950 条控制器入口出现在 t+2.552 秒。累计时间轴把较多等待定位在 Task 业务方法入口之前。现有采集粒度无法把这段等待进一步分摊给 Gateway 转发、Task 接入和请求线程调度。进入业务方法后，Hikari 满池和等待也确实出现过。控制器时间是入口日志排序，和 JFR 之间没有逐请求关联。 入口时间对照（`task-controller-timing.json`） · Task 日志（`logs/task.log`） · Gateway 日志（`logs/gateway.log`）

**这轮证据不支持优先加快照 Redis 缓存。** 按发布版本缓存命中后可以省掉第二次借连接和快照查询，有机会减轻池压力。快照 SQL 本身平均 0.246 ms，主表仍要参与每次读取的状态和版本校验，且大批请求在执行这两条 SQL 前已经等待。优先定位网关收包、转发到 Task 入口的分段耗时，随后才能判断去掉快照查询能改善多少。本轮只覆盖已预热的单热点突发。 逐层汇总（`summary.json`）

JTL（`task-details.jtl`） · JFR 原始记录（`jmeter-send.jfr`） · JMeter 日志（`logs/jmeter.log`） · PostgreSQL 日志（`logs/postgres.log`） · SHA-256 清单（`manifest.json`）
