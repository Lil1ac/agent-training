# 微服务异常处理与响应规范 (Error Handling & Response Standards)

## 1. 核心理念
为了解决微服务架构中"外部接口需要统一格式，内部调用需要原始对象"的矛盾，同时保证业务异常在服务间透传时的透明性，我们采用了一套双模式响应处理机制。

## 2. 响应处理双模式 (Dual-Mode Response)

### 2.1 外部调用模式 (External Mode)
- **触发条件**：常规前端请求（无特殊 Header）。
- **成功响应**：`GlobalResponseAdvice` 自动将 Controller 返回的业务对象包装为 `ApiResponse.success(data)`。
- **异常响应**：`GlobalExceptionHandler` 捕获异常，返回 HTTP 500 状态码，Body 为 `ApiResponse.error(code, message)`。

### 2.2 内部调用模式 (Internal Mode)
- **触发条件**：请求头包含 `X-Inner-Action: true`。
- **配置实现**：`FeignInnerConfig` 为所有 Feign Client 自动注入该 Header。
- **成功响应**：`GlobalResponseAdvice` 检测到 Header，跳过自动包装，直接返回原始业务对象（DTO）。
- **异常响应**：`GlobalExceptionHandler` 依然返回 HTTP 500 + `ApiResponse` JSON（为了保持 HTTP 协议语义）。

## 3. 异常透传机制 (Exception Propagation)

### 3.1 问题背景
Feign 默认将 HTTP 500 响应视为系统错误，抛出 `FeignException`，导致调用方难以提取具体的业务错误码（如 `TASK_NOT_FOUND`）。

### 3.2 解决方案：FeignInnerErrorDecoder
我们在 `common` 模块实现了自定义错误解码器 `FeignInnerErrorDecoder`，并注册到 `FeignInnerConfig` 中。

**工作流程**：
1. Feign Client 收到 HTTP 500 响应。
2. `FeignInnerErrorDecoder` 拦截响应。
3. 读取响应体（JSON），尝试解析为 `ApiResponse` 对象。
4. 如果解析成功且 `status` 为 `error`：
   - 提取 `error.code` 和 `error.message`。
   - 重新抛出 `BusinessException(code, message)` 或 `DifyException`。
5. 调用方 Service 就像调用本地方法一样，捕获到具体的 `BusinessException`。

### 3.3 代码示例

**服务提供方 (Provider)**:
```java
// Controller
public UserDTO getUser(String id) {
    if (user == null) {
        throw new BusinessException("USER_NOT_FOUND", "User not found");
    }
    return user;
}
```

**服务消费方 (Consumer)**:
```java
// Service
try {
    UserDTO user = userClient.getUser(id);
} catch (BusinessException e) {
    if ("user_not_found".equals(e.getErrorCode())) {
        // 能够精确处理业务异常（语义码见 BusinessException#errorCode）
        handleUserNotFound();
    }
}
```

## 4. 关键组件
- **`GlobalResponseAdvice`**: 负责条件式响应包装。
- **`FeignInnerConfig`**: 负责注入 Header 和注册 Decoder。
- **`FeignInnerErrorDecoder`**: 负责将 HTTP 500 错误还原为 Java 异常。

## 5. SSE / 流式接口的业务异常处理

SSE 接口与普通 JSON 接口的异常处理边界不同。流式运行接口通常声明 `produces = text/event-stream`，前端也会带上 `Accept: text/event-stream`。如果业务异常直接冒泡到 `GlobalExceptionHandler`，后者会尝试返回 `ApiResponse` JSON；在客户端只接受事件流的情况下，Spring MVC 可能抛出 `HttpMediaTypeNotAcceptableException`，导致前端拿不到真正的业务错误码。

因此流式 Controller 必须在 SSE 响应内部消化可预期业务异常：

- 对 `BusinessException` 使用 `onErrorResume` 转为 `ServerSentEvent`。
- 事件名统一为 `error`。
- `data` 中保留机器可读 `code` 与用户可读 `message`。
- 前端 SSE 封装收到 `event:error` 后，将其还原为 rejected error，并保留 `err.code` 与 `err.response.data.error.code`。

示例：

```text
event: error
data: {"event":"error","code":"app_pool_queued","message":"执行环境繁忙，已进入队列"}
```

`app_pool_queued` 是 App 池耗尽后进入 Redis 等待队列的可恢复状态，不应改写为通用 500，也不应只记录日志。前端拿到该语义码后会订阅 `/api/lab/pool/queue/subscribe`，等待 `slot_available` 通知后自动重试。
