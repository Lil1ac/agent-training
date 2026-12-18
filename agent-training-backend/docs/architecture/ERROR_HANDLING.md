# HTTP 与 SSE 错误响应

## JSON 接口

- `GlobalResponseAdvice` 将普通 Controller 返回值包装成 `ApiResponse`。标注 `@NoWrap`、返回 `ResponseEntity` 或已返回 `ApiResponse` 的接口有各自的处理方式。
- `GlobalExceptionHandler` 将异常转换成 `ApiResponse`。数字字段 `code` 位于 JSON 体中，业务语义码在 `error.code`。调用方应同时检查 HTTP 状态和响应体。
- 使用 `FeignInnerConfig` 的内部调用在客户端解包 `data`，非成功响应按数字 `code` 和 `message` 还原异常。需要跨服务保留业务语义码时，应核对对应接口的解码行为。

## SSE 运行接口

`LabController.sseResponse` 把流中的业务异常映射为 `error` 事件，保留 `data.code` 和 `data.message`。客户端先检查 HTTP 状态和 Content-Type。收到 `run_receipt` 后记住 `runId`，以终态事件或运行查询结果为准。

`workflow_running` 表示同一学员已有运行。`runtime_busy` 表示容量已满。外部调用的结果无法确认时显示 `UNKNOWN`，不要自动重发同一张图。
