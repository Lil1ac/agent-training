# 工作流同时发起 30 个运行请求的隔离压测

本目录汇集 2026-11-12 的 Python 对照和 2026-11-14 的 JMeter 对照。每档由 30 个独立测试账号同时发起运行，用于比较相同突发流量下的排队时间。两次均使用「角色型 Agent」参考图，输入「校园图书馆的借阅建议」，真实调用通义 `qwen-flash`。从发布前备份恢复的测试图已用 SHA-256 与两次报告核对。Lab 和 Dify 的并发上限同步设为 4 或 8，队列最多等待 32 条、60 秒。Dify 使用单 API worker、64 个 HTTP 连接。工作流和输入见 `workload.json`。

| 批次 | 并发 4 | 并发 8 | 证据 |
| --- | --- | --- | --- |
| 11-12 Python 对照 | 30/30 成功，排队 P95 34.29 秒 | 30/30 成功，排队 P95 17.57 秒 | 逐请求、两次冒烟和引擎容量（`python-baseline/result.json`） |
| 11-14 JMeter 作废批次 | 0/30 成功，排队 P95 26.41 秒 | 0/30 成功，排队 P95 10.30 秒 | 逐请求（`jmeter-plugin-unavailable/result.json`） · 4 并发 JTL（`jmeter-plugin-unavailable/arm-4.jtl`） · 8 并发 JTL（`jmeter-plugin-unavailable/arm-8.jtl`） |
| 11-14 JMeter 正式复跑 | 30/30 成功，排队 P95 36.27 秒 | 30/30 成功，排队 P95 19.18 秒 | 逐请求、汇总和引擎容量（`jmeter-valid/result.json`） · 4 并发 JTL（`jmeter-valid/arm-4.jtl`） · 8 并发 JTL（`jmeter-valid/arm-8.jtl`） |

正式复跑两档排队超时均为 0，60 条成功运行均已对账审计。JMeter 报告分别记录受理回执、引擎启动、排队、引擎执行和成功终态。JTL 每档 62 条采样，包含 30 条登录和准备、30 条运行、1 条初始化、1 条汇总。 [指标定义和复跑命令](../../../../scripts/jmeter/README.md)

从本地 Dify PostgreSQL 补回 186 条运行、495 条节点记录及 123 份回答。JMeter 的 121 条按运行 ID 与原请求精确关联，包含正式两档、作废两档和一次成功冒烟。Python 的 65 条包含 60 条压测与 5 条冒烟，按测试应用、输入和 Lab 启动时间核对批次。成功组的客户端请求 ID 通过批次内的 token 数和耗时重建关联，其中一条在其余样本对齐后用剩余行匹配。 Python 原生记录（`python-baseline/dify-native-runs.json`） · JMeter 正式原生记录（`jmeter-valid/dify-native-runs.json`） · JMeter 作废原生记录（`jmeter-plugin-unavailable/dify-native-runs.json`）

## 诊断和关联验收

- 作废批次的模型插件启动时，Dify 数据库仍处于启动状态，插件退出。恢复后先跑了 1 条真实模型冒烟，再跑正式批次。异常分类另外用 3 条合成请求验证，覆盖 HTTP 429、排队超时和模型限流重试。 插件启动日志（`plugin-logs/jmeter-aborted-plugin.txt`） · 冒烟（`jmeter-valid/smoke.json`） · 异常分类（`jmeter-classification/result.json`）
- 正式组的插件日志时间窗各有 30 次 LLM 调用，HTTP 均为 200。两档 SSE 均无已确认的模型限流。8 并发有 1 条 Dify API 日志命中宽泛限流关键词，原句未持久化，隔离容器已清理，无法判定这条日志的含义。 插件日志索引（`plugin-logs/index.json`） · 补录的终端证据（`console-observations.json`）
- 本地切换 8 并发和发布后学生页面验收分别有独立运行数据。页面成功记录关联新发布版本。 本地配置（`related/local-8-deployment.json`） · 8 条并行运行验收（`related/local-8-verification.json`） · 发布页验收（`related/published-page-verification.json`）

## 留存范围

原始 JSON 报告和 JTL 按字节复制，JMeter、平台服务和模型插件日志以脱敏文本留存。清单保留文件 SHA-256 与来源。早期 Python 冒烟失败补录了会话里保留的计时和诊断。历史运行的完整 SSE 正文和隔离 Dify API 容器日志未留存。后续 JMeter 复跑会保存客户端收到的 SSE 和 HTTP 错误正文，复跑命令在容器清理前保存引擎与插件日志。 归档清单（`manifest.json`） · 早期冒烟（`console-observations.json`） · [复跑留存](../../../../scripts/jmeter/README.md#结果口径)

更早的容量验证已有独立报告。 10 个 HTTP 连接（`../2026-11-11-capacity-connections10.json`） · 64 个 HTTP 连接（`../2026-11-11-capacity-connections64.json`） · 8/16 人队列对照（`../2026-11-12-run-queue.json`） · 真实模型分阶段耗时（`../2026-11-12-run-observability.json`）
