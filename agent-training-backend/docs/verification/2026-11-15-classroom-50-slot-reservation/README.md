# 「角色型 Agent」预留执行位后 50 人复跑

2026-11-15 13:02:38 至 13:03:20（北京时间），新 Lab 使用现有 JMeter 5.6.3 计划在本地隔离环境提交 50 个独立学生请求。复用上一轮的已发布版本 370ecb69-3d5c-4227-94b0-19b9b9294077、教师参考图、qwen-flash、输入「校园图书馆的借阅建议」、Dify 镜像与脚本。Dify 和 Lab 均为 8 并发，队列上限 32 条，最长等待 60 秒。源文件、字节码、教师页面构建和脚本指纹随运行元数据保留。 发布工作负载（`workload.json`） · 实际配置（`run-metadata.json`）

| 指标 | 上轮 | 本轮 |
| --- | ---: | ---: |
| 提交人数 | 50 | 50 |
| 受理人数 | 35 | **40** |
| 满队拒绝 | 15 | **10** |
| 排队超时 | 0 | 0 |
| 成功人数 | 35 | **40** |
| 排队 P95 | 26.28 秒 | **33.13 秒** |
| 成功完成 P95 | 33.11 秒 | 39.68 秒 |
| 观察到模型限流 | 0 | 0 |

排队 P95 取已进入引擎的运行单的 dispatched_at − created_at，采用 nearest-rank。两轮样本量分别为 35 和 40，本轮较上轮变化 +6.85 秒。这是各一轮真实模型结果。共享模型插件在本轮请求时间窗记录了 40 次调用，HTTP 状态为 200 共 40 次。 [上轮归档](../2026-11-15-classroom-50/README.md) · 计算及对比数据（`comparison.json`） · 插件日志（`service-logs/model-plugin.txt`）

## 教师页面与数据库对账

PostgreSQL 在 13:02:39.992 采集到 **32 条等待、7 条占位待派发、1 条运行**，合计占满 8 个执行位与 32 个等待名额。 教师页面峰值为 32 人排队、8 人运行。24 / 25 次页面采样与邻近 PostgreSQL 快照一致。未对上的一帧发生在入队、派发交错时，页面显示 31 人等待、1 人运行，两侧的独立数据库采样分别为 28 人等待、0 人运行和 32 人等待、1 人运行。结束时两边均归零。 满队快照（`saturation-evidence.json`） · 数据库全量采样（`postgres-samples.json`） · 教师页面采样（`pages.json`） · 教师页满队截图（`../../../../output/playwright/classroom-50-slot-reservation/queue-full.png`） · 完成截图（`../../../../output/playwright/classroom-50-slot-reservation/finished.png`）

## 逐请求与审计

40 条成功请求逐一对应 PostgreSQL 运行单、真实 Dify 运行和一条成功执行审计，累计 120 条节点快照。审计漏记 0 条、重复 0 条。10 条满队拒绝均有原始错误帧，均无对应运行单或执行审计。保存了全部 50 条脱敏响应、JTL、Dify 与模型插件日志、教师页面及数据库采样。 JMeter 原始报告（`jmeter-result.json`） · JTL（`classroom-50.jtl`） · 运行单和审计（`persisted.json`） · 逐条对账（`reconciliation.json`） · 完整文件和截图清单（`manifest.json`）
