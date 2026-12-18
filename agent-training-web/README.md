# Agent 学习平台 · 前端 (agent-training-web)

Agent 学习平台的 Web 前端，基于 Vue 3、Vite 和 TypeScript。学员可在 `/learning/tests` 浏览并参加公开测试，发布者可在 `/workspace/tests` 发布测试和复核答卷。

**文档**：全仓索引见 [docs/README.md](../docs/README.md)；实训功能入口与自测步骤见 [docs/guides/实训功能前端入口与测试说明.md](../docs/guides/实训功能前端入口与测试说明.md)。

---

## 一、技术栈

| 类别 | 技术 |
|------|------|
| 框架与构建 | Vue 3、Vite 7、TypeScript |
| 状态与路由 | Pinia、Vue Router 4 |
| UI 与样式 | Element Plus、CSS 主题变量 |
| 工作流编辑 | Vue Flow（@vue-flow/core） |
| 图表与可视化 | ECharts、vue-echarts |
| 代码编辑 | CodeMirror 6、vue-codemirror |
| 网络与工具 | Axios、marked、DOMPurify、@tsparticles |

---

## 二、功能与路由

以下路径相对于应用根目录 `/agent/`，例如开发环境的测试列表为 `http://localhost:5173/agent/learning/tests`。

### 2.1 学习区（`/learning`）

- **仪表盘** `/learning/dashboard`：实训总览、任务入口。
- **训练模式选择** `/learning/training/:taskId/mode`：选择「自由实验」或「标准演练」。
- **工作台** `/learning/training/:taskId/experiment` 或 `.../standard`：Vue Flow 工作流编辑与运行（自由实验 / 标准演练）。
- **执行追踪** `/learning/execution-trace`：查看自己的运行记录与详情。
- **我的统计** `/learning/my-statistics`：个人执行统计与可视化。
- **公开测试** `/learning/tests`，进入 `/learning/tests/:examId` 参加、答题和查看排行榜。交卷回执与评测结果可从通知铃铛查看。

### 2.2 教师端（`/workspace`，需教师或管理员角色）

- **工作台** `/workspace`：教师仪表盘。
- **统计** `/workspace/statistics`：执行统计与分析。
- **任务管理** `/workspace/task-manage` 支持导入[平台工作流示例](../docs/examples/offline-workflow.json)、配置步骤和发布。
- **执行管理** `/workspace/execution-manage`：学生执行记录与审计。
- **测试管理** `/workspace/tests`，发布测试后进入 `/workspace/tests/:examId` 查看答卷和自动评测结果。
- **学员进度** `/workspace/student-task-progress`。

### 2.3 管理端（`/admin`，仅管理员）

- `/admin/users` 和 `/admin/audit` 分别用于用户管理和操作审计。
- `/admin/workflow-models` 和 `/admin/knowledge-archive` 分别用于模型配置和知识库归档管理。

### 2.4 通用

- **登录** `/login`：登录后按角色跳转到对应入口。

---

## 三、项目结构（概要）

```
agent-training-web/
├── src/
│   ├── views/           # 页面组件（仪表盘、工作流、执行、管理页等）
│   ├── components/      # 通用与业务组件（布局、工作流、实验分析等）
│   ├── layout/          # 布局（PortalLayout、StudentLayout、TeacherLayout、AdminLayout）
│   ├── router/          # 路由定义与守卫
│   ├── composables/     # 组合式 API（如 useAuth）
│   ├── App.vue
│   └── main.ts
├── package.json
├── vite.config.*
└── README.md
```

---

## 四、环境要求

- **Node.js** 22.12+（含 Node.js 类型剥离测试）
- **包管理器**：本地使用 pnpm，CI 使用 `npm ci` 和已提交的 `package-lock.json`

---

## 五、开发与构建

### 安装依赖

```bash
pnpm install
```

### 本地开发

```bash
pnpm dev
# 或 npm run dev
```

打开 `http://localhost:5173/agent/`。Vite 将 `/agent/api/**` 代理到本地网关（8080），配置见 [vite.config.js](vite.config.js)。

### 类型检查

```bash
pnpm typecheck
# 或 npm run typecheck
```

类型检查覆盖 TypeScript 源码和 Vue 模板，生产构建由下方的命令单独执行。

### 画布与运行回归

```bash
pnpm test:graph
pnpm test:runtime
```

### 构建生产

```bash
pnpm build
# 或 npm run build
```

产物在 `dist/`。

### 预览生产构建

```bash
pnpm preview
# 或 npm run preview
```

---

## 六、与后端对接

- 前端请求使用网关的 `/agent/api/**` 前缀。
- 学生工作流使用 `/agent/api/lab/{mode}/**`，`mode` 为 `standard` 或 `experiment`。执行与停止接口见[实训联调路由](../agent-training-backend/docs/architecture/lab-frontend-backend-map.md)。
- 执行记录使用 `/agent/api/executions/**` 和 `/agent/api/execution-trace/**`。
- 登录态与用户信息由前端与后端约定（如 Token、用户信息存 localStorage），路由守卫根据角色跳转到对应入口。

---

## 七、独立工作流样例

教师可在任务管理导入[聊天](../docs/examples/chat-workflow.json)、[双语言代码](../docs/examples/code-workflow.json)、[课程查询工具](../docs/examples/mcp-workflow.json)或[文档](../docs/examples/document-workflow.json)。按[本地说明](../docs/ops/本地运行说明.md#平台工作流)配置实际可用的模型、工具和执行服务。学生在实训页选择对应任务，刷新后可打开运行记录继续同一会话。完成独立练习后，可导入[研学预约助手](../docs/examples/visit-workflow.json)，按[示例步骤](../docs/ops/本地运行说明.md#一次串起四种能力)验证资料修订、工具调用和上下文隔离。

## 八、相关文档

- 仓库根目录 [README.md](../README.md)：整体项目说明与文档索引。
- 后端 [agent-training-backend/README.md](../agent-training-backend/README.md)：接口与网关路由说明。
