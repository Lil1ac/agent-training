# M13：agent-training-web（前端工程）

#Agent实训 #模块详解 #Vue

---

## 一、设计背景

后端已 **微服务化**，前端需 **单页应用（SPA）** 统一承载学生实训与教师管理，并通过 **同一网关入口** 访问 API。技术选型 **Vue 3 + Vite + TypeScript** 兼顾开发体验与类型安全；**Vue Flow** 承担 Dify DSL 的 **可视化编辑**。

**仓库路径**：`agent-training-web/`

---

## 二、技术栈总览

| 类别 | 技术 |
|------|------|
| 框架 | Vue 3、Vite 7、TypeScript |
| 状态/路由 | Pinia、Vue Router 4 |
| UI | Element Plus、Tailwind CSS 4 |
| 画布 | Vue Flow（`@vue-flow/core`） |
| 图表 | ECharts、vue-echarts |
| 网络 | Axios |
| SSE | 封装于 `difySSE.ts` 等 |

---

## 三、路由与布局

### 3.1 学生端 `/learning`

| 路径 | 说明 |
|------|------|
| `/learning/dashboard` | 实训首页 |
| `/learning/training/:taskId/mode` | 标准 / 自由 模式选择 |
| `/learning/training/:taskId/standard` | 标准演练（`WorkflowWorkbench` + `StandardTraining`） |
| `/learning/training/:taskId/experiment` | 自由实验 |
| `/learning/execution-trace` | 执行记录 |
| `/learning/my-statistics` | 个人统计 |

**定义文件**：`src/router/index.ts`  
**布局**：`StudentLayout.vue`

### 3.2 教师端 `/workspace`

| 路径 | 说明 |
|------|------|
| `/workspace` | 工作台 |
| `/workspace/task-manage` | 任务与协议、Hook 配置 |
| `/workspace/pool-monitor` | App 池监控 |
| `/workspace/statistics` | 执行统计 |
| `/workspace/execution-manage` | 执行管理 |
| `/workspace/student-task-progress` | 学生进度 |
| `/workspace/user-manage`、`/workspace/audit-log` | 用户与审计 |

**布局**：`TeacherLayout.vue`  
**守卫**：`meta.requiresTeacher`，非教师重定向（配合 [[M05-user-用户与审计]]）。

---

## 四、HTTP 与统一响应

**`src/utils/request.ts`**（或等价）：

- **baseURL** 指向网关（开发环境经 Vite `proxy` 转发 `/api`）。
- **响应拦截**：解包 [[M01-common-公共模块与统一响应]] 的 `ApiResponse`，`data` 交给业务；错误提取 `error.code` 供 **池退避**、消息提示。

```mermaid
flowchart LR
  API[Axios]
  GW[Gateway_8080]
  SVC[Microservices]
  API --> GW --> SVC
```

---

## 五、工作流编辑器

- **序列化**：将 Vue Flow 节点/边转为 Dify 兼容 JSON；**反序列化**加载任务底图或学生存档。
- **全量保存**：与 [[M08-lab-workflow-学生工作流与自由实验]] 一致，避免后端 merge。
- **节点侧栏**：`NodeSidebar` / 工具区维护节点 `defaultData` 符合 Dify 结构（`workflow-architecture.md` §9）。

---

## 六、SSE 与流式运行

- **标准演练**、部分实验运行通过 **fetch + ReadableStream** 或 **EventSource** 消费 Dify 事件。
- **`difySSE.ts`**：解析事件、错误、停止信号；与 **`/run/stop`** 及 `difyTaskId` 配合。
- **网关** 对 `standard-training` 已加 **防缓冲头**（[[M04-gateway-服务网关]]）；Nginx 生产环境需同样配置。

---

## 七、App 池体验

- **错误码集合**：`poolErrorCodes.ts` 与后端 `PoolErrorCodes` 对齐。
- **退避重试**：见 [[M09-lab-pool-应用池与并发/设计与优化-长文]] §4.8；可在 composable（如 `useWorkflowRun`）中统一封装。
- **池负载指示**：轮询 `/api/lab/admin/pool/stats`（若页面已实现）。

---

## 八、实训增强功能（文档入口）

Hook、回溯、对比实验、调试运行等 **入口与测试步骤**：

- 仓库 **`docs/guides/实训功能前端入口与测试说明.md`**

论文「功能实现」可按该文档拆小节，附截图。

---

## 九、构建与部署

- **开发**：`pnpm dev`，环境变量配置 API 基址。
- **生产**：`pnpm build`，静态资源由 Nginx 托管，`/api` 反代到网关（见 `docs/ops/部署到云主机步骤.md`）。

---

## 十、测试建议

| 类型 | 内容 |
|------|------|
| E2E | Playwright/Cypress 跑通登录 → 进标准演练 → 保存 → 运行 |
| 组件 | Vue Flow 序列化单测 |
| 契约 | Mock `ApiResponse` 形状变更监控 |

---

## 十一、与论文章节对应

- **系统实现-前端子系统**：本章 + 关键页面截图。
- **人机交互**：步骤引导、池繁忙提示文案。

---

## 十二、仓库锚点

- `src/router/index.ts`
- `src/views/WorkflowWorkbench.vue`、`StandardTraining.vue`、`ExecutionTrace.vue`
- `src/composables/useWorkflowRun.ts`
- `src/utils/request.ts`、`src/utils/difySSE.ts`

---

## 十三、延伸阅读

- [[M04-gateway-服务网关]]
- [[M07-lab-standard-标准演练]]
- [[M09-lab-pool-应用池与并发/概览与论文要点]]
- 仓库 `docs/guides/实训功能前端入口与测试说明.md`
- `agent-training-backend/docs/architecture/lab-frontend-backend-map.md`

---

## 十四、状态管理与可复用组合式

- **Pinia**：用户信息、全局 UI 状态（以仓库为准）。
- **composables**：`useWorkflowRun` 等封装 **SSE + 轮询 + 错误映射**，避免页面重复逻辑。

---

## 十五、构建与质量

| 项 | 说明 |
|----|------|
| Vite | 开发 HMR、生产 chunk 分割 |
| ESLint / TS | 类型安全与规范 |
| 环境变量 | `VITE_*` 前缀，不提交密钥 |

---

## 十六、无障碍与国际化（展望）

键盘导航、对比度、`vue-i18n` 预留等，可写入 **总结与展望**，体现实训平台 **可持续演进**。
