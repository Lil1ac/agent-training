# 静默重试机制 (Silent Retry Mechanism)

## 背景
在 Dify 服务集成中，我们经常遇到 401 Token 过期的情况。系统设计了自动刷新 Token 并重试的机制。
然而，当 Feign 的 `Retryer` 耗尽重试次数仍失败时，会抛出 `feign.RetryableException`。

## 机制说明
为了防止在重试过程中产生误导性的失败记录，我们在 `ExecutionServiceImpl` 中实施了"静默重试"策略。

### 核心逻辑
1. **捕获 RetryableException**：在执行工作流的主逻辑中，优先捕获 `feign.RetryableException`。
2. **"装死"处理**：
   - **不记录日志**：避免在日志中产生大量噪音。
   - **不更新状态**：不将 `ExecutionTrace` 更新为 `FAILED`。保持 `RUNNING` 状态或依赖事务回滚。
   - **直接抛出**：仅执行 `throw e;`，将异常向上层传递。

### 目的
- 确保在重试机制完全耗尽前，不会因为中间的临时失败而过早标记任务为失败。
- 允许上层（如 Controller 或全局异常处理器）决定最终的响应策略，或者触发数据库事务回滚（如果配置了事务）。

### 代码位置
- `dify-springcloud-demo/service-execution/service-execution-server/src/main/java/com/agent/training/execution/service/impl/ExecutionServiceImpl.java`

```java
} catch (RetryableException e) {
    // "装死"策略：静默重试机制
    throw e;
} catch (Exception e) {
    // 常规错误处理
    log.error(...);
    trace.setStatus("FAILED");
    updateById(trace);
    // ...
}
```
