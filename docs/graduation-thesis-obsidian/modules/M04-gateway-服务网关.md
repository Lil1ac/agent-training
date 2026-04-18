# M04：service-gateway（服务网关）

#Agent实训 #模块详解 #SpringCloudGateway

---

## 一、设计背景

浏览器与前端 SPA 只能稳定访问 **单一 Origin**（如 `https://lab.example.com`）。若把 6 个微服务端口直接暴露给学生：

1. **CORS 与 Cookie 策略** 爆炸性复杂。
2. **防火墙与安全组** 需开放多端口。
3. **TLS 证书** 需多域名或多 SAN。

**Spring Cloud Gateway** 作为 **边缘入口**（默认 **8080**），基于 **服务发现（Nacos）** 将 `/api/**` 转发到 `lb://agent-service-*`，实现 **统一入口 + 路径分流**。

**仓库路径**：`agent-training-backend/agent-training-service/service-gateway/`  
**路由配置**：`src/main/resources/application.yml` → `spring.cloud.gateway.routes`

---

## 二、路由表全量说明（与实现一致）

| route id | 匹配路径 | 目标服务名 | 备注 |
|----------|----------|------------|------|
| task-service | `/api/task/**` | `agent-service-task` | 任务与任务管理 |
| training-workflow | `/api/student-workflow/**` | `agent-service-lab` | 学生工作流（**旧路由**，已合并） |
| free-mode | `/api/free-mode/**` | `agent-service-lab` | 自由实验（**旧路由**，已合并） |
| training-standard | `/api/standard-training/**` | `agent-service-lab` | 标准演练（**旧路由**，已合并） |
| lab-general | `/api/lab/{mode}/**` | `agent-service-lab` | **统一路由**（mode=standard/experiment） |
| lab-speech | `/api/lab/speech/**` | `agent-service-lab` | 语音 |
| app-management | `/api/app/**` | `agent-service-dify-admin` | Dify 应用管理 |
| knowledge-service | `/api/knowledge/**` | `agent-service-dify-admin` | 知识库 |
| execution-service | `/api/executions/**`, `/api/execution-trace/**` | `agent-service-execution` | 执行与轨迹 |
| user-service | `/api/users/**` | `agent-service-user` | 用户 |
| audit-service | `/api/audit/**` | `agent-service-user` | 审计 |

> **注**：原 `standard-training`、`student-workflow`、`free-mode` 已统一合并为 `LabController` 的 `/api/lab/{mode}/**` 路由

`discovery.locator.enabled: true` 时还可按约定额外暴露服务，但本系统 **以显式 routes 为主**，便于审计与论文制表。

---

## 三、标准演练路由的 SSE 友好头

`training-standard` 上配置了：

- `X-Accel-Buffering: no`：提示 **Nginx** 等反向代理不要缓冲响应体，对 **SSE** 至关重要。
- `Cache-Control: no-cache, no-store, no-transform`：禁止中间层缓存事件流。

**论文表述**：「网关层即完成部分协议优化，业务服务无需重复设置（亦可双保险）」。

---

## 四、路径重写：`/api/workflow` → `student-workflow`

历史或前端别名路径 `/api/workflow/...` 通过 **RewritePath** 转为 `/api/student-workflow...`，避免双套 Controller，属于 **兼容层设计**。

---

## 五、负载均衡与注册发现

- `uri: lb://...` 表示从 **Nacos** 取健康实例 **轮询/加权**（以 Spring Cloud LoadBalancer 配置为准）。
- 某实例下线后，网关自动摘除，前端无感（需等待缓存刷新，论文可一句带过）。

```mermaid
flowchart TB
  subgraph edge [Edge]
    GW[Gateway_8080]
  end
  subgraph backends [Nacos_registered]
    T[agent-service-task]
    L[agent-service-lab]
    E[agent-service-execution]
    U[agent-service-user]
    D[agent-service-dify-admin]
  end
  GW --> T
  GW --> L
  GW --> E
  GW --> U
  GW --> D
```

---

## 六、安全与生产建议（论文「部署」节）

| 项 | 开发 | 生产建议 |
|----|------|----------|
| CORS | 常宽松 | 改为明确 `allowedOrigin` |
| 管理端点 | `gateway,health,info` | 限制 IP 或内网 |
| TLS | 本地 HTTP | 网关终止 TLS |

