# agent-training-backend

基于 Spring Cloud 与 Dify 的 Agent 教学/实训后端，采用 Maven 多模块 + 微服务架构。

## 技术栈

- **Java 17**、**Spring Boot 3.2**、**Spring Cloud 2023**
- **Spring Cloud Alibaba**（Nacos 服务发现与配置）
- **MyBatis-Plus**、**MapStruct-Plus**、**PostgreSQL**
- **Dify**：Console API（Cookie/CSRF）与发布态 Service API（API Key）双通道

## 模块结构

| 模块 | 说明 |
|------|------|
| `agent-training-common` | 公共实体、工具、分页模型等 |
| `agent-training-infrastructure` | Dify 对接：Console SDK + 发布态 SDK |
| `agent-training-api` | 服务间 API 定义（Feign Client、DTO） |
| `agent-training-service` | 6 个微服务（见下表） |

### 微服务与端口（本地）

| 服务 | 应用名 | 端口 | 说明 |
|------|--------|------|------|
| service-gateway | agent-gateway | 8080 | 网关，统一入口 |
| service-task | agent-service-task | 8081 | 任务仓库、Dify 应用管理 |
| service-execution | agent-service-execution | 8083 | 执行审计、轨迹 |
| service-lab | agent-service-lab | 8084 | 学生工作流、自由实验（EXPERIMENT）、标准演练（STANDARD） |
| service-user | agent-service-user | 8086 | 用户、审计 |
| service-dify-admin | agent-service-dify-admin | 8088 | Dify 控制台能力（应用 CRUD、知识库等） |

## 环境要求

- JDK 17+
- Maven 3.6+
- Nacos（默认 `127.0.0.1:8848`，可通过环境变量 `NACOS_SERVER` 覆盖）
- PostgreSQL、Redis（Console SDK 认证缓存等）

## 快速开始

1. 启动 Nacos，保证 `NACOS_SERVER` 可访问。
2. 配置各服务 `bootstrap.yml` / Nacos 中的数据库、Redis、Dify 相关配置。
3. 按需启动各服务（或通过 IDE 运行各 `*Application`）。
4. 网关入口：`http://localhost:8080`，例如：
   - 应用管理：`/api/app/**`
   - 知识库：`/api/knowledge/**`
   - 任务：`/api/task/**`
   - 学生工作流 / 自由模式：`/api/student-workflow/**`、`/api/workflow/**`、`/api/free-mode/**`
   - 标准演练：`/api/standard-training/**`
   - 执行审计：`/api/executions/**`、`/api/execution-trace/**`
   - 用户与审计：`/api/users/**`、`/api/audit/**`

## 文档

- [全仓文档中心（仓库根 docs/README.md）](../docs/README.md)：运维 Runbook、实训指南、论文索引
- [开发手册（DEVELOPER_GUIDE.md）](docs/DEVELOPER_GUIDE.md)：开发流程、规范、核心类与配置
- [本模块文档索引（docs/README.md）](docs/README.md)：后端 docs 目录结构说明
- [API 文档（API_DOCS.md）](docs/API_DOCS.md)：动态创建 Dify 应用与 API Key
- [工作流架构（workflow-architecture）](docs/architecture/workflow-architecture.md)：保存/执行策略与双模式
- [架构原则（ARCH_PRINCIPLES）](docs/architecture/ARCH_PRINCIPLES.md)：模块职责与调用规范

## 构建

```bash
mvn clean install
```

指定模块构建示例：

```bash
mvn clean install -pl agent-training-common,agent-training-infrastructure,agent-training-api
mvn clean install -pl agent-training-service/service-gateway -am
```
