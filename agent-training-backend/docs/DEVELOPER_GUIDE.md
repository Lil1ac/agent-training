# 后端开发手册

使用 JDK 17 和 Maven 3.6+。本地依赖、数据库初始化和启动顺序见[本地运行说明](../../docs/ops/本地运行说明.md)。开发和分支约定见 [AGENTS.md](../../AGENTS.md)。

## 选对接入点

| 需求 | 入口 |
| --- | --- |
| 修改学生工作流、步骤或运行流程 | `service-lab` 的 `LabController`、`LabServiceImpl`、`LabWorkflowServiceImpl` |
| 修改 Dify 直调请求、超时或 SSE | `GraphSnapshotRunClient`、`LabWorkflowExecutionService` 和 [Dify API 扩展](../../dify-snapshot-runtime/README.md) |
| 调用 Dify Console 接口 | `com.dify.infra.console` 中的 SDK Client，SDK 负责 Cookie/CSRF |
| 调用 Dify 发布态或知识库接口 | `com.dify.infra.app` 中的 SDK Client，SDK 负责 API Key |
| 修改执行轨迹、节点快照或统计 | `service-execution` |
| 新增跨服务调用 | 在 `agent-training-api` 定义 Feign 接口和 DTO，参考已有的内部调用配置 |

Console SDK 的 Feign 和 Manager 由 Client 封装。扩展 Console 能力时在 SDK 内添加请求映射，并通过 Client 暴露业务所需方法。收到 401 时，`DifyFeignErrorDecoder` 可刷新凭据并产生 `AuthRefreshedException`，已接入该机制的 SDK 调用用新凭据重建请求。引擎私有入口的服务密钥由 `GraphSnapshotRunClient` 配置。

## 工程约定

- Java 源码使用 UTF-8、LF 和 4 空格缩进。为涉及状态变化、资源释放或协议兼容的逻辑添加注释。
- Entity 与 DTO 转换使用 MapStruct-Plus。分页使用 `PageResult<T>`，字段为 `items`、`total`、`page`、`pageSize`。
- 公共依赖版本由父 POM 管理。网关对外路径以 `/agent/api/` 开头，下游 Controller 使用 `/api/`。
- 日志用 SLF4J 记录业务 ID、状态和异常。凭据及用户输入输出按用途控制访问，避免出现在普通日志中。
- 按[错误响应规范](architecture/ERROR_HANDLING.md)传递业务错误，修改流式接口时同时核对状态码、SSE 业务错误和终止信号。

## 构建与验证

在 `agent-training-backend` 执行：

```powershell
mvn clean install
mvn -pl agent-training-service/service-lab,agent-training-service/service-execution -am test
```

单测使用 JUnit 5。跨服务和运行时行为在隔离环境验证。Dify 工作流、聊天流、文件、沙箱和模型的验证入口见 [Dify 运行时](../../dify-snapshot-runtime/README.md)。生产变量和发布检查见[生产环境配置](../../docs/ops/生产环境部署说明.md)。

## 排查

| 现象 | 检查项 |
| --- | --- |
| 网关 404 | 路径是否为 `/agent/api/**`，目标路由是否存在 |
| 网关 503 | Nacos 中目标实例是否注册，配置组和命名空间是否一致 |
| Dify 私有接口 401 | Lab 的运行时令牌与扩展 API 的服务密钥是否一致 |
| Dify 私有接口 404 | Lab 的运行时 URL 是否指向已加载扩展的 Dify API |
| Dify 返回 `runtime_workspace_unavailable` | 扩展 API 的工作区 ID 是否存在 |
| SSE 断开或长时间无事件 | 核对代理缓冲、网关和 Lab 时限，以及 Dify 上游日志 |

调用链详见[工作流保存与执行](architecture/workflow-architecture.md)。
