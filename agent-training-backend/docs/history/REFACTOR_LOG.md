# 重构复盘 (REFACTOR_LOG.md)

## 1. 重构背景

### 1.1 原始架构
- **架构类型**：单体应用
- **问题**：
  - 业务逻辑与底层通信逻辑耦合紧密
  - 代码复用性差
  - 维护难度大
  - 扩展性不足
  - 业务模块间依赖不清晰

### 1.2 目标架构（当前已演进）
- **架构类型**：Maven 多模块 + Spring Cloud 微服务
- **模块划分**：
  - `agent-training-common`：公共实体、工具、分页等
  - `agent-training-infrastructure`：Dify 对接
    - `agent-training-dify-console-sdk`：Console API（Cookie/CSRF），应用 CRUD、草稿、Draft Run
    - `agent-training-dify-published-sdk`：发布态 Service API（API Key），Workflow 运行、文件、AppInfo
  - `agent-training-api`：服务间 API 定义（Feign Client、DTO）
  - `agent-training-service`：6 个微服务（gateway、user、task、lab、execution、dify-admin）
- **预期收益**：模块边界清晰、复用性高、易维护、易扩展、便于协作。

## 2. 重构过程

### 2.1 模块拆分
- **时间**：2026-01
- **操作**：
  - 创建 `dify-infra-sdk` 模块，封装底层通信逻辑
  - 创建 `agent-training-main` 模块，实现业务逻辑
  - 调整依赖关系，确保单向依赖

### 2.2 核心文件结构变更

#### 2.2.1 原始结构
```
agent-training/
├── src/
│   ├── main/
│   │   ├── java/
│   │   │   └── com/
│   │   │       └── agent/
│   │   │           └── training/
│   │   │               ├── config/
│   │   │               ├── controller/
│   │   │               ├── service/
│   │   │               ├── dify/
│   │   │               └── MainApplication.java
│   │   └── resources/
```

#### 2.2.2 当前结构（重构后演进）
```
agent-training-backend/
├── agent-training-common/          # 公共依赖
├── agent-training-infrastructure/
│   ├── agent-training-dify-console-sdk/    # com.dify.infra.console（Feign + Redis 认证）
│   └── agent-training-dify-published-sdk/ # com.dify.infra.app（WebClient + API Key）
├── agent-training-api/            # 服务间 API、DTO、Feign Client
├── agent-training-service/
│   ├── service-gateway/            # 8080，路由 /api/app、/api/task、/api/student-workflow、/api/standard-training 等
│   ├── service-user/               # 8086
│   ├── service-task/               # 8081，应用管理、任务仓库
│   ├── service-lab/                # 8084，学生工作流、自由实验（EXPERIMENT）、标准演练（STANDARD）、App 池
│   ├── service-execution/          # 8083，执行审计
│   └── service-dify-admin/         # 8088，Dify 控制台能力（应用 CRUD、知识库等）
└── pom.xml
```

## 3. 关键修复点

### 3.1 404 路径修正
- **问题**：Feign客户端调用Dify API时返回404错误
- **原因**：API路径配置不正确
- **修复**：
  - 调整Feign客户端的路径映射
  - 确保请求方法（GET/POST）与Dify API一致
  - 修复路径参数占位符
- **涉及文件**（以当前 Console SDK 为准）：
  - `com.dify.infra.console.api.DifyAppFeign`
  - `com.dify.infra.console.api.DifyWorkflowDraftFeign`
  - `com.dify.infra.console.api.DifyWorkflowRunFeign`

### 3.2 400 参数嵌套修复
- **问题**：调用Dify API时返回400 Bad Request
- **原因**：请求参数嵌套格式不符合Dify API要求
- **修复**：
  - 调整请求参数结构，确保与Dify API文档一致
  - 修复嵌套Map的序列化方式
  - 添加详细的日志记录，便于调试
- **涉及文件**：
  - `com.dify.infra.console.manager.DifyWorkflowManager`
  - `com.dify.infra.console.manager.DifyAuthManager`（如存在）

### 3.3 多模块包扫描配置
- **问题**：Spring Boot无法扫描到其他模块的Bean
- **原因**：默认包扫描范围只包含当前模块
- **修复**：
  - 在`MainApplication.java`中添加@ComponentScan注解
  - 配置正确的包扫描范围，包含所有模块的包
  - 确保Feign客户端能够被正确扫描
