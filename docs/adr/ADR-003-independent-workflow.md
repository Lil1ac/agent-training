# ADR-003 平台工作流的编译与执行

接续 [ADR-002](ADR-002-workflow-engine.md)。所有任务使用同一条编译和执行链路。教师在任务里指定 `workflow` 或 `chat`，应用的服务配置决定可用能力。

列表、分类、提取和文档节点见 [ADR-004](ADR-004-native-node-coverage.md)，会话、脚本和工具见 [ADR-005](ADR-005-native-chat-sandbox-tools-documents.md)。[验证记录](../verification/workflow-platform.md)列出覆盖范围和复现入口。

## 先划清边界

```mermaid
flowchart LR
    E[Vue 画布与平台 DSL] --> T[Task 草稿和发布版本]
    E --> L[Lab 权限与准入]
    T --> C[公共编译器]
    L --> C
    C --> P[带类型和作用域的执行计划]
    P --> J[Lab 单协调者与节点日志]
    J --> R[本地纯函数与条件]
    J --> X[受控 HTTP 端点]
    J --> A[内部模型和资料接口]
    A --> M[模型供应商或本机模型]
    A --> K[平台文档与分段]
    J --> U[SSE 与执行审计]
    T --> G[隐藏用例]
    G --> P
```

- 教师确定发布版本，学员提交自己的图与输入。Task 和 Lab 共用同一个纯 Java 编译器。Lab 负责冻结、调度、停止、重放与审计。正式评测继续隔离隐藏输入及原卷。
- `service-resource` 负责资源目录、授权、凭据、模型请求、文件存储及知识检索。
- 校验和纯运算在进程内进行。供应商地址、HTTP 目标、方法、凭据、超时与响应上限归部署方。图中不接受任意 URL、认证头、重试策略或模型拼出来的新工具。脚本只在显式配置的隔离执行服务中运行。

## DSL 与编译

画布图直接包含 `nodes`、`edges`，可标明 `flowVersion: "training.flow/1"`。节点标识用 `id`，类型用 `data.type`，容器内节点只保存一个 `parentId`。变量引用用 `[节点 ID, 输出字段]`。边使用 `source`、`target` 和可选的 `port`。界面的选中和拖动状态不写入图。未知字段或未知节点类型在编译时被拒绝。

每个作用域先核对数量、唯一 ID、端口和环，再计算控制可达性、字段类型和数据依赖。条件控制边与变量引用分开，读取祖先不能使本应跳过的工作执行。分支汇合显式用变量聚合器选择有值的一路。子图只读外层已可见字段，外层只能读容器的声明输出。第一版允许一层容器，禁止图上的自由回边，允许在容器中使用条件。

| 操作 | 原生语义与取舍 |
| --- | --- |
| IF / ELIF / ELSE | 按声明顺序取首个匹配，支持分组的全部或任一条件。必须有兜底路径。未选路径无网络请求，汇合等待所有控制前驱确定 |
| Loop | 显式轮次上限，初始值、轮末状态更新和终止条件。状态只在本轮完成时整体前移。明确区分提前结束与达到上限 |
| Iteration | 输入数组按下标隔离。并行数有上限，结果按输入顺序还原，空数组不执行子图。失败停止后续提交，禁止吞错 |
| Tool | 本地纯函数或已注册的只读 MCP 工具声明名称、入参和出参，参数支持常量和上游引用。工具节点和 Agent 共用校验，拒绝未知名称与额外字段 |
| HTTP | 服务端注册固定端点，图只填端点标识和结构化参数。禁止动态主机、跳转、任意请求头。请求可能已发出时中断记为 UNKNOWN |
| Agent | 有界多轮模型决策。每轮选择工具调用、压缩内容回读或最终答案。限制可用工具、轮数、输入和观察长度，模型无权扩展能力。每次模型结果和工具观察分别有检查点 |

第一版在编译后展开有上限的执行实例，未命中实例不提交到线程池。静态上限使最坏执行量可在首次调用前检查。执行键区分节点、轮次、数组下标和 Agent 轮次。画布节点 ID 仍用于展示。所有子任务共享同一运行预算、租约和单图并行限制，工作线程不等待同一池内的子任务。已持久化输出可恢复，纯步骤可重算，外部请求结果未知时停止。避免在工具中藏第二个调度器。