后端 `service-gateway` 的 CORS 若配置为 `allowedOriginPatterns: "*"`，应在答辩材料中说明 **仅限教学演示环境**。

---

## 七、与前端的关系

前端 `axios` baseURL 指向 **网关根**（如 `http://localhost:8080`），Vite dev 下用 **proxy** 同源规避 CORS。详见 [[M13-web-前端工程]]。

---

## 八、故障排查（可写入「测试」或附录）

| 现象 | 可能原因 |
|------|----------|
| 404 route not found | path 未匹配任一 predicate；检查是否少了 `/api` 前缀 |
| 502 Bad Gateway | 下游未注册到 Nacos 或端口不通 |
| SSE 断流 | 反向代理缓冲；检查 `X-Accel-Buffering` 与超时 |

---

## 九、与论文章节对应

- **总体架构图**：浏览器 — 网关 — 微服务集群。
- **接口设计**：以路由表为「对外 API 拓扑索引」。

---

## 十、仓库延伸阅读

- `agent-training-backend/docs/architecture/lab-frontend-backend-map.md`
- `service-gateway/src/main/resources/application.yml`

---

## 十一、路由匹配顺序：`lab-speech` 必须在 `lab-general` 之前

Spring Cloud Gateway 按 **声明顺序** 匹配 route（具体以版本与配置为准）。由于 `lab-general` 使用前缀 **`/api/lab/**`**，若排在 **`/api/lab/speech/**`** 之前，会导致 **语音请求被错误路由到泛化 lab 规则**。

**论文表述**：「更具体的 Predicate 声明在泛化规则之前，属于 API 网关配置的通用最佳实践。」

---

## 十二、`application.yml` 配置片段（与仓库对照）

以下为 **结构示意**（非完整文件），便于论文截图或附录：

```yaml
spring:
  cloud:
    gateway:
      routes:
        - id: training-standard
          uri: lb://agent-service-lab
          predicates:
            - Path=/api/standard-training/**
          filters:
            - AddResponseHeader=X-Accel-Buffering, no
            - AddResponseHeader=Cache-Control, no-cache, no-store, no-transform
        - id: lab-speech
          uri: lb://agent-service-lab
          predicates:
            - Path=/api/lab/speech/**
        - id: lab-general
          uri: lb://agent-service-lab
          predicates:
            - Path=/api/lab/**
```

---

## 十三、`RewritePath` 与正则捕获组

`training-workflow-alias` 将 `/api/workflow/xxx` 转为 `/api/student-workflow/xxx`，兼容历史前端或第三方脚本。**论文可强调**：「网关承担 **API 演进中的兼容层**，避免后端双份 Controller。」

---

## 十四、与 Nacos 的协作

- 网关启动后从 Nacos 拉取 **`agent-service-*`** 实例列表。
- 服务 **优雅下线**（Unregister）后，网关应在短时间内停止转发；**论文可写**「配合 K8s preStop hook」。

---

## 十五、管理端点与安全

`management.endpoints.web.exposure.include: gateway,health,info` 暴露 **路由调试** 能力。生产应：

- 限制 **IP 白名单** 或 **仅内网**；
- 不与公网 Student 流量共用无鉴权端点。

---

## 十六、与 HTTPS 终止的部署拓扑

```mermaid
flowchart LR
  U[User_Browser]
  N[Nginx_TLS]
  G[Gateway_8080]
  S[Microservices]
  U -->|HTTPS| N
  N -->|HTTP_internal| G
  G --> S
```

**注意**：SSE 经 Nginx 时仍需 **`proxy_buffering off`** 等与 `X-Accel-Buffering` 一致配置（见 `docs/ops/部署到云主机步骤.md`）。

---

## 十七、性能与容量（简述）

| 话题 | 说明 |
|------|------|
| 网关 CPU | TLS 在 Nginx 终止时可降低网关压力 |
| 连接数 | 长连接 SSE 占用 **文件描述符**，需调大 ulimit |
| 超时 | Nginx `proxy_read_timeout` 应大于最长单次实验运行时间 |

---

## 十八、测试清单

1. 每条 route **curl** 通（200/401 符合预期）。
2. 停掉下游服务，网关返回 **502**，前端 Axios 进入错误分支。
3. 标准演练 SSE：经网关完整路径 **不断流**。
