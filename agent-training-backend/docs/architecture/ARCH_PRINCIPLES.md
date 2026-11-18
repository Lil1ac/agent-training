# 架构宪法 (ARCH_PRINCIPLES.md)

## 1. 模块职责分配

### 1.1 agent-training-infrastructure（Dify 对接）
- **agent-training-dify-console-sdk**（包 `com.dify.infra.console`）
  - 封装 Dify Console API（Cookie/CSRF 鉴权）
  - 应用 CRUD 和用于教师导入的草稿读取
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

  // 使用任务级 API Key 调用 Dify 发布态接口
  @Autowired
  private DifyAppWorkflowClient difyAppWorkflowClient;
  Flux<ServerSentEvent<WorkflowStreamEvent>> stream = difyAppWorkflowClient.runWorkflowStream(apiKey, request);
  ```

## 3. 核心流程说明

### 3.1 认证流
- **平台 HTTP API**：网关和各业务服务均验证 `type=access` 的 JWT。业务服务从已验证的 `RequestIdentity` 获取用户和角色，拒绝与令牌不一致的 `X-User-Id` / `X-User-Role`。刷新令牌不能调用业务接口。认证失败返回 HTTP 401，资源或角色授权失败返回 HTTP 403。
- **服务间调用**：API 模块的 Feign 契约使用 `/internal/**`，由 `FeignInnerConfig` 注入有效期 60 秒、`type=service`、`scope=agent-training-internal` 的签名令牌。内部接口拒绝普通用户令牌；`X-Inner-Action` 不作为认证凭据。网关关闭自动服务发现路由，只发布显式业务路由。
- **Console SDK**：
  - 认证信息（Cookie、CSRF Token）由 SDK 管理（如 Redis 缓存）
  - Feign 拦截器自动注入请求头，业务层无感
- **Published SDK**：
  - 使用应用 API Key，在请求头 `Authorization: Bearer {api_key}` 中传递
  - 业务层调用时传入 `appApiKey`，由 Client 内部拼装

### 3.2 执行流
- **Dify 引擎直调**。Lab 通过 `GraphSnapshotRunClient` 调用 Dify 扩展私有接口，由 Dify 执行本次图。Lab 转发 SSE 并构建教学审计。见[工作流保存与执行](workflow-architecture.md)。
- **发布态流式调用**。通过 `DifyAppWorkflowClient.runWorkflowStream(apiKey, request)` 消费已发布应用的流。

## 4. 架构约束

### 4.1 依赖关系
- **单向依赖**：业务层依赖SDK层，SDK层不依赖业务层
- **禁止循环依赖**：任何情况下都不允许出现循环依赖
- **明确的接口定义**：所有跨模块调用必须通过明确的接口定义
- **契约不携带 SDK 实现**：`agent-training-api` 使用平台 DTO（例如 `DifyAppSummary`），不依赖 Dify SDK、WebFlux 或对象映射框架。网关不依赖业务 Feign 契约；服务父 POM 不统一引入 API、common 和 OpenFeign，各服务显式声明需要的依赖。
- **公共依赖不外溢**：common 中 MVC、MyBatis、PostgreSQL、AOP 和 OpenFeign 均为 optional；使用方显式选择基础设施。用户和执行服务不引入 Dify SDK。
- **Feign 按客户端隔离**：内部客户端仅注册 `FeignInnerConfig`，不自动重试；Dify 认证、错误解码和重试仅在相应 SDK 客户端子上下文生效。登录客户端不继承需要登录态的错误处理，避免刷新递归。应用启动类显式列出需要的 Feign 客户端。
- **操作审计适配器只有一份**：Task、Lab、Execution 显式导入 API 模块的 `FeignAuditRecorder`；User 保留本地落库实现。操作者来自认证后的 `RequestIdentity`，不从未验证的请求头取值。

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
- 公开注册只创建学生；请求中的角色、主键、外部身份字段不能用于注册。角色变更只能由管理员执行。
- 任务管理、Dify 应用管理和教学汇总要求教师或管理员身份。学生只读已发布任务。
- 学生工作流的保存、重置、步骤推进和执行只使用当前登录用户；按 ID 读取及轨迹/快照查询验证资源拥有者。教师可审阅学生记录；删除学生工作流限本人或管理员。学生省略列表的 `userId` 筛选时仍只能查询自己。
- 知识库预览从访问令牌获取用户，省略 `userId` 不跳过授权。运行前由 Lab 批量校验有效图中的固定知识库 ID，只允许本人资源或 `TEACHER_SHARED` 资源。缺失映射、已删除和他人私有知识库均拒绝，动态知识库 ID 不进入执行引擎。

### 8.3 升级约束
- 平台服务和网关必须配置相同的 `JWT_SECRET`，生产环境覆盖本地开发默认值。新内部路径和服务令牌需要相关服务配套升级，不能与只发送 `X-Inner-Action` 的旧调用方混用。
- 导入的教学知识库必须先在 `student_dataset` 中建立正确的拥有者或教师共享记录。不能为了兼容旧图，自动把未登记或他人私有资源变成共享资源。
- 身份校验本身不依赖数据库结构迁移；其他功能升级按对应迁移文档执行。新增或调整接口时，同步维护认证拦截器、角色注解和资源校验的回归测试。

### 8.4 数据库服务隔离

- 保持当前微服务拆分与平台专用数据库，通过[服务账号隔离](../../../scripts/database/README.md)将表读写权限限定在所属服务；跨服务数据走内部 API。模型与知识库数据统一归资源服务，见[模型管理归属](model-ownership.md)。
- 运行账号不拥有业务表，不继承其他角色，不具备 DDL、TRUNCATE、转授权或序列重置权限。任务发布快照仅允许读取和新增。
- 结构迁移与授权由维护账号执行。新增表/函数不能自动获得所有服务的访问权；更新归属清单并通过权限检查后再恢复服务。
- `db-isolated` 是切换目标环境时显式启用的启动校验。代码交付不等同于环境已切换；上线需核对实际连接账号和完整业务流程。

## 9. 保存与统计口径

- 教师任务画布的脏状态同时包含节点和连线。连线 ID、端点和 handle 变化进入“保存全部”和离开页面提醒；选择、高亮及数组排序不算编辑。成功保存并重载后重新建立基线。
- 教师概览的任务总数包含全部未删除任务；已发布数只计 `PUBLISHED`。执行总数和每日趋势都来自全部未删除的 `execution_trace`，包含已下架或已删除任务的历史，不以当前发布列表过滤。
- 总执行数为累计值，趋势为所选日期范围；成功率为 `SUCCEEDED / (SUCCEEDED + FAILED + STOPPED)`，无已结束执行时返回空值。今日执行取同一趋势查询的当日值。
- 任务服务不可用时概览报告错误，不将调用失败伪装成零任务。

## 10. 教学协议升级与接口收敛

- 协议版本由 `StandardStepProtocolReader` 对规范化内容计算摘要，不依赖教师手动修改 `v1` 标签；对象属性顺序不影响版本，步骤顺序、规则和说明的变化会更新版本。
- 已有进度与当前协议不一致时，拒绝标准模式保存、步骤推进、执行和提交，保留历史图与运行记录。学生明确重置后采用当前协议和模板；重置会清除该进度的草稿、步骤和最近提交指针，历史执行轨迹保留。旧 `v1` 或空版本也需要重置，不自动认定符合新协议。
- 已引入[任务发布快照与版本绑定](task-publication.md)：保存草稿不改变学生可见内容；显式发布切换版本，进度、运行单与执行轨迹保存版本编号。旧进度需要明确重置，已受理运行保留原版本。
- 公共任务入口 `/api/task/**` 负责读取；写操作集中到已有教师管理和管理员接口。无人调用的旧 `POST /api/task/create`、`PUT/DELETE /api/task/{id}` 已移除，旧客户端需使用管理入口。方法不匹配返回 HTTP 405。
