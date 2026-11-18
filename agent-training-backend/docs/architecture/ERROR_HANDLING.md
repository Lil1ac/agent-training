# HTTP 与 SSE 错误响应

## JSON 接口

- `GlobalResponseAdvice` 将普通 Controller 返回值包装成 `ApiResponse`。标注 `@NoWrap`、返回 `ResponseEntity` 或已返回 `ApiResponse` 的接口有各自的处理方式。
- `GlobalExceptionHandler` 将异常转换成 `ApiResponse`。数字字段 `code` 位于 JSON 体中，业务语义码在 `error.code`。调用方应同时检查 HTTP 状态和响应体。
- 使用 `FeignInnerConfig` 的内部调用在客户端解包 `data`，非成功响应按数字 `code` 和 `message` 还原异常。需要跨服务保留业务语义码时，应核对对应接口的解码行为。

## SSE 运行接口

`LabController.sseResponse` 将流中的 `BusinessException` 映射为 SSE `error` 事件，并保留 `data.code` 和 `data.message`。Dify 私有运行时也可能直接返回含 `event` 的 JSON 数据。例如容量不足时：

```text
data: {"event":"error","code":"runtime_busy","message":"图引擎当前并发已满"}
```

`workflow_running` 表示该学生已有运行，`runtime_busy` 表示运行时容量不足。Lab 将运行时限到期映射为 `graph_engine_timeout`。客户端读取 SSE 终态和错误事件来判断执行结果。
