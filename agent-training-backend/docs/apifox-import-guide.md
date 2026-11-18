# Apifox 联调

1. 在开发环境启动需要联调的服务，从服务端口访问 `/v3/api-docs` 获取 OpenAPI JSON。例如 Lab 为 `http://localhost:8084/v3/api-docs`。
2. 导入 JSON 后，将请求基地址设为 `http://localhost:8080/agent`。服务描述里的 Controller 路径以 `/api/` 开头，拼接后使用网关的 `/agent/api/` 前缀。
3. 对本地账号调用 `POST /agent/api/users/login`，请求体为 `username` 和 `password`。用响应 `data.token` 作为后续请求的 Bearer Token。
4. 联调 SSE 时给请求加 `Accept: text/event-stream`。检查响应的业务事件及终态，运行和停止入参见[标准演练](architecture/standard-training.md)。

Dify 私有运行时的独立验证见 [Dify 运行时](../../dify-snapshot-runtime/README.md)。
