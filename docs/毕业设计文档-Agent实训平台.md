# Agent 实训平台项目文档

> 本文档为毕业论文撰写参考，涵盖系统的完整技术架构、功能设计和实现细节。

---

## 第1章 绪论

### 1.1 项目背景与意义

Agent 实训平台（Agent Training Platform）是一个面向计算机专业学生的 AI Agent 开发实训系统，基于 Dify 工作流平台构建，集成了任务管理、工作流编辑、实验执行、执行审计等功能。

**核心价值：**
- **可视化工作流编辑**：通过 Vue Flow 画布让学生直观理解 Agent 工作流概念
- **实时执行反馈**：Sync-Before-Run 策略保证"画布上改完即跑"的教学实时性
- **过程可追溯**：完整记录执行轨迹，支持双轨迹对比、输入回填等复盘教学
- **资源高效利用**：App Pool 池化机制实现多学生分时复用有限的 Dify App 实例

### 1.2 研究问题与设计决策

**核心问题：如何在教学中实时反映学生编辑内容？**

| 方案 | 能否实时同步编辑 | 可行性分析 | 结论 |
|------|----------------|------------|------|
| Published API | ❌ 需发布后才能生效 | 教育场景无法接受发布审核环节 | 不适用 |
| 引擎直调 | ✅ 可以 | 源码修改工程量大，破坏升级路径 | 不可行 |
| **Console API** | ✅ 直接操作草稿 | Dify 提供 Draft Run 接口 | **最终选择** |

**Console API 的代价——App Pool 池化：**

Console API 要求每个学生独占一个 Dify App（草稿与运行绑定同一 App ID）。若 30-50 人课堂为每人固定分配一个 App，Dify App 数量随学生数线性增长，成本不可控。

解决方案：**App Pool 池化机制**，实现多学生分时复用有限个 Dify App 实例。

---

## 第2章 系统总体架构

### 2.1 技术栈概览

| 层次 | 技术选型 |
|------|----------|
| **前端** | Vue 3 + Vite 7 + TypeScript + Pinia + Vue Router + Element Plus + Vue Flow + Tailwind CSS 4 + ECharts |
| **后端** | Java 17 + Spring Boot 3.2 + Spring Cloud 2023 + Spring Cloud Alibaba (Nacos) + MyBatis-Plus + MapStruct-Plus |
| **数据层** | PostgreSQL (5434) + Redis (16379) |
| **外部集成** | Dify (Console API + Published Service API) |
| **容器化** | Docker + Docker Compose |

### 2.2 系统架构图

```
┌─────────────────────────────────────────────────────────────────┐
│                        前端层 (Vue 3 SPA)                        │
│  学生门户 (/learning)          │         教师门户 (/workspace)   │
└─────────────────────────────────────────────────────────────────┘
                                   │
                                   ▼
┌─────────────────────────────────────────────────────────────────┐
│              service-gateway (8080) - Spring Cloud Gateway      │
│           统一入口 · JWT 鉴权 · 路由转发 · SSE 头配置             │
└─────────────────────────────────────────────────────────────────┘
                                   │
        ┌──────────┬──────────┬──────────┬──────────┬───────────┐
        ▼          ▼          ▼          ▼          ▼            ▼
   service-task service-lab service-execution service-user service-dify-admin
     (8081)      (8084)       (8083)      (8086)      (8088)
                                   │
                                   ▼
┌─────────────────────────────────────────────────────────────────┐
│                     基础设施层                                  │
│  ┌─────────────────┐         ┌──────────────────────────────┐  │
│  │ Dify Console SDK│         │ Dify Published SDK           │  │
│  │ (Cookie/CSRF)   │         │ (API Key)                     │  │
│  └─────────────────┘         └──────────────────────────────┘  │
│                         Dify 平台                               │
└─────────────────────────────────────────────────────────────────┘
```

### 2.3 微服务模块职责

