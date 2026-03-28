# 微服务架构与 Feign 边界 — 毕设模块详述

#Agent实训 #微服务 #SpringCloud #毕业论文

## 1. 模块定位

本模块描述 **Agent 实训平台后端** 的多服务划分、**OpenFeign** 调用边界、**agent-training-api** 契约层职责，以及与 **网关、lab、common** 的关系。论文中对应 **「系统总体设计」「接口设计」「模块划分」**。

## 2. 设计哲学

- **痛点**：单体难以按团队与容量独立演进；服务间若直接依赖实现类会导致编译耦合与循环依赖。
- **目标**：每个可部署单元职责清晰；跨服务调用只依赖 **稳定的 API 模块（DTO + Feign 接口）**；依赖方向严格单向。
- **与 Dify 的关系**：Dify 是 **外部平台**；业务微服务通过 **专用 SDK / WebClient** 访问 Dify，与 **内部 Feign**（user/task/execution）分层。

## 3. 典型服务职责（论文表述用）

| 逻辑服务名 | 职责摘要 | 与毕设叙述的关系 |
|------------|----------|------------------|
| gateway | 统一入口、路由、鉴权、限流（具体以部署为准） | 写「前后端分离 + API 网关」 |
| agent-service-user | 用户、权限相关；审计上报接口 | 写「用户与审计子系统」 |
| agent-service-task | 任务定义、模板图、任务配置 | 写「教学任务管理」 |
| agent-service-execution | 执行追踪、节点快照、与运行历史查询 | 写「实验过程留痕与可追溯」 |
| agent-service-lab | 学生工作台：**标准演练、自由实验、App 池、草稿同步、语音、工作流编排** | 通常作为 **核心业务服务** 重点写 |
| agent-service-dify-admin | Dify 管理侧适配（若启用） | 写「运维/管理面扩展」 |

实际进程名与 `bootstrap.yml` / K8s 部署一致，论文中可附一张 **部署图** 与本文 **逻辑拓扑** 对照。

## 4. agent-training-api 中的 Feign 客户端（详表）

模块路径：`agent-training-backend/agent-training-api`。以下接口均带 `FeignInnerConfig`，支持内部调用时的 **X-Inner-Action** 等行为（详见仓库 `ERROR_HANDLING.md`）。

| 接口 | `@FeignClient` name | path 前缀 | 主要职责方法（示例） | 典型调用方 |
|------|---------------------|-----------|----------------------|------------|
| `ExecutionClient` | `agent-service-execution` | `/api/executions` | `saveTrace`、`getTrace`、`saveSnapshot`、`listSnapshots` | lab 写/读执行追踪 |
| `TaskClient` | `agent-service-task` | `/api/task` | 任务 CRUD、按 ID 查询任务 DTO | lab 加载任务与 Dify 配置 |
| `UserClient` | `agent-service-user` | `/api/users` | 用户查询等 | 多服务 |
| `AuditClient` | `agent-service-user` | `/api/audit` | 审计事件上报 | task、execution、lab 等 |
| `DifyAdminClient` | `agent-service-dify-admin` | `/api/app` | 管理侧 App 操作（若使用） | 管理流 |

**论文写作提示**：用一张表归纳 Feign 即可，不必粘贴全部方法签名；细节引用仓库 Java 接口文件。

## 5. lab 与 Dify SDK 的「第二层客户端」

除 `agent-training-api` 外，**service-lab** 还通过 `@EnableFeignClients` 扫描 **Dify 基础设施 SDK**（如 console 侧 `DifyWorkflowClient` 等）。论文中建议明确：

- **业务域 Feign**：兄弟微服务之间，走统一 `ApiResponse` 与内部 Header 约定。
- **Dify SDK**：对接外部产品 API，**不参与** `agent-training-api` 的模块依赖图，避免把外部契约塞进内部 API 模块。

## 6. 依赖方向与无环约定

```mermaid
flowchart TB
  subgraph impl [service实现层]
    Lab[service_lab]
    TaskSvc[service_task]
    ExecSvc[service_execution]
    UserSvc[service_user]
  end
  subgraph api [agent_training_api]
    FeignInt[Feign_interfaces_and_DTOs]
  end
  subgraph common [agent_training_common]
    Resp[ApiResponse_GlobalAdvice_Exception]
  end
  Lab --> FeignInt
  TaskSvc --> FeignInt
  ExecSvc --> FeignInt
  FeignInt -.->|运行时调用| UserSvc
  FeignInt -.->|运行时调用| TaskSvc
  FeignInt -.->|运行时调用| ExecSvc
  impl --> common
  api --> common
```

**不变式（可写入论文）：**

- `agent-training-api` **不依赖** 任一 `service-*` 实现模块。
- 实现模块依赖 **`api + common`**，形成 **`service-* → api → common`**，从编译期消除模块环。

## 7. 统一响应、业务错误码与 TraceId

- **`ApiResponse`**：`code`（HTTP 语义，如 400/404/503）、`status`、`message`、`data`；业务错误可带嵌套 **`error.code`（字符串语义码）** 与 `error.message`，便于前端与 [[app-pool-design-and-optimization]] 中的 **PoolErrorCodes** 对齐。
- **`BusinessException`**：区分 **HTTP 状态 `getCode()`** 与 **语义 `getErrorCode()`**（见 common 模块实现）。
- **`GlobalExceptionHandler`**：统一捕获并写日志；日志中带 **MDC `traceId`**。
- **`TraceIdFilter`（lab）**：生成或透传 **`X-Trace-Id`**，写入 MDC 并 **回写响应头**，支撑排障与论文中「可观测性」表述。

## 8. 与网关、前端的请求路径（概念）

```mermaid
sequenceDiagram
  participant Browser
  participant GW as Gateway
  participant Lab as service_lab
  participant Task as service_task

  Browser->>GW: HTTPS /api/lab/...
  GW->>Lab: 路由到 lab
  Lab->>Task: Feign TaskClient
  Task-->>Lab: TaskDTO
  Lab-->>Browser: ApiResponse 或 SSE
```

## 9. 技术亮点（小结）

- 契约集中、实现解耦、依赖单向。
- 内部 Feign 与外部 Dify SDK 分层，边界清晰。
- 语义错误码 + TraceId 支撑教学场景下的 **排障与前后端联调**。

## 相关笔记

- [[工作流DSL与Dify同步]]
- [[app-pool-design-and-optimization]]
- [[00-MOC-项目文档总览]]

## 仓库权威参考

- `agent-training-backend/docs/architecture/workflow-architecture.md`（含微服务与 Dify 相关章节）
- `agent-training-backend/docs/architecture/ERROR_HANDLING.md`
- `agent-training-backend/docs/architecture/teaching-gateway.md`
