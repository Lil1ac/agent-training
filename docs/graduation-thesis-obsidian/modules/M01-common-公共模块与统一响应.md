# M01：agent-training-common（公共模块与统一响应）

#Agent实训 #模块详解 #SpringBoot

---

## 一、设计背景

在微服务拆分后，若各服务自行约定 HTTP 响应形状，会出现：

1. **前端适配成本高**：有的接口返回裸 DTO，有的返回 `{ code, data }`，有的错误时返回 HTML 或空体，Axios 拦截器无法统一处理。
2. **服务间调用语义不清**：Feign 遇到 HTTP 500 默认抛 `FeignException`，调用方难以区分「业务可预期失败」（如任务不存在）与「基础设施故障」。
3. **监控与国际化困难**：没有稳定的 **机器可读错误码**（`errorCode`），日志聚合与前端文案映射都依赖字符串匹配。

**`agent-training-common`** 作为全后端依赖的 **最小公共内核**，提供统一响应模型、全局异常处理、Feign 内部调用约定及池相关错误码常量，使「对外浏览器 API」与「对内 Feign API」在 **同一套错误语义** 下工作。

**仓库路径**：`agent-training-backend/agent-training-common/`

---

## 二、设计目标与原则

| 目标 | 做法 |
|------|------|
| 对外 JSON 形状稳定 | `ApiResponse<T>` + `GlobalResponseAdvice` 自动包装 |
| 对内避免双重解包 | `X-Inner-Action: true` 时跳过包装，直接返回 DTO |
| 业务失败可编程处理 | `BusinessException(errorCode, message)` + `ApiResponse.ErrorPayload` |
| 跨服务异常可还原 | `FeignInnerErrorDecoder` 解析 JSON 再抛 `BusinessException` |
| 池场景前后端一致 | `PoolErrorCodes` 与前端 `poolErrorCodes.ts` 对齐 |

**原则**：common 模块 **不引用** 任何 `service-*` 或具体业务包，保持依赖方向单向（服务 → common）。

---

## 三、统一响应模型 `ApiResponse<T>`

### 3.1 字段语义

**类**：`com.agent.training.common.model.ApiResponse`

| 字段 | 类型 | 说明 |
|------|------|------|
| `code` | int | 常与 HTTP 状态一致，成功多为 200 |
| `status` | String | `success` / `error` |
| `message` | String | 给人看的摘要信息 |
| `data` | T | 成功时的业务体；失败时多为 null |
| `error` | ErrorPayload | 失败时携带 `code` + `message`（业务错误码） |

`ErrorPayload` 与前端约定的 `error.code` 对齐，例如 `TASK_NOT_FOUND`、`app_pool_unavailable`。

### 3.2 工厂方法（论文可摘录）

- `success(T data)` / `success()`：标准成功。
- `error(int code, String message)`：通用错误（无嵌套 error 码场景）。
- `businessError(int httpCode, String errorCode, String message)`：**HTTP 层状态**与**业务 errorCode** 分离，便于网关与前端分支。

### 3.3 浏览器侧成功响应示例

```json
{
  "code": 200,
  "status": "success",
  "message": "Success",
  "data": { "taskId": "…", "title": "…" },
  "error": null
}
```

### 3.4 浏览器侧业务失败示例

```json
{
  "code": 500,
  "status": "error",
  "message": "任务不存在",
  "data": null,
  "error": {
    "code": "TASK_NOT_FOUND",
    "message": "任务不存在"
  }
}
```

---

## 四、双模式响应：外部调用 vs 内部 Feign

### 4.1 外部模式（无特殊 Header）

- **触发**：普通浏览器 / Postman 请求。
- **成功**：Controller 返回 `UserDTO` → `GlobalResponseAdvice` 包装为 `ApiResponse.success(dto)`。
- **失败**：抛 `BusinessException` → `GlobalExceptionHandler` → HTTP 500（或约定码）+ 上节 JSON。

### 4.2 内部模式（`X-Inner-Action: true`）

- **触发**：Feign 客户端由 `FeignInnerConfig` 自动注入该头。
- **成功**：跳过 `ApiResponse` 包装，响应体 **直接为 DTO JSON**，减少消费者一次 `.data` 解包。
- **失败**：仍为 `ApiResponse` 形态 JSON，由 **`FeignInnerErrorDecoder`** 解析并转为 `BusinessException`，使 Lab 调 Task 时代码写法接近本地方法调用。

```mermaid
sequenceDiagram
  participant FE as Browser
  participant S1 as ServiceA_Controller
  participant S2 as ServiceB_viaFeign
  FE->>S1: GET /api/foo (no inner header)
  S1-->>FE: ApiResponse wrapper
  S1->>S2: Feign + X-Inner-Action true
  S2-->>S1: raw DTO or error JSON
```

---

## 五、全局异常处理 `GlobalExceptionHandler`

集中处理：