| 服务名 | 端口 | 核心职责 | 关键 API 前缀 |
|--------|------|----------|---------------|
| service-gateway | 8080 | 统一入口、JWT 验证、路由、SSE 头 | `/agent/api/**` |
| service-task | 8081 | 任务定义、Step Protocol 管理 | `/agent/api/task/**` |
| service-lab | 8084 | App 池、双模式实训、语音 | `/agent/api/lab/**`, `/agent/api/student-workflow/**`, `/agent/api/standard-training/**`, `/agent/api/workflow/**` |
| service-execution | 8083 | 执行轨迹、统计聚合 | `/agent/api/executions/**`, `/agent/api/execution-trace/**` |
| service-user | 8086 | 用户管理、认证、审计日志、SSO | `/agent/api/users/**`, `/agent/api/auth/**`, `/agent/api/audit/**`, `/agent/api/sso/**` |
| service-dify-admin | 8088 | Dify Console SDK 封装 | `/agent/api/app/**`, `/agent/api/knowledge/**` |

### 2.4 Maven 多模块结构

```
agent-training-backend/
├── agent-training-common/              # 共享实体、工具类、分页模型 (PageResult<T>)
├── agent-training-infrastructure/      # Dify SDK 层
│   ├── agent-training-dify-console-sdk/      # Console API (Cookie/CSRF 认证)
│   └── agent-training-dify-published-sdk/     # Published API (API Key 认证)
├── agent-training-api/                 # Feign 客户端和 DTO 定义
└── agent-training-service/              # 微服务业务逻辑
    ├── service-gateway (8080)          # Spring Cloud Gateway
    ├── service-task (8081)             # 任务管理
    ├── service-execution (8083)        # 执行审计
    ├── service-lab (8084)              # 核心实训逻辑
    ├── service-user (8086)             # 用户管理
    └── service-dify-admin (8088)       # Dify 管理面
```

---

## 第3章 核心业务架构

### 3.1 Dify SDK 双通道设计

**架构约束：业务层只通过 Client 类调用，严禁直接依赖 Feign 或 Manager。**

#### 3.1.1 Console SDK（Cookie/CSRF 认证）

**包路径**：`com.dify.infra.console`
**入口类**：`DifyAppClient`、`DifyWorkflowClient`

| 功能 | Client 方法 | 说明 |
|------|-----------|------|
| 应用管理 | `DifyAppClient.getAppList()` | 列表/创建/删除 Dify App |
| 草稿同步 | `DifyWorkflowClient.syncWorkflowDraft()` | 同步 graph_data 到 Dify 草稿 |
| 草稿执行 | `DifyWorkflowClient.runWorkflowDraft()` | Draft Run SSE 流式执行 |

#### 3.1.2 Published SDK（API Key 认证）

**包路径**：`com.dify.infra.app`
**入口类**：`DifyAppWorkflowClient`、`DifyAppInfoClient`、`DifyAppFilesClient`

| 功能 | Client 方法 | 说明 |
|------|-----------|------|
| 工作流执行 | `DifyAppWorkflowClient.runWorkflowStream()` | 发布态 SSE 执行 |
| 应用信息 | `DifyAppInfoClient.getAppInfo()` | 获取 app info/parameters |
| 文件上传 | `DifyAppFilesClient.uploadFile()` | 文件上传 |

### 3.2 工作流保存策略（Full Pass-through）

**核心原则**：前端（Vue3 + Vue Flow）为单一真实数据源（Single Source of Truth）。

- 前端负责构建完整的符合 Dify DSL 规范的 JSON 对象
- 后端接收后直接存入 PostgreSQL 的 `graph_data` 字段（jsonb 类型）
- **无后端解析、无 DSL 合并**，数据完全无损

```
保存阶段：
Frontend (Vue Flow) → Controller → Service → PostgreSQL (graph_data jsonb)
```

### 3.3 工作流执行策略（Sync-Before-Run）

**触发时机**：仅在用户点击"运行"时执行

```
1. Fetch Hash:  调用 Dify API 获取当前 App 的最新 Draft Hash
2. Inject Hash: 将获取的 Hash 注入到本地工作流 JSON 中
3. Sync:        调用 Dify update-draft 接口，强制将本地 JSON 覆盖 Dify 草稿
4. Execute:     同步成功后，调用 Dify run 接口执行工作流
```

**时序图：**

