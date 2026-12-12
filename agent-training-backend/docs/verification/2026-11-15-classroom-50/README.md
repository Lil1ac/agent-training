# 工作流队列满额验收（50 个并发请求）

2026-11-15 12:32:43 至 12:33:19（北京时间），JMeter 5.6.3 使用 50 个独立测试账号，通过隔离网关同时发起工作流运行，发送时间跨度 7 毫秒。使用已发布版本 `370ecb69-3d5c-4227-94b0-19b9b9294077` 的教师参考图和真实 `qwen-flash`，输入「校园图书馆的借阅建议」。Lab、Dify 都使用 8 并发，PostgreSQL 队列预算为 32 条、60 秒。运行单的等待期限与创建时间之差均为 60 秒。 工作负载（`workload.json`） · 运行设置和脚本指纹（`run-metadata.json`）

| 指标 | 实测 |
| --- | ---: |
| 准备与提交人数 | 50 / 50 |
| 满队拒绝 `run_queue_full` | **15 人** |
| 排队超时 `run_queue_timeout` | **0 人** |
| 最终成功 | **35 人** |
| 排队 P95 | **26.28 秒** |
| 受理回执 P95 | 2.03 秒 |
| 引擎执行 P95 | 10.39 秒 |
| 成功完成 P95 | 33.11 秒 |
| 可见模型限流 | **0 人** |

排队 P95 用 35 条进入引擎执行的运行单计算，取 `dispatched_at − created_at`，使用 nearest-rank。满队拒绝单列。Dify 容量接口记录了 35 条接纳、执行峰值 8、结束时活动数 0。同一负载时间窗，共享模型插件记录 35 次 LLM 调用，HTTP 均为 200。JMeter SSE 与已留存的引擎和插件日志均无可见限流信号。 JMeter 原始报告（`jmeter-result.json`） · JTL（`classroom-50.jtl`） · Dify 执行记录（`dify-run-records.json`） · 模型插件日志（`service-logs/model-plugin.txt`）

## 满队证据

PostgreSQL 共采样 447 次，在 12:32:45.616 捕捉到 **32 条在排队、0 条在运行**。约 119 毫秒后已下降到 30 条排队、5 条运行，随后运行人数达到 8。此次突发在首批运行开始派发前就占满了等待名额，所以满队拒绝人数为 15。

教师端 22 次刷新均能与临近 PostgreSQL 样本对上，页面最高显示 29 人排队。页面约 2 秒一刷，32 条的瞬时满载落在两次刷新之间。完成后两边均回到 0 排队、0 运行。 满队采样（`saturation-evidence.json`） · 完整数据库采样（`postgres-samples.json`） · 教师页面采样（`pages.json`） · 教师页 29 人排队截图（`../../../../output/playwright/classroom-50/running.png`） · 归零截图（`../../../../output/playwright/classroom-50/finished.png`）

## 逐条对账和留存

50 条请求均留有脱敏 SSE。35 条成功请求逐条对上运行单、Dify 原生运行和一条成功审计，累计 105 条节点快照。另读取了该任务的全部审计行并按测试学生分组，漏记为 0，重复为 0。15 条满队拒绝的 SSE 均包含 `run_queue_full`，均无对应运行单。15 个未受理的独立测试学生也均无执行审计。 逐请求对账（`reconciliation.json`） · 运行单及审计行（`persisted.json`） · [数据库核对 SQL](audit-readback.sql) · 归档文件和四张截图（`manifest.json`）

正式提交前因本机 Docker 依赖停止发生过一次连接拒绝。恢复数据库和模型插件后重新准备环境，正式运行共一轮。 启动故障记录（`setup-attempt1.json`） · 恢复前容器状态（`startup-containers.json`）
