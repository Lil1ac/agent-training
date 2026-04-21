# Apifox 导入指南

## 1. 启动后端服务

确保后端已启动，访问 OpenAPI JSON：

```
http://localhost:8080/v3/api-docs
```

Swagger UI：

```
http://localhost:8080/swagger-ui.html
```

## 2. 导入 Apifox

1. 打开 Apifox → **项目设置** → **导入数据**
2. 选择 **OpenAPI/Swagger** 格式
3. 填入 URL：`http://localhost:8080/v3/api-docs`
4. 或直接保存 `http://localhost:8080/v3/api-docs` 的 JSON 内容为文件后上传
5. 点击确认导入

## 3. 配置环境变量

在 Apifox 中创建环境（如 `dev`），添加变量：

| 变量名 | 值 | 说明 |
|--------|-----|------|
| `baseUrl` | `http://localhost:8080` | API 基础地址 |
| `username` | `admin` | 测试用户名 |
| `password` | `admin123` | 测试密码 |

## 4. JWT 前置脚本（自动获取 Token）

在需要认证的接口上使用，或者在**环境 pre-request script** 中全局配置：

```javascript
// 获取 Access Token
const loginResponse = pm.sendRequest({
    url: pm.environment.get("baseUrl") + "/api/users/login",
    method: "POST",
    header: {
        "Content-Type": "application/json"
    },
    body: {
        mode: "raw",
        raw: JSON.stringify({
            username: pm.environment.get("username"),
            password: pm.environment.get("password")
        })
    }
});

const loginData = loginResponse.json();
pm.environment.set("accessToken", loginData.accessToken);
pm.environment.set("refreshToken", loginData.refreshToken);
pm.environment.set("userId", loginData.id);
```

## 5. 接口调用示例

### 登录获取 Token

```
POST {{baseUrl}}/api/users/login
Content-Type: application/json

{
    "username": "admin",
    "password": "admin123"
}
```

响应：
```json
{
    "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
    "refreshToken": "eyJhbGciOiJIUzI1NiJ9...",
    "id": "550e8400-e29b-41d4-a716-446655440000",
    "username": "admin",
    "role": "TEACHER"
}
```

### 带 Token 调用接口

在请求头中添加：

```
Authorization: Bearer {{accessToken}}
```

### 刷新 Token

```
POST {{baseUrl}}/api/auth/refresh
Content-Type: application/json

{
    "refreshToken": "{{refreshToken}}"
}
```

## 6. 性能测试配置

### 创建压测场景

1. 选择需要压测的接口
2. 右键 → **加入性能测试**
3. 或在 **性能测试** 模块新建测试

### 压测配置建议

| 参数 | 建议值 |
|------|--------|
| 并发用户数 | 10 / 50 / 100 |
| 测试时长 | 30s / 1min / 5min |
| QPS 目标 | 根据服务器配置设置 |

### 压测前检查

1. 确保 pre-request script 配置了 JWT 自动刷新
2. 确认 Dify 服务可用
3. 检查数据库和 Redis 连接

## 7. 批量导入后处理

导入后建议手动检查：

1. **认证接口**：确认登录接口路径正确
2. **路径参数**：确认 `:id` 格式正确转换
3. **响应结构**：检查分页等复杂对象的解析
4. **SSE 流式接口**：Apifox 可能需要特殊处理，需手动测试