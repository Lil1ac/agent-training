# 课堂复杂工作流的逐次模型配额

最终构建已在双 Lab、双 Dify 的隔离环境完成验收。固定窗口 4 秒，共享 2 次请求、200 token，每次预估和模拟用量均为 100 token。复杂流程及取消实验共 15 条运行，实际发出 36 次调用，每窗口最多 2 次。34 次返回 200，另外 2 次是主动注入的首次调用 503，429 为 0。逐条供应商记录、运行号和构建指纹见本轮 JSON（`result.json`）。

| 场景 | 实测 |
| --- | --- |
| 派发前预约开关对照 | 同时提交 6 条单模型工作流，关闭时 2 条成功、4 次 429，开启后 6 条成功、0 次 429。两组各发出 6 次模型调用，排队 P95 从 0.13 秒增至 7.65 秒。该时间从入队计至派发。 |
| 串行、并行 | 2 条四节点串行任务实际调用 8 次，2 条三分支并行任务实际调用 6 次，均在同一份预算内完成。 |
| 分支、循环 | 两条条件图各执行选中的一个模型节点。另一条直接走结束分支，成功且模型调用为 0。两条三轮循环共调用 6 次。 |
| 实际节点重试 | 两条图各收到一次注入的 503，原节点各重新发出一次调用并获得 200。Dify 将两次整图终态记为 `partial-succeeded`，按平台已有语义保存为 `FAILED`；两条运行均只派发一次。 |
| 跨进程插件反向调用 | 两条真实工作流先用掉当期两个名额。模拟插件分别在另一台 Dify 调用真实内部模型 API，两个回调都在下一窗口获准，各产生一次模型请求。 |
| 聊天工作流 | 经私有引擎接口执行一条四节点 Chatflow，模型调用 4 次，最终回复来自第四个节点。 |
| 取消与回放 | 一条运行在第三个模型节点等待时从另一台 Lab 取消，最终 `STOPPED`，供应商只收到前两次。另一条在派发前遭遇 Redis 超时并取消，派发和模型调用均为 0。13 条完成的工作流用原请求标识从另一台 Lab 回放，新增调用为 0。 |

最终 Maven 构建通过。使用一次性 PostgreSQL、Redis 的 Lab 全模块回归通过 112 项，零跳过；common 跳过 2 项需要五个独立数据库角色的专项测试。固定版本引擎容器内 6 项配额等待与响应关闭回归通过。实验使用模拟模型，未部署到生产。

## 调研与选型

| 公开实现 | 可参考的做法 | 本项目的选择 |
| --- | --- | --- |
| LiteLLM Router 支持对每个请求预检，可为部署配置 RPM、TPM 和重试。[官方配置](https://docs.litellm.ai/docs/router/api_reference/configuration) | 把额度判断放在可识别真实模型请求的位置 | 在 Dify 1.11.2 的 `PluginModelClient.invoke_llm` 交给插件前执行检查。分支选择、并行和循环已经在上游展开。 |
| Envoy HTTP 全局限流在转发前匹配规则，可按限额服务的窗口重置时间给出等待建议。[官方说明](https://www.envoyproxy.io/docs/envoy/latest/configuration/http/http_filters/rate_limit_filter) | 多个实例服从同一预算，明确额度服务不可用时的行为 | Lab 和 Dify 共用 Redis 时钟和 Lua。任一预算不足则等待，回执未知时重查，无法确认额度时停止向供应商转发。 |
| Dify 插件 daemon 0.5.2 的反向模型请求基类携带 tenant、user 和调用类型。[固定版本源码](https://github.com/langgenius/dify-plugin-daemon/blob/0.5.2/internal/core/dify_invocation/types.go) | 跨 HTTP 调用无法依赖原生图线程里的运行上下文 | 在已鉴权的插件回调内，使用 Dify 解析的 EndUser 和课堂现有学生运行锁恢复当前配额策略。已绑定的等待请求每次检查原租约，停止或租约失效时结束。 |

这次没有引入独立网关。项目已有唯一的 Dify 原生 LLM 插件调用出口，也已有课堂共享 Redis。将它们接起来可以保留原生节点、流式响应及教学审计，避免预估整张图要走哪些节点。

## 调度与计数

1. Lab 用 PostgreSQL 管理运行单、执行槽和领取租约。若冻结图从开始节点直接连出的每条边都指向受管 LLM，派发器先为这次运行预约一份额度。额度不足时释放尚未执行的槽位，维持原排队截止时间。开头是条件、循环或其他节点时，直接交给引擎判断实际路径。
2. Dify 每次准备调用配置的 `provider + model` 时，用新的调用标识核销。Lua 在同一窗口内同时检查请求数和预计 token。尚在有效期的派发预约可兑换一次；不同节点、循环轮次、并行调用和实际重新发给模型的重试分别扣费。Redis 已扣但回包丢失时，同一调用沿用原标识。旧窗口预约到期后按新窗口检查。
3. 图已启动时，只在需要额度的调用处等待。引擎保留当前节点和执行槽，以免重新执行已经完成的模型或工具节点。收到停止请求、发现插件运行锁失效或超过运行时限即退出。发出后遇到供应商失败仍计入本窗口。该门控不会自动重放未知结果的模型请求。
4. 策略覆盖工作流、聊天工作流和课堂插件经 Dify 反向接口发起的受管 LLM 调用。每次按配置估计 token。第三方工具自带密钥直连供应商、模型插件内部透明 HTTP 重试以及同账号的外部流量，不经过 Dify 的模型调用入口。供应商自身的窗口和统计口径也可能不同。

## 启用与复跑

先升级所有承接课堂运行及插件回调的 Dify API 实例。向这些实例注入 `AGENT_TRAINING_MODEL_QUOTA_REDIS_URL`，与所有 Lab 的 Spring Redis 指向同一服务及数据库编号。课堂原有的 Dify 用户互斥与停止命令仍使用 Dify 自身的 Redis。跨实例处理同一工作区的插件回调时，也需共享这一运行锁。建议在旧运行排空后切换，避免混用新旧运行锁格式。无需 PostgreSQL 迁移。

所有 Lab 一致设置 `WORKFLOW_RUN_QUEUE_ENABLED=true` 和 `WORKFLOW_MODEL_QUOTA_ENABLED=true`，沿用 `WORKFLOW_MODEL_QUOTA_` 前缀下的 `PROVIDER`、`MODEL`、`WINDOW_SECONDS`、`MAX_REQUESTS`、`MAX_TOKENS`、`ESTIMATED_TOKENS`。启用时走专用的私有引擎入口；旧镜像无法接受这个路径。默认关闭，回退时排空在途单，再统一关闭 Lab 开关。

在仓库根目录执行。实验使用 Docker 内部网络、两台 Lab、两台 Dify、PostgreSQL 和 Redis。Dify 插件传输由独立 HTTP 模拟供应商替代。反向调用探针使用跨进程的真实 Dify 内部模型 HTTP 接口。隔离数据库和容器在结束后清理。

```powershell
docker build -t agent-training/dify-quota-verification:per-call-v1 dify-snapshot-runtime
mvn -f agent-training-backend/pom.xml -pl agent-training-service/service-lab -am package -DskipTests
python scripts/runtime/model_quota/verify.py
```
