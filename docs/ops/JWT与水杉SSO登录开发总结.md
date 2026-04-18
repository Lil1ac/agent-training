# 水杉SSO登录与JWT认证开发总结

**开发时间**：2026-04-09

---

## 一、概述

本系统通过水杉SSO单点登录实现账号打通，用户可以使用水杉平台账号登录 Agent 实训平台。同时建立了完整的 JWT 认证体系，实现无状态认证与网关统一鉴权。

---

## 二、登录流程

### 方式一：账号密码登录

```
前端 → POST /api/sso/pwd-login {username, password}
     → 返回 access_token
```

**请求示例：**
```json
POST /api/sso/pwd-login
Content-Type: application/json

{
  "username": "vip888",
  "password": "vip888"
}
```

**响应：**
```json
{
  "code": 200,
  "data": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9..."
}
```

### 方式二：水杉回调登录

适用于从水杉平台跳转过来的场景：

```
水杉平台 → GET /api/sso/login?token={水杉access_token}
         → 返回 302 重定向到 前端/sso-callback?token={access_token}
```

---

## 三、水杉API调用链路

内部实现调用三个水杉接口：

### 1. 登录接口 (/api/sys/login)

**传输位置：** Body (JSON)

```json
{
  "username": "vip888",
  "password": "vip888"
}
```

**响应：**
```json
{
  "data": {
    "access_token": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
    "token_type": "bearer",
    "refresh_token": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
    "expires_in": 28799,
    "scope": "app",
    "jti": "..."
  },
  "respCode": "20000",
  "respMsg": "操作成功"
}
```

**产出物：** `data.access_token` → 存入变量 `{{login_token}}`

---

### 2. 获取 app_token 接口 (/api/user/oauth/client)

这是"承上启下"的关键接口。

**传输位置 1：** Headers
- 参数名：`Authorization`
- 值：`Bearer {{login_token}}`

**传输位置 2：** Body (JSON)
```json
{
  "clientId": "agent_app"
}
```

**响应：**
```json
{
  "data": {
    "access_token": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
    "token_type": "bearer",
    "refresh_token": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
    "expires_in": 5399,
    "scope": "app",
    "jti": "..."
  },
  "respCode": "20000",
  "respMsg": "操作成功"
}
```

**产出物：** `data.access_token` → 存入变量 `{{app_token}}`

---

### 3. 获取用户信息接口 (/api/user/oauth/info)

**传输位置：** Body (JSON)
```json
{
  "appId": "agent_app",
  "accessToken": "{{app_token}}"
}
```

**响应：**
```json
{
  "data": {
    "data": {
      "id": "1552229943389634562",
      "companyId": "000000",
      "username": "vip888",
      "truename": "VIP客户1",
      "headImgUrl": null,
      "phone": null,
      "mail": null,
      "gender": null,
      "enabled": true,
      "major": "计算机",
      "userNumber": "vip888",
      "type": "3",
      "sysRoles": [
        {
          "id": "3",
          "code": "student",
          "name": "学生",
          "createTime": 0,
          "updateTime": 0
        }
      ]
    },
    "respCode": "20000",
    "respMsg": "操作成功"
  },
  "respCode": "20000",
  "respMsg": "操作成功"
}
```

---

### 核心逻辑总结表

| 步骤 | 接口名称 | 必须传给它的"燃料" | 产出物 |
|------|----------|-------------------|--------|
| 第一步 | 登录接口 | 账号密码 `{username, password}` | `{{login_token}}` |
| 第二步 | 获取 app_token | `{{login_token}}` (放 Header) | `{{app_token}}` |
| 第三步 | 获取用户信息 | `{{app_token}}` (放 Body) | 最终的用户数据 |

---

## 四、关键配置

### application.yml (service-user)

```yaml
shui-shan:
  base-url: https://test.shuishan.net.cn  # 测试环境
  frontend-url: http://localhost:5173      # 前端地址
```

**生产环境需修改为：**
```yaml
shui-shan:
  base-url: https://www.shuishan.net.cn
  frontend-url: https://your-frontend-domain.com
```

### JWT 配置

```yaml
jwt:
  secret: ${JWT_SECRET:dev-secret-key-for-local-use-only-change-in-production-32chars}
  expiration-ms: ${JWT_EXPIRATION_MS:86400000}  # 24小时
```

---

## 五、代码文件

| 文件 | 说明 |
|------|------|
| `SsoLoginController.java` | 登录接口控制器 |
| `SsoLoginService.java` | SSO服务接口 |
| `SsoLoginServiceImpl.java` | SSO服务实现 |
| `ShuiShanWebClientConfig.java` | 水杉API WebClient配置 |
| `ShuiShanUserInfo.java` | 水杉用户信息实体 |
| `SsoPwdLoginRequest.java` | 账号密码登录请求DTO |
| `JwtAuthenticationFilter.java` | 网关JWT过滤器 |
| `JwtUtils.java` | JWT工具类 |

---

## 六、踩坑记录

### 问题一：WebClient 不跟随 301 重定向