- **涉及文件**：
  - 各服务的启动类（如 `TaskApplication`、`WorkflowApplication` 等）及包扫描、Feign 配置
  - Nacos 配置（bootstrap 中 `spring.cloud.nacos.discovery/config.server-addr`，默认 127.0.0.1:8848）

## 4. 重构收益

### 4.1 架构层面
- **清晰的模块边界**：业务逻辑与底层通信逻辑分离
- **单向依赖**：业务层依赖SDK层，SDK层不依赖业务层
- **良好的封装性**：隐藏内部实现细节，只暴露必要的接口

### 4.2 开发层面
- **提高代码复用性**：SDK模块可被其他业务模块复用
- **降低维护成本**：各模块职责明确，便于维护
- **增强扩展性**：新增功能只需在对应模块添加，不影响其他模块
- **便于团队协作**：不同团队可并行开发不同模块

### 4.3 性能层面
- **减少冗余代码**：消除重复代码，提高执行效率
- **优化资源使用**：按需加载模块，减少内存占用

## 5. 经验教训

### 5.1 架构设计
- **提前规划模块边界**：在项目初期就应该明确模块划分
- **遵循单一职责原则**：每个模块只负责一个明确的功能
- **考虑扩展性**：设计时要考虑未来可能的扩展需求

### 5.2 重构过程
- **小步快跑**：将重构拆分为多个小步骤，逐步实施
- **充分测试**：每个重构步骤都要进行充分的测试
- **详细的文档记录**：记录重构过程中的问题和解决方案

### 5.3 团队协作
- **明确的分工**：团队成员明确各自的职责
- **及时沟通**：遇到问题及时沟通，避免误解
- **代码评审**：严格的代码评审，确保重构质量

## 6. 后续计划

### 6.1 架构优化
- 进一步细化模块划分
- 引入服务治理框架
- 优化缓存策略

### 6.2 功能扩展
- 支持更多Dify API
- 增强错误处理机制
- 添加监控和告警

### 6.3 文档完善
- 补充详细的API文档
- 完善开发手册
- 添加示例代码

## 7. 重构前后对比

| 维度 | 重构前 | 重构后 |
|------|--------|--------|
| 架构类型 | 单体应用 | Maven多模块 |
| 模块数量 | 1 | 4 顶层 + 2 SDK + 6 微服务 |
| 依赖关系 | 耦合紧密 | 单向依赖 |
| 代码复用性 | 低 | 高 |
| 维护难度 | 高 | 低 |
| 扩展性 | 差 | 好 |
| 团队协作 | 困难 | 容易 |

## 8. 演进摘录（原 VIBE_PROGRESS 合并）

以下自 2026-01 的 Vibe 式记录合并而来，与上文第 2～5 节互补。**此后**请以 [ARCH_PRINCIPLES.md](../architecture/ARCH_PRINCIPLES.md)、[workflow-architecture.md](../architecture/workflow-architecture.md) 等为权威；里程碑级叙事可在此节追加短条目，不再单独维护 `VIBE_PROGRESS.md`。

### 8.1 微服务化与响应标准化（2026-01-27）

- 单体 `agent-training-main` 拆分为 `service-gateway`、`service-task`、`service-lab`、`service-execution` 等；各服务统一 `ApiResponse`、`GlobalExceptionHandler` 与 `ResponseBodyAdvice`。
- 前端通过拦截器统一解包成功体、统一抛出业务错误，组件层不再分支处理多种响应形状。
- Dify 相关配置集中到各微服务 `application.yml`，减少硬编码。

### 8.2 Facade 与认证透明（2026-01-22）

- 业务层禁止直接注入 SDK 内部 `Manager`（如 `DifyWorkflowManager`），对外统一经 `DifyClient` 等 Facade。
- 业务 Service 接口去除 `AuthInfo`、Cookie、CSRF 的手动传递；Console 认证由 Feign 拦截器与基础设施层承担。

> AI 协作时的守则（非论文素材）见 [internal/VIBE_RULES.md](../internal/VIBE_RULES.md)。
