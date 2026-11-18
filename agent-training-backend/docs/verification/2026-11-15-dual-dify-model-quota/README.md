# 实际模型额度与双 Dify 共享额度验收

2026-11-15 16:00（北京时间），用已发布「角色型 Agent」实际绑定的华北 2（北京）百炼凭据查询 `qwen-flash` 模型限额。百炼返回 HTTP 200，账号每 30 秒可用 15,000 次请求、500 万总 token，折合 **30,000 RPM 和 1,000 万 TPM**。业务空间没有单设上限，共享账号级额度。 脱敏额度证据（`actual-quota.json`） · [百炼额度查询接口](https://help.aliyun.com/zh/model-studio/list-quotas)

213 条同模型成功运行均只含一次模型调用，总 token P95 为 1,070，Dify 耗时 P95 为 9.127 秒。按这组样本估算，1,000 人在 60 秒内开始需要平均约 16.7 次请求/秒，首分钟预留约 107 万总 token。实际账号配置支持这个量级的平滑派发，仍需考虑同账号其他业务占用和秒级突发限制。日常部署只有 8 个执行位和 32 个等待位，空队瞬时最多受理 40 条。按每条固定占位 7 秒推算，千人 60 秒内开始至少需要 112 个理想执行位，真实容量还受耗时波动影响。 历史样本和估算（`actual-usage.json`） · [百炼限流规则](https://help.aliyun.com/zh/model-studio/rate-limit)

## 双 Dify 小样本结果

两个真实 Dify API 各有独立工作区、数据库和 Redis 库号，均接入隔离网络内同一个 OpenAI 兼容模拟端点。Dify 图使用原生 HTTP 节点并关闭节点重试。测试复用真实 Lab 和 PostgreSQL 队列，教学任务元数据和审计回执由夹具提供。共享额度由隔离反代在调用任一 Dify 前统一检查。每次模拟调用固定计 100 token。 实验环境（`environment.json`） · 工作流定义（`stub-logs/task-fixture.json`）

| 场景 | 每 3 秒共享额度 | Lab 终态 | 准入暂缓次数 | 同一窗口最多模型请求 | 模型 HTTP 429 |
| --- | --- | --- | ---: | ---: | ---: |
| 关闭共享准入 | 2 次，200 token | 2 成功，4 失败 | 0 | 6 | 4 |
| 开启共享准入 | 2 次，200 token | 6 成功 | 26 | 2 | 0 |
| 单独触发请求数限制 | 2 次，600 token | 4 成功 | 8 | 2 | 0 |
| 单独触发 token 限制 | 6 次，200 token | 4 成功 | 8 | 2 | 0 |

主对照中，26 次前置 `runtime_busy` 涉及 4 条运行。PostgreSQL 采样见到这些运行重回 `QUEUED`，额度窗口恢复后用原 `runId` 继续派发，最长等待 5.692 秒。两个 Dify 各完成 3 条，模拟端按每条运行对账均恰好收到一次调用。另回放一次成功请求和一次模拟 429 失败请求，各复用原 `requestId` 和 `runId`，额外模型调用为 0。实际到达模拟模型后收到 429 的运行保留失败终态。 逐项对账（`checks.json`） · 排队采样（`measurements/guarded/queue-timeline.jsonl`） · 准入与模型事件（`measurements/guarded/provider-after-replay.json`） · 无准入组模型事件（`measurements/ungated/provider-after-replay.json`）

这轮验证覆盖共享额度的原型、明确发生在工作流启动前的重派，以及同一 `requestId` 的结果回放。千人真实运行容量仍以生产等效负载验证为准。 [Lab 重排入口](../../../agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/runtime/WorkflowRunQueueStore.java#L98) · 容器日志（`container-logs/lab.txt`） · 逐文件校验清单（`manifest.json`）
