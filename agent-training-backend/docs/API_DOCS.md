# Dify 应用管理 API

请求通过网关 `http://localhost:8080/agent/api/app/` 进入 `service-dify-admin`。调用时使用平台登录的 Bearer Token。应用管理由 Console SDK 完成，生成的 Dify API Key 用于该应用的发布态接口。

| 方法和网关路径 | 请求 | 结果 |
| --- | --- | --- |
| `GET /agent/api/app/app-list-page` | `page`、`pageSize`、可选 `keyword` | 分页的应用列表 |
| `POST /agent/api/app/create` | JSON，包含 `name`、`mode`、可选 `description` | 应用信息，含 `id` |
| `POST /agent/api/app/api-key` | JSON，包含 `appId`、可选 `name` | API Key 信息，密钥字段为 `token` |

创建应用请求示例：

```json
{
  "name": "课程示例",
  "mode": "workflow",
  "description": "用于发布态接口联调"
}
```

外部 JSON 响应由平台包装，成功时读取 `data`。教学图直调的启动和服务密钥见 [Dify 运行时配置](../../dify-snapshot-runtime/README.md)。