```mermaid
sequenceDiagram
    participant FE as 前端 Vue
    participant Lab as service-lab
    participant Pool as App Pool
    participant Dify as Dify Console

    FE->>Lab: run_stream(graph)
    Lab->>Pool: allocate(mode, userId)
    Pool-->>Lab: difyAppId
    Lab->>Dify: GET /draft 获取 hash
    Dify-->>Lab: hash
    Lab->>Lab: injectHashIntoGraph(graph, hash)
    Lab->>Dify: POST /draft 同步草稿
    Lab->>Dify: POST /run SSE执行
    Dify-->>Lab: SSE stream
    Lab-->>FE: SSE透传
    Note over Lab: 执行完成
    Lab->>Pool: release(difyAppId, userId)
```

### 3.4 App Pool 动态分配架构

**核心创新**：解决 Console API "一人一 App"方案在教学场景下的资源浪费问题。

#### 3.4.1 池化架构

```
┌─────────────────────────────────────────────────────┐
│         workflow_app_pool 表（PostgreSQL）           │
│  id | app_id | app_mode | status | locked_by_user   │
│  ─────────────────────────────────────────────────  │
│  槽位1 | dify-xxx | workflow | idle | null         │
│  槽位2 | dify-yyy | workflow | busy | student-A    │
└─────────────────────────────────────────────────────┘
       ↑ 原子分配（SKIP LOCKED）      ↑ Redis 运行锁
```

两个独立池：`workflow`（普通工作流）和 `advanced-chat`（语音/多轮对话）

#### 3.4.2 原子分配 SQL

```sql
UPDATE workflow_app_pool
SET status='busy', locked_by_user_id=#{userId}, locked_at=NOW()
WHERE id = (
    SELECT id FROM workflow_app_pool
    WHERE status='idle' AND app_mode=#{mode}
    ORDER BY id LIMIT 1
    FOR UPDATE SKIP LOCKED
)
RETURNING app_id
```

- `SKIP LOCKED`：跳过已锁行而非等待，解决高并发下长事务阻塞
- `RETURNING`：单 SQL 完成分配+返回值，减少一次 DB 往返

#### 3.4.3 三源一致性

| 数据源 | 内容 | 不一致诱因 |
|--------|------|-----------|
| PostgreSQL | 槽位 idle/busy 真相 | 进程崩溃未 release |
| Redis 运行互斥锁 | 同用户并发互斥 | TTL 与执行时长不匹配 |
| Redis 运行登记表 | 谁在跑、taskId | 与 DB 更新顺序竞态 |

**补偿机制**：
- 定时调度回收（每1分钟）
- 分配前回收（reclaim-on-allocate）
- 强制释放后三源同步清理

### 3.5 双模式实训设计

| 维度 | EXPERIMENT 自由实验 | STANDARD 标准演练 |
|------|--------------------|--------------------|
| 教学目标 | 探究式学习，激发创新思维 | 引导式学习，掌握核心知识点 |
| 学生自由度 | 高：任意编辑工作流 | 中：只能在当前步骤允许范围内编辑 |
| 步骤约束 | 无 | 必须按顺序完成 Step Protocol |
| 进度跟踪 | 无 | `current_step_index`、`completed_steps` |
| 适用场景 | 课后练习、创新尝试 | 课堂教学、知识点掌握 |

#### 3.5.1 Step Protocol（步骤协议）

定义于 `task_repository.standard_step_protocol`（jsonb）：

```json
{
  "steps": [
    {
      "stepId": "step_1",
      "title": "配置开始节点",
      "allowedNodeTypes": ["start"],
      "validators": [
        { "type": "node_count", "nodeType": "start", "min": 1, "max": 1 }
      ]
    }
  ]
}
```

#### 3.5.2 步骤状态机

```
LOCKED → VALIDATABLE → VALIDATED → COMPLETED
   ↑                            ↓
   ←←←←←←←（未通过校验可重编辑）←←←←←←
```

| 状态 | 说明 | 可执行动作 |
|------|------|-----------|
| LOCKED | 当前步骤不可编辑 | 无 |
| VALIDATABLE | 可编辑，可校验 | validate |
| VALIDATED | 已通过校验但未确认 | complete |
| COMPLETED | 已确认完成 | next（解锁下一步） |

