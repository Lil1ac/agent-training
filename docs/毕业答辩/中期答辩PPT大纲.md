# 中期答辩PPT大纲（Markdown + Mermaid）

> 基于 `agent-training` 项目，用于毕业论文中期答辩汇报
> 格式：可直接复制到 Markdown 渲染工具（如 Mume/VSCode Preview、Slidev、Obsidian Slides）

---

## Slide 1：封面

```markdown
# 基于 Dify 的 Agent 实训平台设计与实现

## 中期答辩

**答辩人**：XXX
**学号**：XXXXXXXXXX
**专业**：计算机科学与技术
**导师**：XXX 教授
**日期**：2026年XX月

[学校/学院 Logo]
```

---

## Slide 2：目录

```markdown
## 汇报提纲

1. 研究背景与意义
2. 平台需求分析
3. 系统架构设计
4. 核心模块实现
   - **App Pool 应用池** ⭐
   - **Sync-Before-Run 执行策略**
   - **双模式实训流程**
5. 前端工作流画布
6. 已完成工作与测试
7. 后续工作计划
```

---

## Slide 3：研究背景

```markdown
## 研究背景

### AI Agent 发展趋势

- 大语言模型（LLM）驱动 Agent 快速崛起
- Dify、LangChain 等低代码 Agent 开发平台兴起
- Agent 开发教育需求迫切

### Dify API 调用策略：三条路径的抉择

| 方案 | 能否实时同步 | 可行性 |
|------|------------|--------|
| Published API | ❌ 需发布 | 教育场景不适用 |
| 引擎直调 | ✅ 可以 | ❌ 源码改动太大 |
| **Console API** | ✅ 可以 | ✅ 最终选择 |

### Console API 方案的设计结论

> 独占 Dify App → 固定绑定 → 资源浪费 → **App Pool 池化**

### 解决思路

> **App Pool 资源池化**：将 Dify App 作为可复用槽位，运行时分配、执行完毕释放，实现多用户**分时复用**
```

---

## Slide 4：平台整体介绍

```markdown
## 平台整体介绍

### 系统功能架构

| 角色 | 功能模块 |
|------|----------|
| 学生 | 工作流编辑、自由实验、标准演练、语音实训、执行轨迹查看 |
| 教师 | 任务管理、App 池监控、学生进度追踪、执行统计分析 |
| 管理员 | 用户管理、Dify 应用管理、审计日志 |

### 技术架构

- **后端**：Spring Cloud 微服务（6个服务）、Nacos、RDBMS + Redis
- **前端**：Vue 3 + Vue Flow 工作流画布
- **外部集成**：Dify（Console API + Published API）
```

---

## Slide 5：技术选型

```markdown
## 技术选型

| 层次 | 技术 | 说明 |
|------|------|------|
| 后端框架 | Spring Boot 3.2 + Spring Cloud 2023 | Java 17 |
| 服务治理 | Nacos | 注册发现、配置管理 |
| 网关 | Spring Cloud Gateway | 统一入口、SSE 头配置 |
| 服务通信 | OpenFeign | 声明式 HTTP 客户端 |
| 数据库 | PostgreSQL | jsonb 存储工作流图 |
| 缓存/锁 | Redis | 分布式锁、运行登记、队列 |
| ORM | MyBatis-Plus + MapStruct-Plus | 对象映射自动化 |
| 前端框架 | Vue 3 + Vite 7 + TypeScript | |
| 状态管理 | Pinia | |
| 工作流画布 | Vue Flow | 可视化节点编排 |
| 图表 | ECharts | 执行统计 |
| 外部平台 | Dify | Agent 工作流引擎 |
```

---

## Slide 6：系统架构图

```mermaid
flowchart TB
    subgraph Frontend["前端 (Vue 3 + Vue Flow)"]
        Student["学生端 /learning"]
        Teacher["教师端 /workspace"]
    end

    subgraph Gateway["service-gateway :8080"]
        GW[Spring Cloud Gateway]
    end

    subgraph Backend["后端微服务"]
        Task["service-task :8081"]
        Lab["service-lab :8084"]
        Exec["service-execution :8083"]
        User["service-user :8086"]
        DifyAdmin["service-dify-admin :8088"]
    end

    subgraph Infra["基础设施"]
        PG[(PostgreSQL)]
        Redis[(Redis)]
        Dify[(Dify Platform)]
    end

    Frontend --> Gateway
    Gateway --> Task
    Gateway --> Lab
    Gateway --> Exec
    Gateway --> User
    Gateway --> DifyAdmin
    Lab --> PG
    Lab --> Redis
    Lab --> Dify
    Exec --> PG
    Task --> PG
    User --> PG
```

