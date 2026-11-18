# 第一期 · 课堂调度与跨实例模型额度

本文归档派发前预扣的两次历史实验。当前版本保留该优化，并对复杂图每次实际调用模型核销额度。[后续实现与独立验收](../2026-11-18-model-call-quota/README.md)

两台 Lab 竞争同一个 PostgreSQL 队列，各自连接一个 Dify 引擎。两个引擎执行原生 LLM 节点，共用一个隔离 HTTP 模拟模型。教学元数据与审计回执由夹具提供。每组同时提交 6 条，为每条生成独立的 runId；每组完成后从另一台 Lab 逐条回放。预热请求独立计数。

| 轮次 | 配额 | 成功 | 模型 429 | 排队 P95 | 实际模型调用 | 回放新增调用 |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| 首轮 | 关 | 2/6 | 4 | 169.91 ms | 6 | 0 |
| 首轮 | 开 | 6/6 | 0 | 8,046.45 ms | 6 | 0 |
| 复跑 | 关 | 2/6 | 4 | 67.28 ms | 6 | 0 |
| 复跑 | 开 | 6/6 | 0 | 7,499.64 ms | 6 | 0 |

模拟额度为每 4 秒 2 次、200 token，每次预计和实际均为 100 token。排队时间从运行单创建到最终派发，用 PostgreSQL 时钟和 nearest-rank，6 个样本的 P95 为该组最大值。两次实验各少 4 次失败，P95 分别多等 7.88 秒和 7.43 秒。两轮均使用归档 JSON 中的同一 Lab 构建指纹。逐条记录见首轮（`first.json`）和复跑（`repeat.json`）。复跑按平台 runId 核对 Dify 原生运行，按独立输入标识核对模型实际请求。

## 范围与配置

默认关闭。部署时所有共享账号的 Lab 使用同一 Redis 库号、provider、model 和策略。仅对冻结图中的“开始 → 指定 LLM → 结束/直接回复”且关闭节点重试、结构化输出的图申请预算。其他图沿用原有路径。按 provider + model 共享，独立账号拆分额度组留待实际需要时实现。

先启用 `WORKFLOW_RUN_QUEUE_ENABLED`，再设置 `WORKFLOW_MODEL_QUOTA_ENABLED=true`。同一前缀下配置 `PROVIDER`、`MODEL`、`WINDOW_SECONDS`、`MAX_REQUESTS`、`MAX_TOKENS`、`ESTIMATED_TOKENS`。本轮完整参数见[隔离 Compose](../../../../scripts/runtime/model_quota/compose.yml)。无需数据库迁移。Redis 命令超时宜短于领取租约，隔离实验使用 300 ms。

Redis 以服务端时钟划分固定窗口。Lua 一次检查并写入两种额度和 runId，拒绝时均不扣。有效窗口内重试复用预约；窗口结束后旧预约失效，尚未派发的运行需取得新窗口额度。取消或失去租约可能浪费本窗口内的一次预扣。实际到账 token、外部流量、慢引擎跨窗口发起模型请求都会影响供应商的实际限流。

## 故障与复现

- 真实 Redis 回归分别压满请求数和 token。16 个请求竞争最后 100 token 只有一个获准，重复同一 runId 后计数仍为 1 次、100 token。窗口切换后旧预约不能占用新窗口的最后一份额度。
- 真实 PostgreSQL 回归覆盖普通等待位已满时延期，释放执行位、保留载荷和截止时间、其他可运行单获位、迟到的旧领取者不能派发。等待超时进入终态，运行结果未知时不自动重跑。
- 复跑额外暂停 Redis 命令 8 秒，确认 Lab 记录超时并将原单退回排队。学生从另一台 Lab 取消，Redis 恢复并跨过窗口后，原单仍为 STOPPED，引擎派发和模型调用均为 0。首次搭建夹具时预热因缺少模型解析接口失败，修复后开始正式计量。

在仓库根目录执行以下命令。镜像由 Compose 文件指定，也可通过 `QUOTA_DIFY_IMAGE` 指向带项目私有引擎入口的兼容镜像。脚本创建独立网络和数据库，原始 SSE、模型日志及结果写入本轮独立的 `.cache/labquota*` 目录。

```powershell
mvn -f agent-training-backend/pom.xml -pl agent-training-service/service-lab -am package -DskipTests
python scripts/runtime/model_quota/verify.py
```

定向 Maven 回归 46 项通过、0 跳过。用 `LAB_RUN_TEST_JDBC_URL`、`LAB_RUN_TEST_DB_PASSWORD` 指向一次性 PostgreSQL，`LAB_QUOTA_TEST_REDIS_PORT` 指向一次性 Redis，然后运行：

```powershell
mvn -f agent-training-backend/pom.xml -pl agent-training-service/service-lab -am test '-Dtest=WorkflowModelQuotaTest,ModelQuotaRedisTest,WorkflowRunQueuePostgresTest,WorkflowRunPostgresTest,LabWorkflowExecutionServiceTest' '-Dsurefire.failIfNoSpecifiedTests=false'
```

## 简历表述

在 PostgreSQL 课堂运行队列上扩展跨实例模型配额，用 Redis Lua 原子预扣请求数和预计 token，额度不足时释放执行位、保留原单等待。两轮双 Lab、双 Dify 低额度模拟压测中，每轮 6 条并发请求的 429 均由 4 次降为 0，排队 P95 增加约 7.4–7.9 秒，回放未增加模型调用。
