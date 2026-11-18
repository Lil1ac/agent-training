# ADR-001: Dify SDK 必须通过 Client 门面访问

**状态**: 已采纳
**日期**: 2025-12（首次实施）
**领域**: Dify SDK 集成层

本决策覆盖 Console 与 Published SDK。Lab 的 Dify 引擎直调使用私有运行时客户端，见[工作流保存与执行](../../agent-training-backend/docs/architecture/workflow-architecture.md)。

## 背景

Dify SDK 内部分为三层：Feign（HTTP 调用）→ Manager（业务编排）→ Client（对外入口）。业务代码（`agent-training-service`）需要调用 Dify 能力（应用管理、任务模板导入、发布态应用调用等）。

## 决策

**业务代码只能注入和调用 Client 类，严格禁止直接使用 Feign 或 Manager。**

### Console SDK 入口
- `DifyAppClient` — App CRUD、API Key 管理
- `DifyWorkflowClient` — 读取草稿供任务导入

### Published SDK 入口
- `DifyAppWorkflowClient` — Workflow 运行（blocking/stream）
- `DifyAppInfoClient` — App 信息/参数
- `DifyAppFilesClient` — 文件上传
- `DifyChatflowClient` — Chatflow 交互
- 其他 Chat/Knowledge 子模块 Client

### 违规示例
```java
// 禁止：直接注入 Feign
@Autowired
private DifyWorkflowDraftFeign draftFeign;

// 禁止：直接注入 Manager
@Autowired
private DifyWorkflowDraftManager draftManager;
```

### 正确示例
```java
// 正确：通过 Client
@Autowired
private DifyWorkflowClient difyWorkflowClient;

difyWorkflowClient.getWorkflowDraft(appId);
```

## 理由

1. **封装认证细节**: Console SDK 的 Cookie/CSRF 认证由 SDK 内部管理（含 Redis 缓存），业务层不应感知认证机制。
2. **变更隔离**: Dify API 变更只需修改 SDK 内部 Feign/Manager，Client 接口保持稳定，业务层不受影响。
3. **测试可控**: 业务层测试只需 mock Client 接口，不需要 mock Feign 或 HTTP 层。
4. **一个接缝一个适配器**: Client 提供的是经过抽象的业务语义接口（如 `getWorkflowDraft`），而非原始的 HTTP 调用细节。

## 后果

- SDK 模块必须维护 Client 层作为唯一公共 API
- 新增 Dify 能力时，需要在 Client 中暴露相应方法
- 架构审查中应标记任何绕过 Client 的直接调用