---

## Slide 7：微服务模块设计

```markdown
## 微服务模块设计

### 服务拆分

| 服务 | 端口 | 核心职责 |
|------|------|----------|
| service-gateway | 8080 | 统一入口、路由、SSE 防缓存头 |
| service-task | 8081 | 任务仓库、Step Protocol、底图发布 |
| service-lab | 8084 | **实训核心**：工作流、App Pool、双模式、语音 |
| service-execution | 8083 | 执行轨迹、统计 |
| service-user | 8086 | 用户、角色、审计日志 |
| service-dify-admin | 8088 | Dify 控制台封装 |

### service-lab 子域

| 子包 | 职责 |
|------|------|
| lab.pool | App 池分配/释放、僵死回收、排队 |
| lab.standard | 标准演练状态机、步骤校验 |
| lab.workflow | 学生工作流 CRUD |
| lab.speech | TTS/STT 语音实训 |
```

---

## Slide 8：App Pool 架构 ⭐（核心创新）

```mermaid
flowchart LR
    subgraph PoolMgmt["App Pool 管理"]
        A["allocate()"]
        R["release()"]
        REC["reclaimStaleSlots()"]
        Q["enqueue() / notify()"]
    end

    subgraph DB["PostgreSQL"]
        PGT["workflow_app_pool 表<br/>status: idle | busy"]
    end

    subgraph Cache["Redis"]
        LOCK["运行互斥锁<br/>SETNX + TTL"]
        REG["运行登记表<br/>Hash"]
        QUEUE["排队队列<br/>List"]
    end

    A -->|"SELECT FOR UPDATE<br/>SKIP LOCKED"| PGT
    R -->|"WHERE locked_by<br/>_user_id = ?"| PGT
    REC -->|"定时扫描| PGT
    A --> LOCK
    R --> REG
    REC --> REG
    Q --> QUEUE
```

### 核心流程

```
学生点击"运行"
    ↓
allocate() → 原子 SQL 分配 idle 槽位
    ↓
Redis 运行锁 tryAcquire(userId)
    ↓
同步 Draft → 调用 Dify run (SSE)
    ↓
doFinally: release() + unregister() + 释放锁
    ↓
notify 排队用户
```

---

## Slide 9：App Pool 原子分配 SQL

```markdown
## App Pool 原子分配：单条 SQL

### 优化前（2次 DB 往返）

```sql
-- Step 1: 悲观锁查询
SELECT ... FOR UPDATE SKIP LOCKED LIMIT 1;
-- Step 2: 更新状态
UPDATE ... SET status = 'busy' ...;
```

### 优化后（单条 SQL）

```sql
UPDATE workflow_app_pool p
SET status = 'busy',
    locked_at = NOW(),
    locked_by_user_id = #{lockedByUserId},
    updated_at = NOW()
WHERE p.id = (
    SELECT id
    FROM workflow_app_pool
    WHERE status = 'idle' AND deleted = 0 AND app_mode = #{appMode}
    ORDER BY id
    LIMIT 1
    FOR UPDATE SKIP LOCKED
)
RETURNING p.app_id
```

### 关键语义

| 子句 | 作用 |
|------|------|
| `FOR UPDATE` | 对选中行加排他锁 |
| `SKIP LOCKED` | 已锁定行跳过不等待，并发友好 |
| `RETURNING` | 直接返回分配的 app_id |

### 效果

- DB 往返：2次 → **1次**
- 行锁持有时间：跨 Java 代码(ms级) → **单 SQL 内(μs级)**
```

---

## Slide 10：三源一致性