- **`BusinessException`**：映射为统一 JSON，带上 `error.code`。
- **参数校验**（如 `@Valid`）：返回 400 或统一 500 + 可读 message（以实际实现为准）。
- **未捕获异常**：避免栈信息直接暴露给前端，同时 **log.error** 带 traceId（若与 [[M04-gateway-服务网关]] / TraceIdFilter 配合）。

**论文点**：「横切关注点外移」——Controller 不写 try-catch 业务模板代码。

---

## 六、`FeignInnerErrorDecoder` 工作流程

1. Feign 收到 HTTP 500。
2. 读取 Body，尝试反序列化为 `ApiResponse`。
3. 若 `status == error` 且存在 `error.code`：构造 `BusinessException(error.getCode(), message)`。
4. 否则按系统错误处理或包装为通用异常。

**解决的问题**：避免调用方只拿到 `FeignException` 而无结构化 `TASK_NOT_FOUND`。

---

## 七、`PoolErrorCodes` 与前端对齐

App 池相关错误（耗尽、排队、不可用等）在后端定义为 **常量类**，前端维护 **`POOL_ERROR_CODES` Set** 或等价结构，用于：

- 统一弹窗文案（「执行环境繁忙」+ 退避重试，见 [[M09-lab-pool-应用池与并发/设计与优化-长文]] 4.8 节）。
- 与 Prometheus 告警规则中的 label 或日志关键字协同（若部署了观测栈）。

论文可列一张 **前后端错误码对照表**（从仓库 `PoolErrorCodes.java` 与 `poolErrorCodes.ts` 摘取）。

---

## 八、边界与非目标

| 内容 | 说明 |
|------|------|
| 业务实体 | 不在 common；在各 service 的 entity 包 |
| 安全认证主逻辑 | 不在 common；在 gateway / user / 各服务 Security 配置 |
| Dify 调用 | 在 infrastructure + lab，common 仅提供异常/响应工具 |

---

## 九、与论文章节的对应关系

- **「系统实现-统一接口规范」**：第三节 + 第四节双模式。
- **「关键技术-微服务通信」**：第六节 Feign 错误透传。
- **「测试」**：可设计用例：带/不带 `X-Inner-Action` 的契约测试。

---

## 十、仓库延伸阅读

- `agent-training-backend/docs/architecture/ERROR_HANDLING.md`
- `com.agent.training.common.model.ApiResponse`
- `com.agent.training.common.exception.GlobalExceptionHandler`（及 `BusinessException`）
- `com.agent.training.common.feign.FeignInnerErrorDecoder`、`FeignInnerConfig`（包路径以仓库为准）

---

## 十一、`GlobalResponseAdvice` 行为细化（实现级）

| 条件 | 行为 |
|------|------|
| 返回类型为 `void` 或已带 `ResponseEntity` 特殊处理 | 以实际 `@ControllerAdvice` 实现为准，可能不再二次包装 |
| 返回 `ApiResponse` 本身 | 需避免 **双重包装**（若项目已做排除，论文可写「防重入」） |
| SSE / 流式 | 通常 **不走** 统一包装，由 Controller 直接写 `Flux`/`ResponseEntity` |

答辩时可准备：**「为何标准演练 Controller 仍手动设 SSE 头」**——流式响应与 JSON 包装互斥。

---

## 十二、与单体应用的对比（论文「改进」节）

| 维度 | 单体 | 本 common 方案 |
|------|------|------------------|
| 错误返回 | 各 Controller 不一致 | 全局 Handler + 统一 JSON |
| 服务间调用 | 本地异常直接抛出 | Feign + ErrorDecoder 还原业务码 |
| 演进 | 改一处全局编译 | common 升级版本，各服务同步依赖 |

---

## 十三、TraceId / 请求关联（若已启用）

`service-lab` 等模块中的 **`TraceIdFilter`**（或等价）将 **MDC** 与 **`X-Trace-Id`** 关联，`GlobalExceptionHandler` 打日志时带上 **同一 traceId**，便于 **跨服务 grep**。与网关 **Propagation** 配合时，论文可画「一条用户请求 id 贯通网关→lab→task」示意图。

**仓库锚点**：`com.agent.training.lab.common.web.TraceIdFilter`（以实际包名为准）

---

## 十四、分页与其它工具类

若 common 中含 **分页模型**（如统一 `PageResult`）、**工具日期/ID**，论文可单列 **「公共子域」** 小节，强调 **避免各服务复制粘贴**。

---

## 十五、常见踩坑与排障

| 现象 | 可能原因 |
|------|----------|
| Feign 拿到 200 但反序列化失败 | 内部模式返回非 DTO 或字段类型与 DTO 不一致 |
| 前端永远进 catch | 拦截器把业务 500 当异常抛出，需读 `error.code` |
| 池错误码不触发重试 | 前端 Set 与后端常量拼写不一致 |

---

## 十六、测试清单（可附于论文「测试用例」）

1. 外部 GET：响应顶层含 `status: success` 与 `data`。
2. Feign 调用 task 不存在：消费者 catch `BusinessException` 且 `getCode()` 为约定值。
3. 去掉 `X-Inner-Action` 模拟配置错误：集成测试应失败或返回包装形态与预期不符。