---

## 第4章 数据库设计

### 4.1 核心表结构

#### 4.1.1 task_repository（任务仓库）

```sql
CREATE TABLE task_repository (
    id                      UUID PRIMARY KEY,
    name                    VARCHAR(255),
    description             TEXT,
    dify_app_id             VARCHAR(255),         -- 关联的 Dify 应用 ID
    dify_api_key            VARCHAR(255),         -- 任务级 Dify API Key
    template_graph          JSONB DEFAULT '{}'::jsonb, -- 任务初始工作流 DSL
    task_type               VARCHAR(50),          -- 任务类型
    standard_step_protocol  JSONB DEFAULT '{}'::jsonb, -- 标准演练步骤协议
    difficulty              VARCHAR(50),
    tags                    VARCHAR(255),         -- 标签，逗号分隔
    sort_order              INTEGER DEFAULT 0,    -- 显示顺序
    dify_graph              JSONB DEFAULT '{}'::jsonb, -- 参考答案或 Dify 图数据
    publish_status          VARCHAR(20) DEFAULT 'DRAFT', -- DRAFT | PUBLISHED
    published_at            TIMESTAMPTZ,
    dify_app_name           VARCHAR(255),
    dify_app_mode           VARCHAR(50),
    dify_graph_updated_at   TIMESTAMPTZ,
    test_cases              JSONB DEFAULT '[]'::jsonb, -- 测试用例
    created_at              TIMESTAMPTZ,
    updated_at              TIMESTAMPTZ,
    deleted                 INTEGER DEFAULT 0
);
```

#### 4.1.2 student_workflow（学生工作流）

```sql
CREATE TABLE student_workflow (
    id                      UUID PRIMARY KEY,
    user_id                 UUID NOT NULL,
    task_id                 UUID NOT NULL,
    mode                    VARCHAR(20),          -- 'standard' | 'experiment'
    graph_data              JSONB NOT NULL,       -- 学生工作流完整 DSL
    current_step_index      INTEGER DEFAULT 0,    -- STANDARD 模式：当前步骤索引
    completed_steps         JSONB,                -- 已完成步骤 ID 数组
    protocol_version        VARCHAR(20),           -- 步骤协议版本
    name                    VARCHAR(255),           -- 工作流名称
    last_run_id              VARCHAR(255),         -- 最近一次 Dify run ID
    status                  VARCHAR(20),           -- NOT_STARTED | IN_PROGRESS | SUBMITTED
    created_at              TIMESTAMPTZ,
    updated_at              TIMESTAMPTZ,
    deleted                 INTEGER DEFAULT 0
);
```

#### 4.1.3 workflow_app_pool（应用池）

```sql
CREATE TABLE workflow_app_pool (
    id                      UUID PRIMARY KEY,
    app_id                  VARCHAR(255) NOT NULL, -- Dify App ID
    app_mode                VARCHAR(50),          -- 'workflow' | 'advanced-chat'
    status                  VARCHAR(20),          -- 'idle' | 'busy'
    locked_by_user_id       UUID,                 -- 占用用户 ID
    locked_at               TIMESTAMPTZ,          -- 占用时间
    created_at              TIMESTAMPTZ,
    updated_at              TIMESTAMPTZ,
    deleted                 INTEGER DEFAULT 0
);
CREATE INDEX ix_wap_status_mode ON workflow_app_pool (status, app_mode) WHERE deleted = 0;
```

#### 4.1.4 execution_trace（执行轨迹）

