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

### 5.1 画布核心架构（Vue Flow）

平台画布基于 **Vue Flow**（`@vue-flow/core`）实现，核心文件为 `WorkflowCanvas.vue`。

**节点类型注册机制** — 采用元数据驱动，22 种节点类型统一在配置表中声明，新增类型只需修改配置无需改渲染代码：

```typescript
export const metaList: NodeMeta[] = [
  { type: 'start', label: '开始', icon: 'Play', defaultData: {...} },
  { type: 'llm', label: '大模型', icon: 'Robot', defaultData: {...} },
  // ...
]
export const CONFIG_MAP = Object.fromEntries(CONFIG_COMPONENTS)
```

**通用节点 CustomNode** — 所有节点基于 `CustomNode.vue` 统一渲染，通过 CSS 变量 `--node-type-*` 实现类型差异化，运行时状态（running/success/failed）由底部边框颜色反映。

**动态多出口节点** — if-else、question-classifier 等节点的分出的分支数量不固定，通过 `handleTopPct()` 函数计算垂直均匀分布的连接点位置。

**容器节点嵌套** — loop/iteration 在 Dify 中是嵌套结构（loop 容器 → loop-start → 子节点 → loop-end），前端通过 `parentNode` 建立父子关系，实现坐标系统共享与拖拽调整尺寸。

### 5.2 拖拽放置与坐标转换

Vue Flow 使用笛卡尔坐标系（Y 轴向下），HTML5 拖拽 API 返回屏幕坐标，`project()` 函数完成转换：

```typescript
const position = project({
  x: event.clientX - bounds.left,
  y: event.clientY - bounds.top
})
```

放置时通过 `findLoopContainerAtPosition()` 检测落点是否在容器内，自动设置 `parentNode` 和 `zIndex: 1002` 实现嵌套。

### 5.3 增量变更追踪

传统方案每次传输整个图 JSON（可能数十 KB），平台实现字段级增量追踪：

```typescript
// 字段级变更
const recordChange = (nodeId, path, value) => {
  changedData.value[nodeId][path] = value
}
// 差异生成时从原始数据出发，只覆盖变更字段
```

这大幅减少了网络传输量，同时支持细粒度的撤销恢复能力。

### 5.4 变量上下文分析

变量选择器需要知道"当前节点之前有哪些节点输出了哪些变量"，通过 **BFS 有向图遍历**实现：

```typescript
const getPredecessorNodeIds = (nodeId: string): string[] => {
  const visited = new Set<string>()
  const queue = [nodeId]
  while (queue.length) {
    const current = queue.shift()!
    const predecessors = inEdges.filter(e => e.target === current).map(e => e.source)
    for (const pred of predecessors) {
      if (!visited.has(pred)) { visited.add(pred); queue.push(pred) }
    }
  }
  return [...visited]
}
```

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
- `src/components/workflow/WorkflowCanvas.vue`（画布主组件）
- `src/components/workflow/CustomNode.vue`（通用节点）
- `src/components/workflow/nodes/index.ts`（节点类型注册）
- `src/stores/taskStore.ts`（增量状态管理）
- `src/utils/workflowSerializer.ts`（增量序列化）
- `src/utils/workflowTransformer.ts`（Dify DSL → Vue Flow 转换）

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
