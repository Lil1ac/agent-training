# JWT 与水杉 SSO 登录开发总结

## 开发时间

2026-04-09

## 概述

本次开发完成了系统的 JWT 认证体系与水杉 SSO 单点登录对接，使用户可通过水杉账号直接登录 Agent 实训平台。

---

## 一、问题与修复

### 1. 用户登录后刷新页面显示"请先登录"

**根本原因**：`useAuth.ts` 中 `state.user` 初始化时是 `null`，虽然 `state.token` 在初始化时从 localStorage 恢复，但 `state.user` 不会。

**修复**：在初始化时从 localStorage 恢复 `user` 对象，并规范化 `id` 字段（见下节）。

### 2. 所有依赖 `user.value?.id` 的地方均获取到空值

**根本原因**：后端 `SsoLoginResponse` 使用 `userId` 字段，但前端各处计算属性都查找 `id` 字段：

```typescript
// SsoLoginResponse 定义
export interface SsoLoginResponse {
  userId: string   // ← 是 userId 不是 id！
  ...
}

// 前端计算属性
const currentUserId = computed(() => user.value?.id || '')  // ← 找不到 id！
```

**修复**：
- 登录时：将 `userId` 规范化为 `id` 后再存储到 state 和 localStorage
- 初始化时：从 localStorage 恢复时，如果只有 `userId` 没有 `id`，自动补充 `id: userId`

### 3. 水杉登录返回 401 Unauthorized

**根本原因**：`JwtAuthenticationFilter.java` 的 `ANONYMOUS_PATHS` 列表缺少 `/agent/api/sso/` 路径，导致登录请求被 JWT 过滤器拦截。

**修复**：添加 `/agent/api/sso/` 到匿名路径列表。

---

## 二、代码变更汇总

### 前端变更

#### 1. `agent-training-web/src/composables/useAuth.ts`

- 初始化时从 localStorage 恢复 `user` 数据，并规范化 `id` 字段
- 登录时将 `userId` 规范化为 `id`
- 支持 `sso` 和 `local` 两种登录方式

#### 2. `agent-training-web/src/views/Login.vue`

- 全新设计：SSO/本地双模式 Tab 切换
- SSO 登录（默认）：使用水杉账号密码
- 本地登录/注册：供调试使用
- 移除了旧的注册表单

#### 3. `agent-training-web/src/api/userApi.ts`

- 新增 `SsoLoginResponse` 接口（`token`, `userId`, `username`, `role`）
- `login()` 改为调用 `/sso/pwd-login`（水杉SSO）
- 新增 `loginLocal()` 调用 `/users/login`（本地调试）
- `UserDTO` 新增 `externalId`、`externalType` 字段

#### 4. `agent-training-web/src/router/index.ts`

- 新增 `/sso-callback` 路由（SSO回调）
- 优化路由守卫逻辑：
  - 未登录访问受保护页面时记录 `redirect` 查询参数
  - 已登录用户访问 `/login` 时弹回首页
  - 非法路由自动重定向

#### 5. `agent-training-web/src/components/layout/StudentSidebar.vue`

- `roleLabel` 计算属性支持 "管理员" 角色显示

---

### 后端变更

#### 1. JWT 认证体系

**JWT 依赖**（`agent-training-common/pom.xml`、`agent-training-backend/pom.xml`）：
```xml
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-api</artifactId>
    <version>0.12.5</version>
</dependency>
```

**网关 JWT 过滤器**（`JwtAuthenticationFilter.java`）：
- 从 `Authorization: Bearer <token>` 提取并验证 JWT
- 验证通过后解析 `userId`、`username`、`role` 注入下游 headers
- 匿名路径放行（新增 `/agent/api/sso/`）
- 优先级 `HIGHEST_PRECEDENCE + 1`，在 StripPrefix 之前执行

**JWT 配置**（`service-gateway/application.yml`、`service-user/application.yml`、`nacos/shared-config.yaml`）：
```yaml
jwt:
  secret: ${JWT_SECRET:dev-secret-key-for-local-use-only-change-in-production-32chars}
  expiration-ms: ${JWT_EXPIRATION_MS:86400000}  # 24小时
```