```sql
CREATE TABLE execution_trace (
    id                      UUID PRIMARY KEY,
    user_id                 UUID NOT NULL,
    task_id                 UUID,
    workflow_id             UUID,                  -- 关联 student_workflow
    run_id                  VARCHAR(255),         -- Dify run ID
    execution_mode          VARCHAR(20),          -- STANDARD | EXPERIMENT
    status                  VARCHAR(20),          -- SUCCEEDED | FAILED | STOPPED
    duration_ms             BIGINT,               -- 执行耗时
    inputs                  JSONB,                -- 运行输入
    outputs                 JSONB,                -- 运行输出
    parsed_logs             JSONB,                -- 节点级日志
    feedback                VARCHAR(20),          -- satisfied | unsatisfied
    bad_case_tag            VARCHAR(50),          -- logic_hallucination | retrieval_fail | format_error | timeout | other
    comparison_group_id     UUID,                 -- 对比复盘分组
    conversation_id         VARCHAR(255),         -- 聊天/多轮会话 ID
    created_at              TIMESTAMPTZ,
    updated_at              TIMESTAMPTZ,
    deleted                 INTEGER DEFAULT 0
);
CREATE INDEX ix_execution_trace_comparison ON execution_trace (comparison_group_id);
```

#### 4.1.5 users（用户表）

```sql
CREATE TABLE users (
    id              UUID PRIMARY KEY,
    username        VARCHAR(255) NOT NULL UNIQUE,
    password        VARCHAR(255),
    email           VARCHAR(255),
    avatar          VARCHAR(255),
    role            VARCHAR(50),
    external_id     VARCHAR(255),
    external_type   VARCHAR(50),
    external_info   JSONB,
    created_at      TIMESTAMPTZ,
    updated_at      TIMESTAMPTZ,
    deleted         INTEGER DEFAULT 0
);
```

#### 4.1.6 audit_log（审计日志）

```sql
CREATE TABLE audit_log (
    id              BIGSERIAL PRIMARY KEY,
    operator_id     UUID,
    action          VARCHAR(64),
    target_id       VARCHAR(255),
    summary         VARCHAR(512),
    ip              VARCHAR(64),
    created_at      TIMESTAMPTZ
);
```

#### 4.1.7 workflow_app_pool_audit（应用池审计）

```sql
CREATE TABLE workflow_app_pool_audit (
    id                  UUID PRIMARY KEY,
    app_id              VARCHAR(255) NOT NULL,
    app_mode            VARCHAR(50) NOT NULL,
    action              VARCHAR(50) NOT NULL,
    operator_user_id    UUID,
    reason              TEXT,
    before_status       VARCHAR(20),
    after_status        VARCHAR(20),
    created_at          TIMESTAMPTZ
);
```

#### 4.1.8 execution_snapshot（执行快照）

```sql
CREATE TABLE execution_snapshot (
    id                  UUID PRIMARY KEY,
    execution_trace_id  UUID NOT NULL,
    user_id             UUID NOT NULL,
    task_id             UUID NOT NULL,
    node_id             VARCHAR(255) NOT NULL,
    node_index          INTEGER NOT NULL,
    snapshot_data       JSONB NOT NULL,
    created_at          TIMESTAMPTZ
);
```

### 4.2 实体关系图

```mermaid
erDiagram
    USERS ||--o{ STUDENT_WORKFLOW : "拥有"
    USERS ||--o{ EXECUTION_TRACE : "创建"
    TASK_REPOSITORY ||--o{ STUDENT_WORKFLOW : "关联"
    TASK_REPOSITORY ||--o{ EXECUTION_TRACE : "关联"
    STUDENT_WORKFLOW ||--o{ EXECUTION_TRACE : "产生"
    WORKFLOW_APP_POOL ||--o| USERS : "占用"
    WORKFLOW_APP_POOL ||--o{ WORKFLOW_APP_POOL_AUDIT : "记录变更"
    EXECUTION_TRACE ||--o{ EXECUTION_SNAPSHOT : "包含"
    USERS ||--o{ AUDIT_LOG : "操作"
```

该图表达业务逻辑关系，不表示所有关系都在 SQL 层定义了物理外键。当前实现主要通过业务字段和索引维护查询关联。

---

## 第5章 API 设计

### 5.1 网关路由配置

