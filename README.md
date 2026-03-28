# Agent 实训平台 (agent-training)

基于 **Dify** 的 Agent 教学/实训全栈示例项目，包含前端（Vue 3 + Vite）与后端（Spring Cloud）两套工程，产品名称为「Agent 实训平台」。

---

## 一、项目概述

本仓库用于演示与训练：如何将 [Dify](https://github.com/langgenius/dify) 与自建业务系统集成，实现「任务管理 → 学生工作流编辑 → 自由实验 / 标准演练 → 执行审计」的完整教学闭环。

### 核心能力

- **任务与 Dify 应用管理**：创建/管理 Dify 应用、API Key，与教学任务绑定。
- **App 池（应用池）**：Dify 应用不再按学生固定绑定；运行时从应用池按需分配（按工作流 / 聊天工作流等模式），用毕释放，供自由实验与标准演练共用。
- **双模式实训（均为动态工作流）**：
  - **自由实验 (EXPERIMENT)**：学生在画布上编排的工作流即运行时的图，从 App 池分配实例后同步草稿并执行，支持工作流编辑与即时运行。
  - **标准演练 (STANDARD)**：同样采用动态工作流（学生编辑的图同步后执行），在此基础上增加步骤协议、Hook 等教学约束，并与执行审计关联。
- **工作流编辑与执行**：前端 Vue Flow 编辑 Dify 工作流 DSL，后端全量透传存储，执行前即时同步到 Dify 再运行。
- **执行审计与统计**：记录运行轨迹、节点耗时等，支持教师端统计与学生端个人统计。
- **用户与权限**：用户管理、教师/学生角色、审计日志等。

### 技术架构概览

| 层级       | 技术选型 |
|------------|----------|
| 前端       | Vue 3、Vite 7、TypeScript、Pinia、Vue Router、Element Plus、Vue Flow、Tailwind CSS 4、ECharts、CodeMirror 6 |
| 后端       | Java 17、Spring Boot 3.2、Spring Cloud 2023、Spring Cloud Alibaba（Nacos） |
| 数据与缓存 | PostgreSQL、Redis |
| 外部系统   | Dify（Console API + 发布态 Service API） |

---

## 二、仓库结构

```
agent-training/
├── README.md                    # 本文件：项目说明与入口
├── docker-compose.yml           # 本地基础设施：PostgreSQL、Redis、Nacos
├── package.json                 # 根目录工具依赖（如 ECharts、uipro-cli，可选）
├── docs/                        # 全仓文档中心，见 docs/README.md
│   ├── README.md                # 文档总索引（优先阅读）
│   ├── ops/                     # 运维：本地运行、生产部署、云主机步骤
│   ├── guides/                  # 实训功能入口与测试说明等
│   ├── 00_Thesis_Vault/         # 论文素材索引与 Obsidian 映射
│   ├── archive/                 # 已归档设计草案
│   ├── graduation-thesis-obsidian/  # 可分模块复制到 Obsidian 的详述
│   └── （根目录 *.md 重定向占位，指向 ops/ / guides/）
├── agent-training-web/          # 前端：Agent 实训平台 Web（Vue 3 + Vite 7）
│   ├── src/
│   │   ├── views/               # 页面：仪表盘、任务、工作流、执行追踪、统计、管理等
│   │   ├── components/          # 通用与业务组件
│   │   ├── layout/              # 布局（StudentLayout、TeacherLayout、MainLayout）
│   │   ├── router/              # 路由：学生端 /learning、教师端 /workspace
│   │   └── ...
│   ├── package.json
│   └── README.md
└── agent-training-backend/      # 后端：Agent 实训平台后端（Spring Cloud）
    ├── agent-training-common/           # 公共实体、工具、分页模型
    ├── agent-training-infrastructure/   # Dify 对接：Console SDK + 发布态 SDK
    ├── agent-training-api/              # 服务间 API 定义（Feign、DTO）
    ├── agent-training-service/          # 微服务：网关、任务、实验室、执行、用户、Dify 管理
    ├── docs/                             # 开发手册、架构说明、API 文档、Dify 分析
    ├── pom.xml
    └── README.md
```

本地开发时如需改 Dify 源码，可在仓库根目录下克隆 Dify，目录名为 `dify/`（已加入 `.gitignore`，不提交）。

---

## 三、子项目说明

### 3.1 前端：agent-training-web

- **技术栈**：Vue 3、Vite 7、TypeScript、Pinia、Vue Router、Element Plus、Vue Flow、Tailwind CSS 4、ECharts、CodeMirror 6 等。
- **角色与路由**：
  - **学生端** `/learning`：实训仪表盘、按任务进入模式选择 → 自由实验/标准演练、工作流编辑、执行追踪、我的统计。
  - **教师端** `/workspace`：工作台、任务管理、执行管理、用户管理、统计、审计日志。
- **与后端通信**：通过网关 `http://localhost:8080` 访问 `/api/**`，可配置 Vite proxy 或环境变量。

详见：[agent-training-web/README.md](agent-training-web/README.md)

### 3.2 后端：agent-training-backend

- **技术栈**：Java 17、Spring Boot 3.2、Spring Cloud 2023、Nacos、MyBatis-Plus、MapStruct-Plus、PostgreSQL、Redis。
- **与 Dify 的集成**：
  - **Console API**（Cookie/CSRF）：应用 CRUD、草稿同步、Draft 运行；自由实验与标准演练均可用动态工作流 + App 池（分配 → 同步草稿 → 执行 → 释放）。
  - **发布态 Service API**（API Key）：Workflow 运行、文件上传、AppInfo（如调试/对比等场景）。
- **微服务与端口**（本地开发）：

| 服务                | 应用名                    | 端口 | 说明                           |
|---------------------|---------------------------|------|--------------------------------|
| service-gateway      | agent-gateway             | 8080 | 网关，统一入口                 |
| service-task         | agent-service-task        | 8081 | 任务、Dify 应用管理           |
| service-execution    | agent-service-execution   | 8083 | 执行审计、轨迹                 |
| service-lab          | agent-service-lab         | 8084 | 学生工作流、自由实验、标准演练 |
| service-user         | agent-service-user        | 8086 | 用户、审计                     |
| service-dify-admin   | agent-service-dify-admin | 8088 | Dify 控制台能力（应用/知识库等）|

- **网关路由示例**：`/api/task/**`、`/api/student-workflow/**`、`/api/standard-training/**`、`/api/app/**`、`/api/executions/**`、`/api/users/**` 等。

详见：[agent-training-backend/README.md](agent-training-backend/README.md)

---

## 四、本地基础设施（Docker）

仓库根目录提供 `docker-compose.yml`，用于启动开发所需的基础服务：

| 服务       | 容器名                 | 主机端口 | 说明                    |
|------------|------------------------|----------|-------------------------|
| PostgreSQL | agent_training_postgres | 5434→5432 | 数据库，需与后端配置一致 |
| Redis      | agent_training_redis   | 16379→6379 | 缓存、锁等              |
| Nacos      | agent_training_nacos   | 8848、9848 | 服务发现与配置          |

启动：

```bash
docker-compose up -d
```

后端 Nacos、数据库、Redis 的地址/端口需与上述一致（或通过 Nacos 配置中心覆盖）。

生产部署详见 **[docs/ops/生产环境部署说明.md](docs/ops/生产环境部署说明.md)**。**老师给了公网 IP 和账号密码**时，按 **[docs/ops/部署到云主机步骤.md](docs/ops/部署到云主机步骤.md)** 一步步操作即可。**本地跑**：使用 profile **dev**，见 **[docs/ops/本地运行说明.md](docs/ops/本地运行说明.md)**。**全部文档入口**：[docs/README.md](docs/README.md)。

---

## 五、本地运行 Dify

本仓库**不包含** Dify 源码。本地开发需自行准备 Dify 环境，任选其一：

1. **克隆到当前项目下**（需改 Dify 源码时）  
   ```bash
   git clone https://github.com/langgenius/dify.git
   ```  
   克隆后 `dify/` 已在 `.gitignore` 中，不会提交。

2. **使用官方 Docker 部署**  
   参考 [Dify 官方文档](https://docs.dify.ai/) 使用 Docker Compose 部署，无需克隆源码。

后端需配置 Dify 控制台地址、Cookie/CSRF（Console SDK）以及发布态 API 的 Base URL 等，见各服务配置与 [agent-training-backend/docs](agent-training-backend/docs)。

---

## 六、快速开始（整体流程）

1. **环境准备**  
   - JDK 17+、Maven 3.6+、Node.js 18+、pnpm/npm/yarn  
   - 启动本地基础设施：在仓库根目录执行 `docker-compose up -d`（PostgreSQL 5434、Redis 16379、Nacos 8848）  
   - 已运行的 Dify 实例（Console + 发布态 API）

2. **后端**  
   - 在 `agent-training-backend` 下配置 Nacos 及各服务数据库、Redis、Dify 相关配置（数据库端口 5434、Redis 16379）。  
   - 按需启动：先确保 Nacos 可访问，再启动各微服务（或 IDE 运行各 `*Application`）。  
   - 网关入口：`http://localhost:8080`。

3. **前端**  
   - 在 `agent-training-web` 下执行 `pnpm install`（或 npm/yarn），配置 API 基地址指向 `http://localhost:8080`。  
   - 执行 `pnpm dev`（或 `npm run dev`），访问本地前端地址（如 `http://localhost:5173`）。

4. **使用**  
   - 登录后根据角色进入学生端或教师端，创建任务、配置 Dify 应用，学生进行自由实验或标准演练，教师查看执行与统计。

---

## 七、文档索引

| 位置 | 说明 |
|------|------|
| **[docs/README.md](docs/README.md)** | **全仓文档中心**：运维、指南、论文 Vault、Obsidian 约定 |
| [agent-training-web/README.md](agent-training-web/README.md) | 前端项目说明、脚本、环境变量 |
| [agent-training-backend/README.md](agent-training-backend/README.md) | 后端模块、服务、构建、快速开始 |
| [agent-training-backend/docs/README.md](agent-training-backend/docs/README.md) | 后端文档索引（开发手册、架构、API、Dify 分析、历史） |
| [agent-training-backend/docs/DEVELOPER_GUIDE.md](agent-training-backend/docs/DEVELOPER_GUIDE.md) | 开发流程、规范、核心类与配置 |
| [agent-training-backend/docs/API_DOCS.md](agent-training-backend/docs/API_DOCS.md) | 动态创建 Dify 应用与 API Key 的 HTTP API |
| [agent-training-backend/docs/architecture/workflow-architecture.md](agent-training-backend/docs/architecture/workflow-architecture.md) | 工作流保存/执行策略与双模式 |
| [docs/00_Thesis_Vault/README.md](docs/00_Thesis_Vault/README.md) | 论文素材与代码锚点 |
| [docs/ops/](docs/ops/) | 本地运行、生产部署、云主机步骤 |
| [docs/guides/](docs/guides/) | 实训功能与测试说明 |

---

## 八、许可证与引用

- 本仓库为示例/训练项目，子项目与依赖的许可证见各自目录。  
- Dify 使用请遵循其官方仓库的许可证与文档。