```mermaid
sequenceDiagram
    participant Lab as LabService
    participant PG as PostgreSQL
    participant Lock as Redis运行锁
    participant Reg as Redis运行登记

    Note over Lab,PG: 正常执行路径
    Lab->>Lock: tryAcquire(userId)
    Lab->>PG: allocateOneReturning()
    PG-->>Lab: appId
    Lab->>Reg: register(userId, taskId)
    Note over Lab: 执行完成/异常
    Lab->>PG: releaseOwned()
    Lab->>Reg: unregister()
    Lab->>Lock: release()

    Note over Lab,PG: 僵死回收路径
    Lab->>PG: reclaimStaleBusySlots()
    Lab->>Reg: unregister(staleUsers)
    Lab->>Lock: forceClearRunLock(staleUsers)
```

### 三数据源

| 数据源 | 存储内容 | 作用 |
|--------|----------|------|
| PostgreSQL | idle/busy 状态 | 槽位真相 |
| Redis 运行锁 | userId → token | 用户级互斥 |
| Redis 登记 | userId → 运行信息 | 跨进程可见 |

### 一致性补偿

- **定时回收**：每分钟扫描，超时强制归还
- **分配前回收**：无空闲时先回收再重试
- **强制释放**：管理员介入，同步清理三源

---

## Slide 11：Sync-Before-Run 执行策略

```mermaid
sequenceDiagram
    participant FE as 前端Vue Flow
    participant SVC as service-lab
    participant Dify as Dify Console API

    FE->>SVC: 点击"运行"
    SVC->>SVC: 分配 App 池槽位
    SVC->>Dify: 获取当前 Draft Hash
    Dify-->>SVC: draft_hash
    SVC->>SVC: 注入 hash 到本地 graph_data
    SVC->>Dify: update-draft (推送完整 JSON)
    Dify-->>SVC: OK
    SVC->>Dify: run-workflow (SSE 流式)
    Dify-->>SVC: 逐事件返回
    SVC-->>FE: SSE Stream
    SVC->>SVC: 释放 App 回池
```

### 设计原则

- **前端 SSOT**：Vue Flow 是工作流 JSON 的唯一真实数据源
- **后端透传**：直接存储 graph_data（jsonb），不解析/合并
- **执行前同步**：运行时才将本地 JSON 同步到 Dify Draft

---

## Slide 12：双模式实训

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> EXPERIMENT: 自由实验模式
    IDLE --> STANDARD: 标准演练模式

    subgraph EXPERIMENT["EXPERIMENT 自由实验"]
        EXP_RUN: 运行
    end

    subgraph STANDARD["STANDARD 标准演练"]
        STD_EDIT: 分步编辑
        STD_VAL: 步骤校验
        STD_COMP: 完成步骤
        STD_RUN: 运行
    end

    EXP_RUN --> EXP_RUN: 流式输出
    EXP_RUN --> IDLE: 完成

    STD_EDIT --> STD_VAL: 保存
    STD_VAL --> STD_COMP: 通过
    STD_VAL --> STD_EDIT: 不通过
    STD_COMP --> STD_EDIT: 下一大步
    STD_RUN --> STD_RUN: 流式输出
    STD_RUN --> STD_COMP: 完成后继续
    STD_COMP --> [*]: 全部完成
```

### 对比表

| 维度 | EXPERIMENT | STANDARD |
|------|-----------|----------|
| 步骤 | 无约束 | 固定顺序强校验 |
| 校验 | 弱/无 | validate + complete 两阶段 |
| 状态 | `student_workflow` (mode='experiment') | `student_workflow` (mode='standard') |
| 审计 | `workflow_id` | `workflow_id` + `execution_mode` |

---

## Slide 13：Vue Flow 工作流画布

```markdown
## Vue Flow 工作流画布

### 架构特点

- **元数据驱动节点**：22种节点类型统一配置表声明
- **通用渲染器**：所有节点基于 CustomNode 统一渲染
- **动态多出口**：if-else、classifier 等节点分支数不固定
- **容器嵌套**：loop/iteration 支持父子节点嵌套

### 增量变更追踪

```typescript
// 字段级变更记录
const recordChange = (nodeId, path, value) => {
  changedData.value[nodeId][path] = value
}
// 差异生成时只覆盖变更字段，大幅减少网络传输
```

### 变量上下文分析（BFS）

```typescript
// 获取当前节点前序节点（知道哪些变量可用）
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
```

---

## Slide 14：数据库设计

