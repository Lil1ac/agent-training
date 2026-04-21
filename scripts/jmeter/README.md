# JMeter 论文测试脚本说明

本目录提供一套适合论文第6章采数的 JMeter 压测脚本。

## 文件说明

- `agent-training-thesis-test-plan.jmx`
  - 主测试计划
  - 每个线程组先自动登录，再动态提取 `token` 和 `userId`
- `test-data.example.csv`
  - 参数模板
  - 需要替换为你自己的账号、密码、任务 ID

## 默认覆盖接口

- `POST /api/users/login`
- `GET /api/task/list`
- `GET /api/execution-trace/list`
- `GET /api/execution-trace/dashboard-stats`
- `POST /api/lab/standard/step/validate`

## 设计方式

每个线程组都采用相同模式：

1. 读取 CSV 中的测试账号
2. 调用登录接口
3. 从响应 JSON 中提取：
   - `$.data.token`
   - `$.data.userId`
4. 在后续请求头中自动带上：
   - `Authorization: Bearer ${auth_token}`
   - `X-User-Id: ${user_id}`
5. 调用目标接口

这种方式适合论文采数，因为：

- 不需要手工准备固定 token
- 每个线程组都能独立运行
- 便于分别统计不同接口的响应指标

## 使用前需要修改的内容

### 1. 修改 CSV 数据

把 `test-data.example.csv` 复制一份，或直接修改其中内容：

- `username`
- `password`
- `task_id`

其中：

- `task_id` 必须替换成真实任务 UUID
- `graph_data_json` 如果你要测步骤校验接口，建议替换成真实的 `graphData` JSON

如果 `graph_data_json` 保持 `{}`，脚本仍然能发请求，但业务上可能无法通过真实步骤校验。这种情况下更适合做“接口链路与负载”测试，不适合作为“步骤校验功能通过”的证据。

### 2. 修改主机配置

在 JMeter 中打开 `agent-training-thesis-test-plan.jmx` 后，检查测试计划中的变量：

- `protocol`
- `host`
- `port`
- `api_prefix`

默认值为：

- `protocol=http`
- `host=localhost`
- `port=8080`
- `api_prefix=/api`

如果你通过前端代理访问，可能需要改成：

- `port=5173`
- `api_prefix=/agent/api`

## 并发建议

论文测试建议按以下档位执行：

- 10 并发
- 20 并发
- 50 并发
- 必要时 100 并发

每个线程组都可以单独修改：

- `Number of Threads`
- `Ramp-Up Period`
- `Loop Count`

推荐初始配置：

- 线程数：10
- Ramp-Up：10
- Loop：10

后续再改成 20、50、100 进行多轮测试。

## 结果采集

脚本中已经默认放入以下监听器：

- `View Results Tree`
- `Summary Report`
- `Aggregate Report`

论文中重点记录这些指标：

- `Average`
- `95% Line`
- `Throughput`
- `Error %`

## 建议测试顺序

1. 先单独跑 `TG-Login API`
   - 确认登录成功
2. 再跑 `TG-Task List API`
   - 确认 token 提取和鉴权正常
3. 再跑 `TG-Execution Trace List API`
4. 再跑 `TG-Dashboard Stats API`
5. 最后跑 `TG-Standard Step Validate API`

## 与论文第6章对应关系

- `TG-Login API`、`TG-Task List API`
  - 可用于论文表6-7中的基础接口性能记录
- `TG-Dashboard Stats API`
  - 可用于论文中的统计接口性能和压力测试
- `TG-Execution Trace List API`
  - 可用于运行记录查询接口性能测试
- `TG-Standard Step Validate API`
  - 可用于标准演练步骤校验接口性能测试

## 注意事项

- 不要直接在论文里写“高并发性能优异”之类结论。
- 更稳妥的写法是：
  - “在中低并发教学场景下运行稳定”
  - “统计类接口在较高并发下响应时间上升明显”
  - “系统能够满足实验教学场景下的基本使用需求”

如果你下一步要我继续，我可以直接帮你补第二版：

1. 增加 `dashboard-stats/batch` 批量统计接口线程组
2. 增加 `teacher/executions` 教师端分页查询线程组
3. 增加一个专门导出 CSV 结果的版本