运行事件用 `execution_metadata.instance` 配对同一实例的开始与结束。实时日志和历史轨迹均按提交顺序读取，用容器 ID 和下标归组交错完成的迭代项，并区分 Agent 的每次决策与工具观察。审计摘要中的 `engine` 表示引擎，`attempt` 表示本次运行单第几次被领取，`restored_nodes` 表示本次复用的已完成节点数。模型未返回完整用量时省略总 token 数，避免把未知用量记成零。多字段终点在页面和导出报告中保留全部字段。

## 运行约束

| 项目 | 约束 |
| --- | --- |
| 计算规模 | 每图最多 32 个画布节点、128 条边。单个作用域最多枚举 1024 种控制路径。静态展开最多 256 个执行实例，包含轮次屏障和 Agent 的动作与观察 |
| Loop | `loop_count` 为 1 至 32，缺省 10。进入一轮时读同一份状态。轮末按更新后的状态求值。互斥分支可以更新同一变量，同一路径不能重复赋值 |
| Iteration | `limit` 为 1 至 32，超限拒绝，默认 32。启用 `is_parallel` 后 `parallel_nums` 为 1 至 4。每项暴露 `item` 与从 0 开始的 `index`。迭代检索片段时，`item` 取该片段的 `content` 正文。输出按原顺序收集为标量数组 |
| 本地工具 | `text.split`、`text.join`、`text.trim`、`text.length`、`math.calculate`。模型只能选择图中明确授权的工具 |
| Agent | `max_steps` 为 1 至 6，画布新建为 3，省略时编译器取 4。每轮最多一个动作，最后一轮只接受最终答案。`context_bytes` 限制每轮消息正文，默认 32768，可选 4096 至 64000。返回 `text`、`steps`、`tool_calls`、`observation_reads`，后两项分别统计工具调用和[本地回读](ADR-007-agent-evaluation-and-replay.md#上下文与工具回读) |
| HTTP | 每个 Lab 至多注册 64 个无凭据端点。每次请求限 12 个固定名称的标量参数，JSON 不超过 8192 字节，超时 1 至 15 秒。仅接受 HTTPS，回环测试也允许 HTTP。禁止跳转，响应上限 64 KiB 且解码后不超过 64000 字符 |

在 Lab 的受信配置中登记端点。以下配置仅演示接入本机教学服务，需在对应地址另行提供服务。课堂验证脚本会独立创建临时服务并注入实际端口。

```yaml
workflow:
  http:
    endpoints:
      demo:
        url: http://127.0.0.1:18090/lesson
        method: POST
        parameters: [keyword]
        timeout-seconds: 3
```

画布只从 `GET /api/lab/workflow/capabilities` 得到名称、方法与参数名。GET 编码查询参数，POST 发送 JSON，返回 `status_code` 和 `body`。收到非跳转的错误状态码时由图做条件判断。端点定义参与运行绑定，修改后不能用于恢复原请求。网络异常后不自动重发。只登记可向所有学员开放的目标，不将内部管理接口作为教学端点。

[练习时长复核](../examples/independent-workflow.json)使用 `{"endpoint":"demo","arguments":{"keyword":{"ref":["expr","output"]}}}`。教学服务接受 `POST /lesson`，回传原样的 JSON 对象，例如 `{"keyword":"6 × 7"}`。只发送算式，练习主题留在图中。学员输入主题、每轮时长和轮数。迭代整理主题，循环累加时长并扣减剩余轮数。输入不合规时跳过 HTTP 与 Agent。输入有效时，Agent 调用计算器，系统并列展示两条路径的结果，方便学员核对。单独验证迭代和循环可使用[无模型示例](../examples/offline-workflow.json)。需要模型的示例使用 `platform / ecnu-plus`，见[模型接入](../ops/本地运行说明.md#华东师大模型)。如果切换模型，导入前把模型名改为当前资源目录中的名称。

## 设计依据

[Step Functions Choice](https://docs.aws.amazon.com/step-functions/latest/dg/state-choice.html) 的顺序选择和 [Inline Map](https://docs.aws.amazon.com/step-functions/latest/dg/state-map-inline.html) 的并行边界可用来确定条件与数组语义。本项目以数据库事件恢复单个节点，参考 [LangGraph 持久化](https://docs.langchain.com/oss/python/langgraph/persistence) 的已完成工作保存方式。工具交互借鉴 [ReAct](https://arxiv.org/abs/2210.03629) 与[函数调用协议](https://developers.openai.com/api/docs/guides/function-calling)，仅记录明确动作和结果，不要求模型给出思维过程。端点设计参见 [OWASP 服务端请求防护](https://cheatsheetseries.owasp.org/cheatsheets/Server_Side_Request_Forgery_Prevention_Cheat_Sheet.html)，由运维控制可信目的地并禁止重定向。