#### 2. 用户模块重构

**User 实体新增字段**（`User.java`）：
```java
private String externalId;      // 外部SSO用户ID
private String externalType;   // 外部SSO类型（如 shui_shan）
private String externalInfo;   // 原始SSO用户信息（JSONB）
```

**User 实体 ID 策略**：`VARCHAR(255)` → `UUID PRIMARY KEY DEFAULT gen_random_uuid()`

**登录接口改造**（`UserController.java`）：
- `/users/login` 返回 `SsoLoginResponse`（含 JWT token）
- 使用 `JwtUtils.generateToken()` 生成 JWT

**用户服务重构**（`UserServiceImpl.java`）：
- `getOrCreateFederatedUser()`：根据水杉用户信息获取或创建本地影子用户
- `findByExternalId()`：通过 external_id 查找本地用户
- `determineRole()`：根据水杉 `sysRoles` 判断本地角色（sysRoles含admin→ADMIN，否则→USER）
- 移除了 `createDifyAppWithMode()`（App 池不再按用户绑定）

#### 3. 数据库 Schema 变更

**service-user/schema.sql**：
- `users` 表：`id` 改为 UUID 自增，新增 `external_id`、`external_type`、`external_info`
- 新增 `audit_log` 审计日志表

**service-execution/schema.sql**：
- `execution_trace` 表：`id` 改为 UUID 自增，新增 `feedback`、`bad_case_tag`、`comparison_group_id`、`conversation_id`

**service-lab/schema.sql**：
- 新增 `workflow_app_pool` 表（App 池）
- 新增 `workflow_app_pool_audit` 表（App 池审计）
- `student_workflow` 表默认值调整

**service-task/schema.sql**：
- `task_repository` 表：`id` 改为 UUID 自增，新增 `tags`、`sort_order`、`test_cases` 字段

#### 4. 网关路由配置

**application.yml**（dev）和 **application-prod.yml**（prod）：
```yaml
- id: sso-service
  uri: lb://agent-service-user
  predicates:
    - Path=/agent/api/sso/**
```

#### 5. 其他配置变更

- `GatewayApplication.java`：新增 `@ComponentScan` 支持 `com.agent.training.common.utils`
- `service-user/bootstrap.yml`：新增 `service-user.yaml` Nacos 配置拉取
- `service-execution/application.yml`：移除 `spring.sql.init.mode: always`（改用 schema.sql 初始化）
- 删除了大量废弃的 Flyway migration 文件（已合并到 schema.sql）

---

## 三、数据流变化

### 登录数据流（改造后）

```
前端登录页
    ↓ POST /agent/api/sso/pwd-login {username, password}
网关 JwtAuthenticationFilter（匿名路径放行）
    ↓
service-user SsoLoginController
    ↓ 水杉 WebClient 三步调用
水杉SSO平台
    ↓ 返回 ShuiShanUserInfo
service-user 本地处理
    ├─ findByExternalId() 查找影子用户
    ├─ 不存在 → 创建新影子用户
    └─ 存在 → 更新信息
    ↓
JwtUtils.generateToken() 生成 JWT
    ↓
返回 SsoLoginResponse {token, userId, username, role}
    ↓
前端 useAuth.login() 将 userId 规范化为 id，存入 localStorage
    ↓
页面跳转，路由守卫验证 token，进入系统
```

### 请求认证数据流

```
前端请求（带 Authorization: Bearer <token>）
    ↓
网关 JwtAuthenticationFilter
    ├─ 匿名路径 → 直接放行
    └─ 其他路径 → 验证 JWT
        ├─ 无效/过期 → 401
        └─ 有效 → 解析 userId/username/role 注入 X-User-* headers
            ↓
下游微服务（通过 header 获取用户身份）
```

---

## 四、前端 Token 刷新优化（2026-04-12）

