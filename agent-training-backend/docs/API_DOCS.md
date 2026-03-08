# DIFY 动态 Agent 构建 API 文档

本文档介绍用于动态构建 DIFY Agent 的 API 接口，允许在平台上创建自定义应用并生成 API Key。请求经 **Gateway（默认端口 8080）** 转发到 task 服务。

## API 列表

### 1. 创建 DIFY 应用

**接口地址**: `POST /api/app/create`（经 Gateway 转发到 service-task）

**功能**: 创建一个新的 DIFY 应用，用于承载自定义 Agent 的工作流。

**请求参数**:
| 参数名 | 类型 | 必填 | 默认值 | 说明 |
|--------|------|------|--------|------|
| name | string | 是 | - | 应用名称 |
| mode | string | 否 | chat | 应用模式，可选值：chat, workflow |
| description | string | 否 | 空字符串 | 应用描述 |

**请求示例**:
```json
{
  "name": "我的自定义Agent",
  "mode": "chat",
  "description": "这是一个用户自定义的聊天Agent"
}
```

**响应示例**:
```json
{
  "id": "app_1234567890",
  "name": "我的自定义Agent",
  "mode": "chat",
  "description": "这是一个用户自定义的聊天Agent",
  "created_at": "2025-12-30T21:00:00Z"
}
```

### 2. 生成应用 API 密钥

**接口地址**: `POST /api/app/api-key`（Body 中传 `appId`，见下方请求示例）

**功能**: 为指定的 DIFY 应用生成 API 密钥，用于后续的 API 调用。

**路径参数**:
| 参数名 | 类型 | 必填 | 说明 |
|--------|------|------|------|
| appId | string | 是 | 应用ID |

**请求参数**:
| 参数名 | 类型 | 必填 | 默认值 | 说明 |
|--------|------|------|--------|------|
| appId | string | 是 | - | 应用ID |
| name | string | 否 | API Key for App: {appId} | API密钥名称 |

**请求示例**:
```json
{
  "appId": "应用ID",
  "name": "我的Agent API密钥"
}
```

**响应示例**:
```json
{
  "id": "key_1234567890",
  "name": "我的Agent API密钥",
  "api_key": "app-1234567890abcdef1234567890abcdef",
  "created_at": "2025-12-30T21:00:00Z"
}
```

## 使用流程

1. **创建应用**：调用 `POST /api/app/create` 创建新的 DIFY 应用
2. **生成 API 密钥**：调用 `POST /api/app/api-key`，Body 传 `{"appId": "应用ID"}` 为应用生成 API 密钥
3. **使用 API 密钥**：使用生成的 API 密钥调用 DIFY 发布态 API（如 workflow run）实现自定义 Agent

## 注意事项

1. 网关默认端口 **8080**，Nacos 默认 **127.0.0.1:8848**（可通过环境变量 `NACOS_SERVER` 覆盖）
2. Console 侧管理/创建应用依赖 Dify 控制台登录态，由 `agent-training-dify-console-sdk` 管理认证
3. 生成的应用 API 密钥仅用于该应用；请妥善保管，避免泄露
4. 可根据需要创建多个应用和 API 密钥