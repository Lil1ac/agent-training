# M03：agent-training-infrastructure（Dify 双通道 SDK）

#Agent实训 #模块详解 #Dify

---

## 一、设计背景

Dify 同时提供：

1. **控制台（Console）能力**：登录后可管理应用、编辑 **草稿（Draft）**、以 **当前草稿** 运行工作流（常配合 Cookie/CSRF）。
2. **发布态 Service API**：使用 **API Key** 调用已发布应用，适合第三方集成与固定版本运行。

本教学系统既要 **学生编辑的图即运行图**（草稿同步），又要支持 **按任务绑定发布 Key** 的调试/对比场景，因此 infrastructure 层拆为 **两个 SDK 子模块**，避免业务代码混用两种鉴权模型。

**仓库路径**：`agent-training-backend/agent-training-infrastructure/`

| 子模块 | 技术栈倾向 | 鉴权 |
|--------|------------|------|
| `agent-training-dify-console-sdk` | Feign + 会话 | Cookie / CSRF / Redis 缓存 token |
| `agent-training-dify-published-sdk` | WebClient 等 | `Authorization: Bearer <api_key>` |

---

## 二、Console SDK：教学运行主路径的基石

### 2.1 能力范围（与论文对应）

- 应用列表、草稿读写、**update-draft**、**run draft（SSE）** 等（以实际 Client 接口为准）。
- 与 **App 池** 配合：池内每个槽位对应一个 Dify `app_id`，学生运行前把 **当前 graph JSON** 推到该 App 的草稿再执行（见 [[M09-lab-pool-应用池与并发/概览与论文要点]]、[[M09-lab-pool-应用池与并发/设计与优化-长文]]）。

### 2.2 为何不能只用 API Key

发布态通常对应 **固定已发布版本**；课堂要求 **画布上改完即跑**，与 Dify 产品模型中的 **Draft** 生命周期一致，因此 **标准演练 / 自由实验主路径** 走 Console。

### 2.3 认证与多实例

Console 登录态可在 **Redis** 中共享，避免 `service-lab` 多实例重复登录打爆 Dify。具体 key 设计与刷新策略以仓库实现为准。

```mermaid
sequenceDiagram
  participant Lab as service_lab
  participant SDK as console_sdk
  participant Dify as Dify_Console
  Lab->>SDK: syncDraft(appId, graph)
  SDK->>Dify: HTTP with session
  Lab->>SDK: runDraftStream(appId, inputs)
  SDK->>Dify: SSE
  Dify-->>Lab: events
```

---

## 三、Published SDK：发布态与任务级 Key

### 3.1 能力范围

- Workflow 运行、文件上传、AppInfo 等（见仓库 `DIFY-app-api/java-dify-app-sdk.md`）。

### 3.2 与任务表关系

每个 **Task** 可存 **任务级 `difyApiKey`**：工作流执行、部分查询走发布态，**不依赖** 全局单一 Key，实现多课堂、多任务隔离。

### 3.3 与知识库全局 Key 区分

**`DIFY_KNOWLEDGE_API_KEY`** 往往只给 `service-dify-admin` 做数据集/知识库管理，与「学生跑工作流」分离，降低密钥泄露面（见 [[M12-dify-admin-Dify管理面]]）。

---

## 四、分层与 Facade 原则

业务 Service **禁止** 直接注入 SDK 内部 `*Manager` 低层类；应通过 **Facade / Client** 统一入口（仓库 `ARCH_PRINCIPLES.md`、`VIBE_RULES` 类文档）。论文可强调：

- **依赖倒置**：业务依赖接口，测试可 Mock Feign。
- **安全**：邮箱密码、Cookie 不进入业务方法参数，由拦截器与配置注入。

---

## 五、错误与超时

- Dify 侧 4xx/5xx 应被 SDK 或 Facade 转为 **`DifyException`** 或 `BusinessException`，最终落到 [[M01-common-公共模块与统一响应]] 的统一 JSON。
- SSE 长连接需配置 **读超时**、**断线重连**策略（以前端 `difySSE.ts` 与后端 WebClient 配置为准）。

---

## 六、与论文「相关技术」章节

可对比表格：