```yaml
# service-gateway 路由规则
routes:
  - uri: lb://service-lab
    predicates: Path=/agent/api/lab/**,/agent/api/student-workflow/**,/agent/api/standard-training/**
  - uri: lb://service-task
    predicates: Path=/agent/api/task/**
  - uri: lb://service-execution
    predicates: Path=/agent/api/executions/**,/agent/api/execution-trace/**
  - uri: lb://service-user
    predicates: Path=/agent/api/users/**,/agent/api/auth/**,/agent/api/audit/**,/agent/api/sso/**
  - uri: lb://service-dify-admin
    predicates: Path=/agent/api/app/**,/agent/api/knowledge/**
filters:
  - StripPrefix=1                    # 去掉 /agent 前缀，转发到服务内部 /api 路径
  - AddResponseHeader=X-Accel-Buffering, no
  - AddResponseHeader=Cache-Control, no-cache, no-store, no-transform
```

### 5.2 统一响应格式

```json
{
  "code": 200,
  "status": "success",
  "message": "success",
  "data": {...}
}
```

**错误响应：**

```json
{
  "code": 503,
  "status": "error",
  "message": "Service temporarily unavailable",
  "error": {
    "code": "workflow_pool_exhausted",
    "message": "执行环境繁忙，已进入队列"
  }
}
```

### 5.3 App 池专用错误码

| error.code | HTTP code | 触发场景 |
|------------|-----------|----------|
| `workflow_pool_exhausted` | 503 | 池耗尽且未进入队列，或队列未启用 |
| `app_pool_queued` | 202 | 池满，请求已入队等待通知 |
| `app_pool_unavailable` | 503 | 分配前或运行链路中暂无可用 App |
| `app_pool_slot_busy` | 409 | 管理应用池槽位时目标槽位正在被占用 |
| `app_pool_slot_not_found` | 404 | 管理应用池槽位时目标槽位不存在 |

---

## 第6章 前端架构

### 6.1 技术栈

| 技术 | 用途 |
|------|------|
| Vue 3 + Composition API | 组件化开发 |
| Vite 7 | 构建工具，HMR 热更新 |
| TypeScript | 类型安全 |
| Pinia | 状态管理 |
| Vue Router | 路由管理 |
| Element Plus | UI 组件库 |
| Vue Flow | 工作流可视化编辑器 |
| Tailwind CSS 4 | 原子化 CSS |
| ECharts | 图表可视化 |

### 6.2 路由结构

**学生门户 (`/learning`)：**

| 路径 | 页面 |
|------|------|
| `/learning/dashboard` | 训练仪表板 |
| `/learning/training/:taskId/mode` | 模式选择 |
| `/learning/training/:taskId/standard` | 标准演练 |
| `/learning/training/:taskId/experiment` | 自由实验 |
| `/learning/execution-trace` | 执行轨迹 |
| `/learning/my-statistics` | 个人统计 |

**教师门户 (`/workspace`)：**

| 路径 | 页面 |
|------|------|
| `/workspace` | 教师仪表板 |
| `/workspace/statistics` | 执行统计 |
| `/workspace/task-manage` | 任务管理 |
| `/workspace/execution-manage` | 执行管理 |
| `/workspace/student-task-progress` | 学生进度 |
| `/workspace/user-manage` | 用户管理 |
| `/workspace/pool-monitor` | App 池监控 |

### 6.3 核心组件

| 组件 | 路径 | 职责 |
|------|------|------|
| WorkflowCanvas.vue | components/workflow/ | Vue Flow 画布主组件 |
| CustomNode.vue | components/workflow/ | 自定义节点统一渲染 |
| PropertyPanel.vue | components/workflow/ | 节点属性配置面板 |
| NodeSidebar.vue | components/workflow/ | 节点库侧边栏 |
| ExecutionTrace.vue | views/ | 执行轨迹查看 |
| PoolMonitorView.vue | views/ | App 池监控 |

### 6.4 节点类型

平台支持的 Dify 节点子集（教学友好型）：

| 类别 | 节点名称 | 功能 |
|------|----------|------|
| 起始节点 | start | 定义工作流输入变量 |
| 工具节点 | llm | 调用大模型 |
| | knowledge-retrieval | 知识库检索 |
| | http-request | 外部 API 调用 |
| | code | 代码执行 |
| | tool | Dify Tool 插件 |
| 流程控制 | if-else | 条件分支 |
| | iteration | 数组迭代 |
| | loop | 循环执行 |
| | question-classifier | 问题分类 |
| 输出节点 | end | 定义工作流输出 |
| | answer | AI 聊天气泡 |

