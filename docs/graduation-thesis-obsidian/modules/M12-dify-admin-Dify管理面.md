# M12：service-dify-admin（Dify 管理面）

#Agent实训 #模块详解 #Dify

---

## 一、设计背景

教师需要在平台内 **创建/绑定 Dify 应用**、维护 **知识库/数据集** 等，这些操作对应 Dify **控制台能力**（Console API），与学生端 **跑工作流**（主要在 lab + Console 草稿）不同。

若把大量 Console 调用散落在 **service-task** 或 **service-lab**，会导致：

1. **职责模糊**：任务服务既管「任务定义」又管「Dify 资源 CRUD」的底层细节。
2. **密钥与权限扩散**：管理类接口与运行类接口难以分别做 **速率限制与审计**。

**`service-dify-admin`**（端口 **8088**）集中封装 **Dify 管理面**，网关路径 **`/api/app/**`**、**`/api/knowledge/**`**。

**仓库路径**：`agent-training-backend/agent-training-service/service-dify-admin/`

---

## 二、与 infrastructure 的关系

实际 HTTP 调用由 **`agent-training-dify-console-sdk`**（[[M03-infrastructure-Dify双通道SDK]]）完成；本服务写 **业务编排**：参数校验、与任务服务协作、错误转 `BusinessException` 等。

**原则**：业务不直接拼 Cookie/CSRF，由 SDK + 配置负责。

---

## 三、能力范围（论文可制表）

| 领域 | 典型能力 | 网关前缀 |
|------|----------|----------|
| 应用管理 | 创建应用、同步元数据、与教学任务绑定配合 | `/api/app/**` |
| 知识库 | 数据集 CRUD、文档上传（若实现） | `/api/knowledge/**` |

具体端点以 **`DifyAppManagementController`**、**`KnowledgeBaseController`** 为准。

---

## 四、与任务级 API Key 的关系

- **工作流执行**使用 **任务表存储的 `difyApiKey`**（[[M06-task-任务仓库与教学定义]]），不依赖全局 `api-key`。
- **知识库** 常用环境变量 **`DIFY_KNOWLEDGE_API_KEY`**（仅 admin 服务），与任务 key **分离**，降低误用风险。

---

## 五、与前端协作

- 教师 **任务管理** 页配置 Dify 应用、发布 Key 等，XHR 经网关打到 **dify-admin** 或 **task**（以实际分工为准：任务元数据在 task，纯 Dify CRUD 在 admin）。
- 论文可画 **「教师配置 → task 表 + Dify 侧资源」** 序列图。

```mermaid
flowchart LR
  TM[TaskManage_UI]
  GW[Gateway]
  TASK[service_task]
  ADMIN[service_dify_admin]
  DIFY[Dify_Console]
  TM --> GW
  GW --> TASK
  GW --> ADMIN
  ADMIN --> DIFY
```

---

## 六、安全

| 项 | 说明 |
|----|------|
| 权限 | 仅教师/管理员角色可访问管理 API |
| 密钥 | `DIFY_AUTH_*`、`DIFY_KNOWLEDGE_API_KEY` 来自环境变量，不入库 |
| 审计 | 敏感操作可记 [[M05-user-用户与审计]] |

---

## 七、故障排查

| 现象 | 可能原因 |
|------|----------|
| 401/403 | Console 登录失效，检查 Redis 中 token 与 SDK 刷新 |
| 404 | Dify 版本升级导致 path 变更，需对齐 SDK |

---

## 八、与论文章节对应

- **相关技术**：Dify 二次开发与管理 API。
- **详细设计**：管理面微服务独立部署的意义。

---

## 九、仓库锚点

- `DifyAppManagementController`
- `KnowledgeBaseController`
- `agent-training-backend/docs/API_DOCS.md`（动态创建应用等 HTTP 说明）

---

## 十、延伸阅读

- [[M03-infrastructure-Dify双通道SDK]]
- [[M06-task-任务仓库与教学定义]]
- [[M04-gateway-服务网关]]

---

## 十一、与业务微服务的边界

| 归属 | 职责 |
|------|------|
| dify-admin | Dify 应用/知识库 **生命周期管理**、Console 通道调用 |
| service-lab / task | **教学任务定义、学生侧运行编排**（不替代 Dify 运行时） |

论文可用 **一张边界图** 说明「管理面」与「运行面」分离，降低 **密钥面** 与 **学生流量** 的耦合。

---

## 十二、版本兼容与升级风险

Dify 小版本升级可能变更 **REST path 或字段**；管理面代码需 **锁定测试环境版本** 或在 CI 中做 **契约测试**。论文 **总结与展望** 可写 **OpenAPI 对齐、自动化回归**。

---

## 十三、知识库操作的安全注意

批量导入、删除知识库等操作 **不可逆**；建议 **双确认 + 操作人审计**（与 [[M05-user-用户与审计]] 联动叙述）。

---

## 十四、论文可引用表述

> 将 Dify 管理操作 **收敛到独立微服务**，可在不暴露 Console 凭证给学生端的前提下，完成 **应用与知识库的运维自动化**，符合最小权限原则。