### 设计目标

JWT Access Token 过期后，若采用纯被动刷新（等到 401 再换 token），浏览器会将 HTTP 401 强制打印为网络错误，无法被 JS 屏蔽。优化目标是让请求在发出前就持有有效 token，彻底消除控制台的 401 错误。

### 双路径 + 单例队列架构

所有刷新调用统一经过 `enqueueRefresh()`，共享模块级的 `isRefreshing` 标志和 `refreshQueue` 队列：

```
doRefreshToken()   — 纯 HTTP 刷新，无队列逻辑
enqueueRefresh()   — 队列总入口（所有路径的唯一调用点）
  ├─ isRefreshing=false → 首个触发者：同步上锁 → 发请求 → 通知队列
  └─ isRefreshing=true  → 后来者：入队等待，不重复发请求

请求拦截器（主动）  ─┐
响应拦截器（被动）  ─┤─ 均调用 enqueueRefresh()
SSE 401 处理       ─┘
```

**主动刷新**（请求拦截器）：检测到 token 将在 60 秒内过期时，在请求发出前换好新 token：

```typescript
if (customToken && isTokenExpiringSoon(customToken)) {
  const newToken = await enqueueRefresh()
  if (newToken) customToken = newToken
}
```

**被动兜底**（响应拦截器）：主动刷新未覆盖的极端情况（如 token 在网络传输途中恰好过期）仍由 401 处理路径兜底，刷新后自动重试原请求。

### 并发安全保证

`isRefreshing = true` 在 `enqueueRefresh` 内第一个 `await` 之前**同步执行**。JavaScript 单线程保证：当第二个拦截器微任务开始运行时，锁已由第一个拦截器持有，后续请求只会入队等待，不会触发额外的刷新请求。

这对后端启用 Refresh Token Rotation（刷新后旧 RT 立即失效）的场景尤为重要——整个生命周期只发一次刷新请求，不存在旧 RT 被第二次使用导致用户意外登出的风险。

### 相关文件

- `agent-training-web/src/utils/request.ts`

---

## 五、已知问题与注意事项

1. **生产环境必须设置 JWT_SECRET**：生产环境务必通过环境变量设置长度 >= 32 字符的密钥
2. **水杉 base-url**：测试环境为 `https://test.shuishan.net.cn`，生产环境为 `https://www.shuishan.net.cn`
3. **旧数据兼容**：本次修改了用户表 `id` 策略（VARCHAR → UUID），如有旧数据需迁移
4. **本地调试登录**：仅供开发调试使用，生产环境应使用 SSO 登录

---

## 六、文件清单

| 文件 | 变更类型 |
|------|----------|
| `agent-training-web/src/composables/useAuth.ts` | 重构 |
| `agent-training-web/src/views/Login.vue` | 重构 |
| `agent-training-web/src/api/userApi.ts` | 新增接口 |
| `agent-training-web/src/router/index.ts` | 新增路由 |
| `agent-training-web/src/components/layout/StudentSidebar.vue` | 小改 |
| `agent-training-backend/.../JwtAuthenticationFilter.java` | 新增 |
| `agent-training-backend/.../gateway/application.yml` | 配置 |
| `agent-training-backend/.../user/UserController.java` | 重构 |
| `agent-training-backend/.../user/UserService.java` | 重构 |
| `agent-training-backend/.../user/UserServiceImpl.java` | 重构 |
| `agent-training-backend/.../user/entity/User.java` | 新增字段 |
| `agent-training-backend/.../user/dto/UserDTO.java` | 新增字段 |
| `agent-training-backend/.../user/dto/SsoLoginResponse.java` | 新增 |
| `agent-training-backend/.../user/entity/ShuiShanUserInfo.java` | 新增 |
| `agent-training-backend/pom.xml` | 新增JWT依赖 |
| `agent-training-common/pom.xml` | 新增JWT依赖 |
| `nacos/shared-config.yaml` | 新增JWT配置 |
| `service-*/schema.sql` | Schema变更 |