---

## 第7章 部署架构

### 7.1 开发环境

```bash
# 启动基础设施（PostgreSQL、Redis、Nacos）
docker-compose up -d

# 后端构建
cd agent-training-backend
mvn clean install

# 后端运行（dev profile）
mvn -f service-gateway/pom.xml spring-boot:run -Dspring.profiles.active=dev

# 前端开发
cd agent-training-web
pnpm install
pnpm dev
```

### 7.2 基础设施端口

| 服务 | 容器名 | 主机端口 |
|------|--------|----------|
| PostgreSQL | agent_training_postgres | 5434 |
| Redis | agent_training_redis | 16379 |
| Nacos | agent_training_nacos | 8848, 9848 |

### 7.3 生产环境

生产环境使用 `deploy/docker-compose.prod.yml`，包括：
- Nginx（前端静态文件 + 反向代理）
- Gateway 服务
- Nacos 注册配置中心
- PostgreSQL + Redis
- 业务服务（构建为 Docker 镜像）

---

## 第8章 关键技术实现

### 8.1 Redis 综合应用

| 数据结构 | 应用场景 | Key 示例 |
|----------|----------|----------|
| String | 分布式运行互斥锁（SETNX+TTL） | `agent-training:workflow:run:{userId}` |
| Hash | 运行登记表 | `agent-training:running-workflows` |
| List | App 池排队队列 | `agent-training:pool:queue:{appMode}` |
| Pub/Sub | SSE 排队通知 | `pool:notify:{userId}` |

### 8.2 SSE 流式响应

Dify 的 `run-draft` API 返回 SSE 格式流，本系统通过 Spring 的 `SseEmitter` 透传给前端：

- **网关配置**：`X-Accel-Buffering: no`（禁止 Nginx 缓冲，保证实时性）
- **背压处理**：Dify SSE → Lab Service → 前端，多跳透传避免缓冲区堆积
- **错误恢复**：SSE 流异常断开时，前端通过指数退避重试（3s → 6s → 12s）

### 8.3 前端变更追踪与全量透传保存

前端会在编辑器状态中追踪节点、边和字段变化，用于界面提示、校验和调试；但当前保存链路以全量图数据为准，调用 `POST /agent/api/lab/{mode}/workflow` 将序列化后的完整 `graph_data` 写入 PostgreSQL。后端不再合并增量 DSL，避免 Dify 工作流深层字段在多次保存中丢失。

### 8.4 BFS 变量上下文分析

平台通过 BFS 遍历前序节点，计算每个节点的"可用变量上下文"：

```
开始节点 → [变量: name, age]
  ↓
LLM节点（收集前序变量）→ 可用变量 {name, age, system_prompt}
  ↓
知识库节点 → 可用变量 {name, age, query}
```

---

## 第9章 系统特色与创新点

### 9.1 App Pool 资源池化创新

| 对比维度 | 传统方案（一人一 App） | 本平台 App Pool |
|----------|------------------------|-----------------|
| 资源利用 | 固定绑定，闲置时不可复用 | 池化复用，按需分配 |
| 并发支持 | 受限于 Dify App 数量 | 支持 30-50 人课堂峰值 |
| 扩展成本 | 新增学生需新增 App | 水平扩展池容量即可 |
| 原子分配 | 普通 SELECT + UPDATE | **FOR UPDATE SKIP LOCKED** |
| 僵死处理 | 人工介入 | **自动回收 + 三源补偿** |

### 9.2 Sync-Before-Run 执行策略创新

| 对比维度 | Dify Published API | Sync-Before-Run |
|----------|-------------------|-----------------|
| 实时性 | 需发布后才能生效 | 编辑即同步，教学实时反馈 |
| 适用场景 | 生产环境 | **教育场景（高频编辑-运行）** |

### 9.3 双模式实训设计创新

| 对比维度 | 单一运行模式 | 双模式实训 |
|----------|-------------|-----------|
| 教学引导 | 无 | **STANDARD 步骤约束** |
| 探索空间 | 无 | **EXPERIMENT 自由探索** |
| 学习效果 | 被动接受 | **渐进式引导 + 自主探索** |

