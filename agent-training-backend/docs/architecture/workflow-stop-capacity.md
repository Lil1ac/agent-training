# 停止确认与执行容量

停止入口为 `POST /agent/api/lab/{mode}/runs/{runId}/stop`。`mode` 取 `experiment` 或 `standard`。Lab 校验当前用户和运行归属。重连后通过 `GET /agent/api/lab/{mode}/runs/{runId}` 读取运行单。

| 请求抵达时的状态 | 平台行为 |
| --- | --- |
| `QUEUED`、`CLAIMED` | 条件更新为 `STOPPED`，释放名额。取消原因是 `queue_cancelled`，不产生执行轨迹。 |
| `RUNNING` | 记录 `stopRequested`。Worker 在派发、恢复和节点执行边界检查停止标记。已经发出的远端请求可能仍在执行，页面等待确认。 |
| 已有终态 | 读取既有结果，停止请求不能覆盖已完成的结果。 |

## 断连和进程中断

浏览器连接与运行单分别管理。断连时的停止信号可能和工作线程完成并发发生，最终以数据库记录为准。工作线程由 `dag_token` 和租约隔离，失去租约的线程不能继续提交结果。

`StudentNodeJournal` 在执行前登记 `node_started`，在输出确定后提交 `node_finished`。新工作线程先检查待确认的调用，再复用已完成节点。模型、脚本、HTTP 和外部工具等节点如果已派发但缺少结果，运行进入 `UNKNOWN`。重跑可能重复扣费或产生外部副作用，须由学员核对。纯本地计算允许在执行预算内恢复。

## 容量怎么算

- 受理并发依据[共享运行单与预算](workflow-run-queue.md)。一个执行位可容纳包含多个节点的一次试跑。
- 同次运行的分支、迭代和模型调用还受执行器、节点并行度、资源配额和超时约束。增加 HTTP 连接数不会增加执行位。
- 评测位单独控制，评分超时重试使用已经保存的执行证据。队列等待、执行、审计确认分别观测。

`python scripts/runtime/local_environment.py chain queue` 会检查重复受理、取消等待、运行中停止、断开 SSE 和迟到审计。测试的延迟节点访问本机 HTTP 服务，确认停止所需时间受在途调用影响。