| 维度 | Console 草稿路径 | 发布态 API Key |
|------|------------------|----------------|
| 适用场景 | 教学编辑态、池化动态图 | 固定应用、联调、第三方 |
| 鉴权复杂度 | 高（会话） | 低（单头） |
| 与 App 池 | 强绑定 | 一般不经过池（视产品设计） |

---

## 七、边界

- **不包含** 业务规则（步骤协议、步骤校验在 lab）。
- **不包含** 网关路由（在 [[M04-gateway-服务网关]]）。

---

## 八、仓库延伸阅读

- `agent-training-backend/docs/DIFY-app-api/java-dify-app-sdk.md`
- `agent-training-backend/docs/architecture/workflow-architecture.md`
- `agent-training-backend/docs/architecture/ARCH_PRINCIPLES.md`
- `agent-training-dify-console-sdk/`、`agent-training-dify-published-sdk/` 包内 README 或主 Client 类

---

## 九、Console 会话：多实例与 Redis（设计级）

当 `service-lab` **水平扩展** 为多 Pod/多进程时，若各实例各自登录 Dify Console，会导致：

1. **登录频率过高** 触发 Dify 限流；
2. **会话不一致** 导致偶发 401。

**思路**：由 SDK 或认证组件将 **会话 token / cookie** 存入 **Redis**，带 TTL 与刷新策略，使集群内 **共享同一逻辑会话**（实现细节以仓库 `dify-console-sdk` 与配置为准）。

```mermaid
flowchart LR
  L1[lab_instance_1]
  L2[lab_instance_2]
  R[(Redis_session)]
  D[Dify_Console]
  L1 --> R
  L2 --> R
  L1 --> D
  L2 --> D
```

---

## 十、环境变量与配置清单（论文「部署」可引用）

| 变量/配置 | 用途 | 典型消费方 |
|-----------|------|------------|
| `DIFY_API_BASE_URL` | Console API 根 | Console SDK |
| `DIFY_TRAINING_BASE_URL` | 训练侧 API 根（若与 Console 分离） | lab / task |
| `DIFY_AUTH_EMAIL` / `DIFY_AUTH_PASSWORD` | 控制台登录 | Console SDK |
| `DIFY_KNOWLEDGE_API_KEY` | 知识库 | dify-admin |
| 任务级 `difyApiKey` | 发布态运行 | DB 任务表，lab 运行态读取 |

**勿**在论文正文中粘贴真实密钥；用占位符表示。

---

## 十一、Draft Hash 与「同步冲突」（Sync-Before-Run 细节）

Dify 草稿常带 **hash / version** 字段。执行前 **拉取最新 hash 并注入** 再 `update-draft`，可减少 **覆盖冲突**（仓库 `workflow-architecture.md` §2.2）。论文可用 **两阶段**：Read hash → Write draft → Run。

---

## 十二、发布态 SDK：WebClient 与连接池

`agent-training-dify-published-sdk` 使用 **WebClient** 时，应配置 **连接池大小** 与 **超时**，避免高并发下 **连接耗尽**。可与 **App 池** 并发模型一并讨论（[[M09-lab-pool-应用池与并发/设计与优化-长文]]）。

---

## 十三、Dify 版本升级风险

| 风险 | 缓解 |
|------|------|
| API path 变更 | SDK 集中改一处 + 集成测试 |
| SSE 事件格式变更 | 前端 `difySSE.ts` 与后端解析双端回归 |
| 认证策略变更 | 隔离 Console SDK，业务无感 |

---

## 十四、与论文「相关技术」小节的话术建议

> 本系统同时对接 Dify 的 **控制台会话通道** 与 **OpenAPI Key 通道**：前者支撑「编辑即运行」的教学路径，后者支撑任务级密钥与知识库管理，二者在 **基础设施层分 SDK 实现**，业务层仅依赖稳定 Facade。

---

## 十五、安全审计检查点

- SDK 日志中 **禁止** 打印完整 API Key 与 Cookie。
- 生产环境 **TLS** 校验 Dify 服务端证书。

---

## 十六、测试建议

1. Mock WebClient/Feign，对 SDK 做单元测试（错误码映射）。
2. 联通测试：单测环境对接真实 Dify 开发实例，跑通 **sync + run** 最小用例。