---

## 附录A 关键文件路径

### 后端核心文件

| 文件 | 说明 |
|------|------|
| `agent-training-backend/docs/architecture/workflow-architecture.md` | 工作流保存与执行架构 |
| `agent-training-backend/docs/architecture/standard-training.md` | STANDARD 模式架构 |
| `agent-training-backend/docs/DEVELOPER_GUIDE.md` | 开发手册 |
| `agent-training-service/service-lab/src/main/java/com/agent/training/lab/pool/service/impl/WorkflowAppPoolServiceImpl.java` | App 池实现 |
| `agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/console/LabWorkflowExecutionService.java` | 工作流执行服务 |
| `agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/console/ConsoleDraftSyncService.java` | 草稿同步服务 |
| `agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/lock/WorkflowRunLockManager.java` | 运行锁管理器 |
| `agent-training-service/service-lab/src/main/java/com/agent/training/lab/common/timeout/RunningWorkflowRegistry.java` | 运行登记 |

### 前端核心文件

| 文件 | 说明 |
|------|------|
| `agent-training-web/src/components/workflow/WorkflowCanvas.vue` | 工作流画布 |
| `agent-training-web/src/components/workflow/CustomNode.vue` | 自定义节点 |
| `agent-training-web/src/components/workflow/PropertyPanel.vue` | 属性面板 |
| `agent-training-web/src/stores/taskStore.ts` | 任务状态管理 |
| `agent-training-web/src/router/index.ts` | 路由配置 |

### 数据库文件

| 文件 | 说明 |
|------|------|
| SQL 初始化脚本 | 位于各 service 模块的 resources 目录 |

---

## 附录B 术语表

| 英文/缩写 | 中文 | 说明 |
|-----------|------|------|
| Agent | 智能体 | 能够自主决策、执行任务的 AI 程序 |
| SSOT | 单一真实数据源 | Single Source of Truth，设计原则 |
| App Pool | 应用池 | Dify App 的共享资源池 |
| SKIP LOCKED | 跳过已锁定行 | PostgreSQL 行级锁语法 |
| SSE | 服务器发送事件 | Server-Sent Events，服务端推送技术 |
| TTS | 文字转语音 | Text-to-Speech，语音合成 |
| STT | 语音转文字 | Speech-to-Text，语音识别 |
| BFS | 广度优先搜索 | Breadth-First Search，图遍历算法 |
| DSL | 领域特定语言 | Domain Specific Language，Dify 工作流 JSON |
| Console API | 控制台 API | Dify 草稿管理接口，Cookie/CSRF 认证 |
| Published API | 发布态 API | Dify 已发布应用接口，API Key 认证 |
| Draft Run | 草稿运行 | 以当前未发布草稿直接执行 |
| Step Protocol | 步骤协议 | 标准演练中的分步引导规则定义 |
| Sync-Before-Run | 运行前同步 | 执行前将本地图同步到 Dify 草稿的策略 |
| jsonb | 二进制 JSON | PostgreSQL 二进制 JSON 类型，支持 GIN 索引 |

---

## 附录C 参考文档索引

| 文档 | 位置 | 用途 |
|------|------|------|
| 项目 README | `docs/README.md` | 文档中心总览 |
| 论文素材库 | `docs/graduation-thesis-obsidian/` | 按模块组织的论文素材 |
| 论文大纲 | `docs/thesis/论文完整大纲.md` | 7章完整大纲 |
| 架构图集 | `docs/thesis/论文架构图集.md` | 18 张 Mermaid 图表 |
| 后端开发指南 | `agent-training-backend/docs/DEVELOPER_GUIDE.md` | 开发规范与指南 |
| 工作流架构 | `agent-training-backend/docs/architecture/workflow-architecture.md` | 核心架构文档 |
| 标准演练架构 | `agent-training-backend/docs/architecture/standard-training.md` | STANDARD 模式文档 |
| 操作文档 | `docs/ops/` | 本地运行、生产部署、性能优化 |
