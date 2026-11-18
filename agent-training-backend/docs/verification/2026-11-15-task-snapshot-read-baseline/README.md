# 「角色型 Agent」发布快照读取基线

2026-11-15 14:27（北京时间），JMeter 5.6.3 用 30 个已通过真实 User 服务登录的独立学生，在 3 毫秒内通过 Gateway 发出 `GET /agent/api/task/{id}` 请求。每人只读一次发布详情。30 条均返回 HTTP 200，发布版本均为 `370ecb69-3d5c-4227-94b0-19b9b9294077`，工作流运行请求为 0。 [JMeter 计划](../../../../scripts/jmeter/agent-training-task-detail-read.jmx) · 登录准备（`student-setup.json`） · 逐请求结果（`requests.json`） · JTL（`task-details.jtl`）

试验使用日常环境的 Gateway、Task 和 User 构建包，以及完整复制的任务表 30 行和快照表 32 行，课程目标任务及发布快照均已按指纹核对。隔离 PostgreSQL 15.15 启用 `pg_stat_statements`，Task 用只读角色连接。因 Windows JVM 启动受内存提交上限影响，正式测量在本机 Docker 的 Linux Temurin 21 进程完成。日常服务进程和发布数据在测量前后核对一致。 构建和数据库设置（`environment.json`） · 准备阶段记录（`setup-attempts.json`） · 日常环境核查（`source-check.json`）

## HTTP 样本

| 指标 | 结果 |
| --- | ---: |
| 请求耗时 P50 | 173.5 ms |
| 请求耗时 P95 | 180 ms |
| 请求耗时范围 | 113–181 ms |
| 首次响应 P95 | 180 ms |
| 连接耗时 P95 | 53 ms |
| 单条响应正文 | 6,335 B（约 6.19 KiB） |
| 30 条响应正文合计 | 190,050 B |

请求耗时从 JMeter 发起请求计到接收完整响应，P95 取排序后第 29 条。正文按请求指定 `Accept-Encoding: identity` 后取得的字节数统计。30 条正文的 SHA-256 相同，逐请求记录保留每条指纹，正文按指纹留存一份。 统计汇总（`summary.json`） · 响应正文和证据文件清单（`manifest.json`）

## PostgreSQL SQL 耗时

单次成功预热后，在隔离库对 Task 角色单独归零统计。下表的执行及计划时间为 PostgreSQL 服务端累计值，单位均为毫秒。 预热（`warmup.json`） · 正式前 SQL 统计（`pg-stats-before.json`） · 正式后 SQL 统计与语句（`pg-stats-after.json`）

| 表 | 查询次数 | 执行总计 | 单次平均执行 | 单次最长执行 | 计划总计 |
| --- | ---: | ---: | ---: | ---: | ---: |
| `task_repository` | 30 | 15.34 | 0.511 | 3.457 | 18.14 |
| `task_publication` | 30 | 8.71 | 0.290 | 2.055 | 3.33 |

每个详情请求查两张表各一次，两个查询均由 PostgreSQL 共享缓冲满足。按请求平均，快照 SQL 连同计划约 **0.40 ms**，两张表连同计划合计约 **1.52 ms**。另有两类 JDBC 元数据查询，各执行 9 次，保留在原始统计中。 统计状态（`pg-stats-info.json`） · JMeter 日志（`jmeter-log.txt`） · JMeter 控制台（`jmeter-console.txt`）

## 缓存判断

**继续用 PostgreSQL 读取。** 这轮的快照查询每次平均执行 0.29 毫秒，6.19 KiB 正文也较小，数据没有显示快照读取形成明显瓶颈。接口 P95 与数据库分项属于不同口径，本次测量只覆盖一轮同机、预热后的发布详情突发。后续有证据表明快照占据主要读取成本时，再评估按发布版本缓存。
