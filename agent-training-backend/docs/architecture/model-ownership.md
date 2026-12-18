# 模型目录与调用边界

`service-resource` 通过 `ModelEndpoint` 读取服务端配置，`DirectModelClient` 负责调用。网页只接触平台模型标识，不需要保存上游地址或密钥。没有配置模型时目录为空，离线图仍可发布和执行。

| 使用方 | 接口或配置 | 约束 |
| --- | --- | --- |
| 前端 | `GET /agent/api/models/catalog/{type}` | 登录后读取 `llm`、`text-embedding` 或 `rerank` 的目录与默认选择 |
| Lab | `PlatformModelClient`、`NodeRuntimeClient` | 编译时按供应方和模型名取得绑定。执行前检查修订号，调用时传入主体、消息和允许的参数 |
| Task | `/internal/models/llm/default`、`/internal/models/llm/selection/{id}` | 生成任务使用平台已有模型，内部契约不下发密钥 |
| 知识库 | 向量模型 ID、检索节点的重排模型 | 变更嵌入模型后重建索引。向量和重排能力按目录分别检查 |

## 选择模型

- 华东师大使用 `ECNU_API_KEY`。默认对话模型为 `ecnu-plus`，也可选 `ecnu-max`。令牌只发往服务内固定的校方地址。
- 自定义端点按[本地运行说明](../../../docs/ops/本地运行说明.md)设置 `WORKFLOW_MODEL_URL` 和 `WORKFLOW_MODEL_NAME` 等变量。两组配置不能混用。
- 切换后重启资源服务，检查模型目录，并核对课程图的模型名和资料索引。模型目录有记录只代表已配置，实际可用性用一次请求验证。

## 验证

使用[隔离验收](../../../scripts/runtime/README.md)先验证目录、模型边界、索引和故障反馈。校方在线验收为单独命令，可能消耗账户配额。