```markdown
## 数据库设计

### 核心表

| 表名 | 说明 |
|------|------|
| `workflow_app_pool` | App 池槽位（idle/busy、占用者、app_mode） |
| `student_workflow` | 学生工作流（mode/graph_data/current_step/completed_steps，standard 与 experiment 共用此表） |
| `execution_trace` | 执行轨迹（workflow_id、execution_mode、输入输出、耗时） |
| `task_repository` | 任务定义（template_graph、standard_step_protocol） |
| `users` | 用户账号 |
| `audit_log` | 操作审计日志 |

### jsonb 存储示例

```sql
-- 工作流图数据
CREATE TABLE student_workflow (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    graph_data JSONB NOT NULL,  -- Dify DSL 完整图
    created_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_student_workflow_graph ON student_workflow USING GIN (graph_data);
```
```

---

## Slide 15：已实现功能展示

```markdown
## 已完成功能展示

### 后端

| 模块 | 状态 | 说明 |
|------|------|------|
| 微服务架构 | ✅ | 6个服务 + Gateway |
| App Pool | ✅ | 分配/释放/回收/排队 |
| Sync-Before-Run | ✅ | Draft 同步执行 |
| 双模式实训 | ✅ | EXPERIMENT + STANDARD |
| 语音实训 | ✅ | TTS/STT |
| 执行追踪 | ✅ | 轨迹记录统计 |
| 用户/审计 | ✅ | 完整功能 |
| JWT 鉴权 | ✅ | 网关统一认证 |

### 前端

| 模块 | 状态 | 说明 |
|------|------|------|
| Vue Flow 画布 | ✅ | 22种节点 |
| 双模式页面 | ✅ | 标准/自由实验 |
| App Pool 监控 | ✅ | 教师端 |
| 执行轨迹 | ✅ | ECharts 统计 |
| 语音实训 | ✅ | SSE 流式 |
```

---

## Slide 16：测试结果

```markdown
## 测试结果

### 功能测试

| 用例 | 预期 | 结果 |
|------|------|------|
| App 池分配/释放 | 正常流程 | ✅ 通过 |
| 并发分配互斥 | 同用户不并发 | ✅ 通过 |
| 池耗尽排队 | 满时入队，释放通知 | ✅ 通过 |
| 僵死回收 | 超时自动归还 | ✅ 通过 |
| STANDARD 步骤校验 | 未校验不能推进 | ✅ 通过 |

### 性能优化效果

| 指标 | 优化前 | 优化后 |
|------|--------|--------|
| allocate DB 往返 | 2次 | 1次 |
| 附带 COUNT(*) 查询 | 4次 | 0次 |
| 行锁持有时间 | ms级 | μs级 |
```

---

## Slide 17：后续工作计划

```markdown
## 后续工作计划

### 未完成功能

| 功能 | 优先级 | 预计工时 |
|------|--------|----------|
| 完整 E2E 测试覆盖 | 高 | 1周 |
| 生产环境部署文档完善 | 中 | 3天 |
| 国际化/无障碍支持 | 低 | 1周 |

### 时间规划

```mermaid
gantt
    title 论文进度安排
    dateFormat  YYYY-MM-DD
    section 论文
    完善系统测试       :2026-04-15, 2w
    撰写系统测试章节    :2026-04-29, 1w
    撰写总结与展望      :2026-05-06, 1w
    论文润色与查重      :2026-05-13, 2w
    section 答辩
    初稿提交           :2026-05-27, 0d
    答辩 PPT 制作      :2026-06-03, 1w
    最终答辩           :2026-06-17, 0d
```
```

---

## Slide 18：总结

```markdown
## 总结

### 已完成工作

1. **完整的微服务架构**：6个后端服务 + 前端 SPA
2. **App Pool 核心创新**：资源池化解决高并发痛点
3. **Sync-Before-Run**：前端 SSOT + 执行前同步策略
4. **双模式实训**：EXPERIMENT 自由探索 + STANDARD 阶梯教学
5. **完整的功能实现**：工作流编辑、执行追踪、语音实训、统计图表

### 主要创新点

- **App Pool 资源池化**：PostgreSQL `SKIP LOCKED` 原子分配 + Redis 三源一致性
- **Sync-Before-Run**：前端单一数据源，执行前即时同步
- **双模式状态机**：教学可控性与学生自由度平衡

### 预期成果

- 完整的毕设论文（约2万字）
- 可运行的 Agent 实训教学平台
- 核心技术可复用于其他 Dify 教育集成场景
```
