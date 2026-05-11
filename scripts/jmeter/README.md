# JMeter 第六章测试说明

本目录脚本按论文正文《第6章 系统测试与分析》组织，其中 `6.4` 已调整为“主要高频接口性能测试”的口径。

## 对应关系

### 6.4 主要高频接口性能测试

正文 `6.4` 需要的 5 组高频接口，当前在 `agent-training-thesis-test-plan.jmx` 中对应为：

- `TG-Task List API`
- `TG-Workflow View API`
- `TG-Run Preflight API`
- `TG-Task Stats API`
- `TG-Standard Step Validate API`

这 5 组分别对应：

- 任务列表入口
- 学生进入任务后的工作流视图加载
- 点击运行前的预检
- 统计页聚合数据查询
- 标准演练步骤校验

另外保留了这些辅助线程组：

- `TG-Login API`
- `TG-Execution Trace List API`
- `TG-Dashboard Stats API`

它们可以作为补充采样使用，但正文表 `6-4` 回填时优先使用前面那 5 组。

### 6.4.2 课堂并发场景下的工作流运行链路测试

正文 `6.4.2` 不继续使用短接口压测计划，应单独使用：

- `agent-training-classroom-run-chain.jmx`

### 6.4.3 App Pool资源受限与复用能力测试

正文 `6.4.3` 用于验证池容量小于并发学生数时的槽位约束和复用能力，单独使用：

- `agent-training-app-pool-limited.jmx`

默认口径：

- 普通工作流 App Pool 槽位数：10 个
- 并发学生数：30 人
- 线程组通过同步定时器尽量同时发起运行请求
- 首轮遇到 `app_pool_queued`、`workflow_pool_exhausted` 或 `app_pool_unavailable` 后，按 3 秒间隔最多重试 12 次

运行前需要先在管理端或数据库中把 `workflow` 类型可用槽位限制为 10 个，并确认初始状态均为空闲。脚本会输出：

- `first_batch_allocated`：首轮成功分配数
- `first_batch_busy_or_queued`：首轮资源繁忙或排队数
- `final_completed`：最终完成运行数
- `actual_used_app_count`：测试过程中采样到的不同 app_id 数
- `max_busy_slots`：最大 busy 槽位数
- `reuse_count`：槽位复用次数，按 `final_completed - actual_used_app_count` 计算
- `concurrent_duplicate_assignments`：同一 app_id 并发重复占用次数
- `final_idle_count` / `final_busy_count`：结束后的槽位状态

## 默认环境

`agent-training-thesis-test-plan.jmx` 默认按本地测试环境设置：

- `protocol=http`
- `host=localhost`
- `port=8080`
- `api_prefix=/api`
- `default_mode=standard`

如果你需要改环境，直接修改测试计划里的用户变量即可。

## 鉴权方式

当前脚本保持每个线程组内部自动登录的稳定方案：

- 每个业务线程组内部都有自己的 `Once Only Login`
- 每个线程先调用 `/api/users/login`
- 从响应中提取 `$.data.token` 和 `$.data.userId`
- 后续请求自动带 `Authorization: Bearer ${auth_token}` 和 `X-User-Id: ${user_id}`

这样不需要单独准备 JWT 数据文件。

## 测试数据

默认数据文件：

- `test-data.example.csv`

字段：

- `username`
- `password`
- `task_id`
- `mode`
- `keyword`
- `page`
- `size`
- `graph_data_json`

其中：

- `task_id` 需要替换成真实任务 ID
- `graph_data_json` 如果要测步骤校验，建议换成真实工作流 JSON
- `mode` 默认建议使用 `standard`

## 并发口径

正文 `6.4` 建议直接按这三档采样：

- 10 并发
- 20 并发
- 50 并发

当前线程组默认使用：

- `LoopController.loops = -1`
- `Duration = 180s`

也就是更适合论文采数的持续压测口径。

## 结果记录

正文表 `6-4` 重点回填：

- `Average`
- `95% Line`
- `Throughput`
- `Error %`

CPU 和内存占用仍需要结合 `VisualVM / JConsole` 或系统监控手工记录。

## 建议执行顺序

1. 先跑 `TG-Login API`，确认账号和环境可用
2. 再跑 `TG-Task List API`
3. 再跑 `TG-Workflow View API`
4. 再跑 `TG-Run Preflight API`
5. 再跑 `TG-Task Stats API`
6. 最后跑 `TG-Standard Step Validate API`

如果你要补充附表，再额外跑：

- `TG-Execution Trace List API`
- `TG-Dashboard Stats API`

## 命令行示例

```powershell
jmeter -n `
  -t scripts/jmeter/agent-training-thesis-test-plan.jmx `
  -Jtest_data_file=D:/prog/agent-training/scripts/jmeter/test-data.csv
```

`6.5` 链路脚本示例：

```powershell
jmeter -n `
  -t scripts/jmeter/agent-training-classroom-run-chain.jmx `
  -Jtest_data_file=D:/prog/agent-training/scripts/jmeter/classroom-run-chain-data.csv
```

`6.4.3` 资源受限脚本示例：

```powershell
jmeter -n `
  -t scripts/jmeter/agent-training-app-pool-limited.jmx `
  -Jtest_data_file=D:/prog/agent-training/scripts/jmeter/app-pool-limited-data.csv `
  -Jsummary_output=D:/prog/agent-training/scripts/jmeter/app-pool-limited-summary.csv
```
