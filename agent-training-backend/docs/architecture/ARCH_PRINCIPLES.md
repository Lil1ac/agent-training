# 架构宪法 (ARCH_PRINCIPLES.md)

## 1. 模块职责分配

### 1.1 agent-training-infrastructure（Dify 对接）
- **agent-training-dify-console-sdk**（包 `com.dify.infra.console`）
  - 封装 Dify Console API（Cookie/CSRF 鉴权）
  - 应用 CRUD、草稿获取/同步、Draft Run
  - 对外入口：`DifyAppClient`、`DifyWorkflowClient`
- **agent-training-dify-published-sdk**（包 `com.dify.infra.app`）
  - 封装 Dify 发布态 Service API（API Key 鉴权）
  - Workflow 运行（blocking/stream）、文件上传、AppInfo/parameters
  - 对外入口：`DifyAppWorkflowClient`、`DifyAppInfoClient`、`DifyAppFilesClient`

### 1.2 agent-training-service（业务逻辑）
- **包名**：各服务独立，如 `com.agent.training.task`、`com.agent.training.workflow`
- **核心职责**：
  - 实现业务逻辑和流程（用户、任务、工作流、执行、标准演练）
  - 通过 Gateway 暴露 HTTP API，处理前端请求
  - 调用 infrastructure 中的 Client，不直接依赖 Feign 或 Manager

## 2. 调用规范

### 2.1 唯一 Facade 入口
- **严格禁止**：业务层直接调用 SDK 内部的 Feign、Manager 类
- **必须遵循**：通过各 SDK 的 **Client** 调用
  - Console：`DifyAppClient`、`DifyWorkflowClient`
  - 发布态：`DifyAppWorkflowClient`、`DifyAppInfoClient`、`DifyAppFilesClient`
- **示例**：
  ```java
  // Console 能力
  @Autowired
  private DifyAppClient difyAppClient;
  List<DifyApp> appList = difyAppClient.getAppList();

  // 发布态运行（独立联调或第三方集成等；教学主路径为 Console 草稿 + 池）
  @Autowired
  private DifyAppWorkflowClient difyAppWorkflowClient;
  Flux<ServerSentEvent<WorkflowStreamEvent>> stream = difyAppWorkflowClient.runWorkflowStream(apiKey, request);
  ```

## 3. 核心流程说明

### 3.1 认证流
- **Console SDK**：
  - 认证信息（Cookie、CSRF Token）由 SDK 管理（如 Redis 缓存）
  - Feign 拦截器自动注入请求头，业务层无感
- **Published SDK**：
  - 使用应用 API Key，在请求头 `Authorization: Bearer {api_key}` 中传递
  - 业务层调用时传入 `appApiKey`，由 Client 内部拼装

### 3.2 执行流
- **Console 草稿执行**：由 `DifyWorkflowClient`/Manager 内部完成认证、Feign 调用、SSE 解析，业务层获得结构化结果。
- **发布态流式执行**：`DifyAppWorkflowClient.runWorkflowStream(apiKey, request)` 返回 `Flux<ServerSentEvent<WorkflowStreamEvent>>`，业务层直接消费流。

## 4. 架构约束

### 4.1 依赖关系
- **单向依赖**：业务层依赖SDK层，SDK层不依赖业务层
- **禁止循环依赖**：任何情况下都不允许出现循环依赖
- **明确的接口定义**：所有跨模块调用必须通过明确的接口定义

### 4.2 代码组织
- **清晰的分层**：SDK内部严格分层（API、Manager、Config）
- **单一职责**：每个类只负责一个明确的功能
- **良好的封装**：隐藏内部实现细节，只暴露必要的接口

## 5. 技术栈规范

### 5.1 核心技术
- **框架**：Spring Cloud、Feign
- **缓存**：Redis
- **日志**：SLF4J + Logback
- **构建工具**：Maven

### 5.2 编码规范
- **包命名**：使用反向域名（如`com.dify.infra`）
- **类命名**：首字母大写驼峰式（如`DifyClient`）
- **方法命名**：首字母小写驼峰式（如`getAppList`）
- **常量命名**：全大写，下划线分隔（如`AUTH_EXPIRE_TIME`）

## 6. 变更管理

### 6.1 架构变更流程
- 所有架构变更必须经过评审
- 变更前必须评估对现有系统的影响
- 变更后必须更新相关文档
- 变更必须遵循向后兼容原则

### 6.2 版本管理
- SDK版本与业务版本独立管理
- 采用语义化版本号（如`1.0.0`）
- 版本变更必须包含详细的Release Notes

## 7. 监控与告警

### 7.1 日志要求
- 关键操作必须记录日志
- 日志级别使用合理（INFO、WARN、ERROR）
- 异常必须包含完整的堆栈信息

### 7.2 监控指标
- 认证成功率
- API调用成功率
- 响应时间
- 错误率

## 8. 安全规范

### 8.1 认证安全
- 敏感信息（如密码）必须加密存储
- 认证信息缓存必须设置合理的过期时间
- 禁止明文传输敏感信息

### 8.2 访问控制
- 严格的权限控制
- 最小权限原则
- 定期审查权限配置
