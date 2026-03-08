# Role: Senior Java Architect
# Project: Agent 实训系统 (Agent Training System)

# Context
当前项目 `agent-training-backend` 是一个单体 Spring Boot 项目。
目标：将其重构为 Maven 多模块结构，实现“业务”与“基础设施 SDK”的彻底物理分离。

# Task 1: 父工程骨架定义 (Root)
1. **修改根目录 pom.xml**:
   - 设置 `<packaging>pom</packaging>`。
   - **重要**：移除根目录下原有的所有 `src` 源码目录（仅作为管理容器）。
   - 定义 `<modules>` 包含：`dify-infra-sdk` 和 `agent-training-main`。
   - 使用 `<dependencyManagement>` 统一管理 Spring Boot (3.x) 和 Spring Cloud (2023.x) 的版本。

# Task 2: SDK 模块重构 (`dify-infra-sdk`)
1. **模块职责**: 纯 Jar 基础设施，屏蔽 Dify 认证细节。
2. **包名**: `com.dify.infra`
3. **核心重构**:
   - **api/**: 存放 Feign 接口，移除方法中重复的 `@RequestHeader` 认证参数。
   - **config/**: 创建 `DifyFeignInterceptor`，逻辑：从 Redis 获取 Cookie/CSRF 自动注入请求头。
   - **manager/**: 
     - `DifyAuthManager`: 负责登录 Dify 并存入 Redis (有效期 24h)。
     - `DifyWorkflowManager`: 核心难点！需处理 `text/event-stream` 解析逻辑，精准提取 `workflow_finished` 的 data。
   - **DifyClient**: 唯一 Facade 出口，对业务层屏蔽解析细节。

# Task 3: 业务模块迁移 (`agent-training-main`)
1. **模块职责**: 可启动的 Spring Boot 业务应用。
2. **包名**: `com.agent.training`
3. **代码迁移**: 迁移原有的 `controller/`, `service/`, `mapper/`, `entity/`, `model/` 至此模块。
4. **启动类调整**: 在 `MainApplication` 上添加 `@ComponentScan(basePackages = {"com.agent.training", "com.dify.infra"})`。

# 具体逻辑修正
- **全局单账号模式**: 业务调用 Dify 时不再感知认证信息。
- **SSE 流解析**: 必须在 SDK 层将 Dify 的流式字符串转为业务可用的 Map。

# Output 要求
1. 输出父工程和两个子模块的 `pom.xml` 核心内容。
2. 输出 `DifyAuthManager` 和 `DifyFeignInterceptor` 的代码。
3. 给出一个“移动文件”的 Checklist 指导我手动操作。