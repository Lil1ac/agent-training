# agent-training-backend

Agent 学习平台 Java 后端。使用 Java 17、Spring Boot 3.2、Spring Cloud 2023、Nacos、MyBatis-Plus、MapStruct-Plus、PostgreSQL 和 Redis。

原生工作流的多轮聊天使用 Lab 运行单维护消息链。Lab 负责代码和 MCP，资源服务负责模型、文档和检索。运行配置与独立示例见[工作流扩展](../docs/adr/ADR-005-native-chat-sandbox-tools-documents.md)和[隔离执行服务](../workflow-runner/README.md)。

## 模块

| 模块 | 职责 |
| --- | --- |
| `agent-training-common` | 通用响应、分页、鉴权、平台工作流编译及事件解析 |
| `agent-training-api` | 微服务间 Feign 接口及 DTO |
| `agent-training-infrastructure` | 脚本与文档隔离服务客户端 |
| `agent-training-service` | 网关及业务服务 |

| 服务 | 本地端口 | 职责 |
| --- | --- | --- |
| `service-gateway` | 8080 | 鉴权、路由及 SSE 转发 |
| `service-task` | 8081 | 练习任务、任务版本、公开测试目录与发布 |
| `service-execution` | 8083 | 执行轨迹、节点快照和统计 |
| `service-lab` | 8084 | 工作流、学习进度、自主参加测试、自动评测、核分和实时排名 |
| `service-user` | 8086 | 认证、操作审计与个人通知收件箱 |
| `service-resource` | 8088 | 模型调用、文件与资料管理、索引和检索 |

## 提交后的处理

Task 固定[公开测试的题目版本](docs/architecture/exam-leaderboard.md)，Lab 绑定答卷与成功运行，按[评测并发上限](docs/architecture/standard-training.md#隐藏用例的集群槽位)领取隐藏用例并核分。交卷和评测结果经 RabbitMQ 投递到 User。查不到通知时，依次检查 Lab 待发表、消息队列和 User 收件箱，详见[通知与审计](docs/architecture/workflow-run-reliability.md#交卷与评测结果通知)。

## 启动与构建

按[本地运行说明](../docs/ops/本地运行说明.md)启动依赖、初始化平台库并启动服务。Lab 执行[平台工作流](../docs/adr/ADR-003-independent-workflow.md)，对外请求统一经过网关 `/agent/api/**`。

在本目录执行以下命令构建各模块，或只构建 Lab 及其依赖。

```powershell
mvn clean install
mvn -pl agent-training-service/service-lab -am test
```

详见 [后端文档索引](docs/README.md) 和 [工作流保存与执行](docs/architecture/workflow-architecture.md)。
