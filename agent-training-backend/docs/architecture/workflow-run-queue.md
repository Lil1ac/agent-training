# PostgreSQL 有界运行排队

Lab 用一张运行单记录幂等请求、冻结的图、输入、绑定版本和最终结果。学员发起试跑时，受理事务同时检查进度和容量。模型、工具和知识库请求都在提交之后执行。

## 两种准入策略

- `WORKFLOW_RUN_QUEUE_ENABLED=false` 为代码默认值。`checkDirect` 先按学员取得事务级 advisory lock，再在全局锁内核对 `RUNNING` 计数。已有运行返回 `workflow_running`，执行位满返回 `runtime_busy`。通过检查的运行单直接进入 `RUNNING`。
- 开启排队后，`enqueue` 锁定 `lab_run_queue_control` 预算行，处理等待超时，再将空位优先留给已经在等的运行。新请求有空位则占位，否则进入等待队列。所有 Lab 实例必须使用相同的队列开关和预算。

## 状态、边界与数据库约束

```mermaid
stateDiagram-v2
    [*] --> QUEUED: 等待执行位并冻结请求
    [*] --> CLAIMED: 受理并预留执行位
    QUEUED --> CLAIMED: 按顺序占用执行位
    CLAIMED --> CLAIMED: 领取或接手过期租约
    CLAIMED --> RUNNING: 领取令牌通过写前校验
    QUEUED --> STOPPED: 取消等待
    CLAIMED --> STOPPED: 发起前取消
    QUEUED --> FAILED: 等待超时
    CLAIMED --> FAILED: 等待超时
    RUNNING --> SUCCEEDED: 输出已确认
    RUNNING --> FAILED: 执行失败
    RUNNING --> STOPPED: 执行端确认停止
    RUNNING --> UNKNOWN: 外部调用结果未确认
```

| 配置 | 默认值 | 约束 |
| --- | ---: | --- |
| `WORKFLOW_RUN_QUEUE_MAX_ACTIVE` | 4 | `CLAIMED + RUNNING` 的上限。关闭排队时约束直接受理的运行数。 |
| `WORKFLOW_RUN_QUEUE_MAX_WAITING` | 32 | 等待位数量。总受理上限为等待位加执行位，满额返回 `run_queue_full`。 |
| `WORKFLOW_RUN_QUEUE_MAX_WAIT_SECONDS` | 60 | `QUEUED` 和 `CLAIMED` 共用等待截止时间，超时标为 `FAILED` 并返回 `run_queue_timeout`。 |
| `WORKFLOW_TIMEOUT_SECONDS` | 180 | 执行时间预算，与等待超时分开计算。 |

同一学生最多一条活动运行。相同 `requestId` 的重发先走[运行幂等](workflow-run-reliability.md)。配置变化前排空活动运行，同时更新各实例与共享预算行，避免不同实例按不同容量派发。正式评测有[单独的评测位](standard-training.md)。

## 派发与恢复

1. `WorkflowRunQueueDispatcher` 默认每 200 毫秒领取待派发运行。先找已占位单，再尝试锁预算、提取等待单。五秒内未派发的占位可以换令牌接手。`beginDispatch` 校验令牌及截止时间，将 `CLAIMED` 转为 `RUNNING`。
2. `StudentRunWorker` 独立领取 `RUNNING` 记录。工作线程每五秒续租，恢复沿用原运行单、图版本、输入与资源绑定。资源版本变化时明确失败，避免同一运行混用两份模型或文档。
3. `StudentNodeJournal` 按节点实例恢复已提交结果。外部调用已开始且缺少结束记录时保留 `UNKNOWN`，具体规则见[停止与容量](workflow-stop-capacity.md)。
4. 各个 Lab 可从 `lab_run_queue_event` 按游标读取 SSE，每批最多 128 条。清理任务每分钟删除最多 5000 条已终结超过一小时的中继事件。运行单、节点证据和审计有独立的保存周期。

## 验证

在仓库根目录执行 `python scripts/runtime/local_environment.py chain queue metrics`。脚本使用隔离的 PostgreSQL、Redis、服务进程以及本地延迟接口和模型桩。观察回执、实际启动和审计确认三段时间，指标定义见[可观测性](workflow-run-observability.md)。