**现象：**
```
登录接口返回 <html><title>301 Moved Permanently</title></html>
```

**原因：** `WebClient` 默认不自动跟随 301/302 重定向，直接把 HTML 响应体返回，代码再把它当 JSON 解析导致报错。

**解决：** 在 `ShuiShanWebClientConfig` 中配置 `followRedirect(true)`：

```java
HttpClient httpClient = HttpClient.create()
        .followRedirect(true);

return WebClient.builder()
        .baseUrl(baseUrl)
        .clientConnector(new ReactorClientHttpConnector(httpClient))
        .build();
```

### 问题二：base-url 配置错误

**现象：** 一直 301 或连接失败

**原因：** 测试环境 base-url 应为 `https://test.shuishan.net.cn`，不是 `https://shuishan.net.cn`

### 问题三：参数命名错误

**原因：** 第三个接口 Body 里是 `accessToken`（驼峰），不是 `access_token`

### 问题四：用户登录后刷新页面显示"请先登录"

**根本原因**：`useAuth.ts` 中 `state.user` 初始化时是 `null`，虽然 `state.token` 在初始化时从 localStorage 恢复，但 `state.user` 不会。

**修复**：在初始化时从 localStorage 恢复 `user` 对象，并规范化 `id` 字段。

### 问题五：所有依赖 `user.value?.id` 的地方均获取到空值

**根本原因**：后端 `SsoLoginResponse` 使用 `userId` 字段，但前端各处计算属性都查找 `id` 字段。

**修复**：
- 登录时：将 `userId` 规范化为 `id` 后再存储到 state 和 localStorage
- 初始化时：从 localStorage 恢复时，如果只有 `userId` 没有 `id`，自动补充 `id: userId`

### 问题六：水杉登录返回 401 Unauthorized

**根本原因**：`JwtAuthenticationFilter.java` 的 `ANONYMOUS_PATHS` 列表缺少 `/agent/api/sso/` 路径，导致登录请求被 JWT 过滤器拦截。

**修复**：添加 `/agent/api/sso/` 到匿名路径列表。

---

## 七、Apifox 调试排错指南

1. **变量引用格式**：双大括号 `{{ }}`
2. **Header 前缀**：第二个接口的 Header 里 `Bearer` 单词不能漏，后面必须有空格
3. **变量状态**：点击 Apifox 右上角的"小眼睛"图标检查变量是否存成功
4. **参数名**：第三个接口 Body 里是 `accessToken`（驼峰命名，不是 `access_token`）

---

## 八、数据流变化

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

## 九、前端 Token 刷新优化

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

**主动刷新**（请求拦截器）：检测到 token 将在 60 秒内过期时，在请求发出前换好新 token。

**被动兜底**（响应拦截器）：主动刷新未覆盖的极端情况（如 token 在网络传输途中恰好过期）仍由 401 处理路径兜底，刷新后自动重试原请求。

### 并发安全保证

`isRefreshing = true` 在 `enqueueRefresh` 内第一个 `await` 之前**同步执行**。JavaScript 单线程保证：当第二个拦截器微任务开始运行时，锁已由第一个拦截器持有，后续请求只会入队等待，不会触发额外的刷新请求。

这对后端启用 Refresh Token Rotation（刷新后旧 RT 立即失效）的场景尤为重要——整个生命周期只发一次刷新请求，不存在旧 RT 被第二次使用导致用户意外登出的风险。

---

## 十、注意事项

1. **Token有效期**：
   - 第一步的 access_token 有效期约 8 小时
   - 第二步的 access_token 有效期约 1.5 小时
   - refresh_token 用于刷新令牌（当前未实现）

2. **本地用户体系**：当前版本直接使用水杉token，暂不创建本地用户

3. **错误码**：`20000` = 成功，其他 = 失败

4. **安全建议**：生产环境务必使用 HTTPS

5. **生产环境必须设置 JWT_SECRET**：生产环境务必通过环境变量设置长度 >= 32 字符的密钥

6. **旧数据兼容**：本次修改了用户表 `id` 策略（VARCHAR → UUID），如有旧数据需迁移

---

## 十一、文件清单

### 前端变更

| 文件 | 变更类型 |
|------|----------|
| `agent-training-web/src/composables/useAuth.ts` | 重构 |
| `agent-training-web/src/views/Login.vue` | 重构 |
| `agent-training-web/src/api/userApi.ts` | 新增接口 |
| `agent-training-web/src/router/index.ts` | 新增路由 |
| `agent-training-web/src/components/layout/StudentSidebar.vue` | 小改 |

### 后端变更

| 文件 | 变更类型 |
|------|----------|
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

### 数据库 Schema 变更

| 文件 | 变更 |
|------|------|
| `service-user/schema.sql` | users表：id改为UUID，新增external_id等字段 |
| `service-execution/schema.sql` | execution_trace表：新增字段 |
| `service-lab/schema.sql` | 新增workflow_app_pool表 |
| `service-task/schema.sql` | task_repository表：新增字段 |
