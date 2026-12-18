# 后端开发手册

使用 JDK 17 和 Maven 3.6+。本地依赖、数据库初始化和启动顺序见[本地运行说明](../../docs/ops/本地运行说明.md)。开发和分支约定见 [AGENTS.md](../../AGENTS.md)。

## 选对接入点

Task 在发布时核验[平台工作流](../../docs/adr/ADR-003-independent-workflow.md)模板，Lab 在受理前再次编译学生的有效图并确认资源权限。

| 需求 | 入口 |
| --- | --- |
| 修改会话、脚本与第三方工具 | Lab 的 `runtime.student` 包，重点看 `Conversation`、`CodeSandbox`、`AgentTurns`、`McpToolRegistry` 和 `StudentNodeJournal` |
| 修改原生文档解析和归档 | 资源服务的 `nativeflow` 包、共用 `agent-training-runner-client` 和[隔离执行服务](../../workflow-runner/README.md) |
| 修改学生工作流、步骤或运行流程 | `service-lab` 的 `LabController`、`LabServiceImpl`、`LabWorkflowServiceImpl` |
| 修改节点字段、变量作用域或出口 | common 中的 `WorkflowCompiler`、`NodeBindings`、`RouteCoverage` 和[节点契约](../../docs/adr/ADR-004-native-node-coverage.md) |
| 修改原生调度、恢复或工具 | Lab 中的 `StudentWorkflowEngine`、`StudentProgram`、`WorkflowDag` 和 `StudentNodeJournal` |
| 修改平台模型或资料 | API 的 `NodeRuntimeClient` 和资源服务的 `DirectModelClient`、`NativeKnowledgeIndexer`、`NativeSearch` |
| 修改执行轨迹、节点快照或统计 | `service-execution` |
| 新增跨服务调用 | 在 `agent-training-api` 定义 Feign 接口和 DTO，参考已有的内部调用配置 |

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

单测使用 JUnit 5。用[集成验收脚本](../../scripts/runtime/README.md)检查六个服务、教师发布、图运行、自动评分和重放。生产变量和发布检查见[生产环境配置](../../docs/ops/生产环境部署说明.md)。

## 排查

| 现象 | 检查项 |
| --- | --- |
| 网关 404 | 路径是否为 `/agent/api/**`，目标路由是否存在 |
| 网关 503 | Nacos 中目标实例是否注册，配置组和命名空间是否一致 |
| 模型不可用或修订不匹配 | 核对资源服务 `WORKFLOW_MODEL_*` 配置、模型目录和图中绑定的模型名。原生索引需与资料、向量模型的修订匹配 |
| SSE 断开或长时间无事件 | 检查运行单、节点日志、代理缓冲和网关时限 |

调用链详见[工作流保存与执行](architecture/workflow-architecture.md)。
