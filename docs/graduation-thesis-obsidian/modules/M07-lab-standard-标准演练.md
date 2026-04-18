# M07：service-lab / standard（标准演练）

#Agent实训 #模块详解 #标准演练

---

## 一、设计背景

若仅提供「自由画布 + 一键运行」，学生容易 **跳跃式完成** 或 **结构错误仍强行运行**，不符合 **阶梯化教学**。标准演练（**STANDARD**）在 **动态工作流** 上增加 **Step Protocol 驱动的状态机**：

1. **分步引导**：每步有标题、说明、画布 policy。
2. **分步校验**：后端按 validators 检查当前 `graph_data`，通过后才可 `complete` 进入下一步。
3. **全步完成后运行**：与自由实验一样走 **App 池 + Console 草稿同步 + SSE**，保证 **学生编辑的图即运行图**。

**误区澄清**：标准演练 **不是**「只能跑老师固定发布 App」；发布态 API Key 可用于联调/对比，**教学主路径** 仍是池化草稿（见 `workflow-architecture.md`）。

**包路径**：`com.agent.training.lab.core.controller`（已合并到 `LabController`）  
**HTTP 前缀**：`/api/lab/standard/**`（网关路由 `training-standard`，带 SSE 友好头，见 [[M04-gateway-服务网关]]）

> **注**：原 `StandardTrainingController` 已合并为统一的 `LabController`，路由 `/api/lab/{mode}/**`（mode=standard/experiment）

---

## 二、不可违背的设计原则

1. **状态机真相在后端**：`current_step_index`、`completed_steps` 只能由 **`step/complete` 等受控接口** 写入；前端仅展示。
2. **STANDARD 与 EXPERIMENT 数据隔离**：不得共用同一行学生工作流记录导致互相覆盖。
3. **graph_data 双用途**：既用于校验，也用于运行前同步到 Dify Draft（见 [[M09-lab-pool-应用池与并发/概览与论文要点]]）。

---

## 三、数据模型（与论文 ER 对应）

| 实体语义 | 表/字段（以仓库为准） | 说明 |
|----------|----------------------|------|
| 学生标准状态 | `student_workflow`（mode='standard'） | 与任务、用户绑定 |
| 进度指针 | `current_step_index` | UI 与后端一致 |
| 已完成步骤 | `completed_steps`（json 数组） | 存 stepId 列表 |
| 教学用图 | `graph_data`（jsonb） | 全量 Dify DSL |
| 协议版本 | `protocol_version` | 任务协议升级用 |
| 执行关联 | `execution_trace.workflow_id` + `execution_mode` | execution_mode='standard' 区分 EXPERIMENT |

---

## 四、REST 与 SSE 接口全表

**实现类**：`LabController`（已合并原 `StandardTrainingController`） → `LabService` → `StandardTrainingServiceImpl`（业务编排）。

### 4.1 只读与聚合

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/view?userId=&taskId=` | 任务、协议、进度、底图、parameters 等首屏聚合 |
| GET | `/run/preflight?userId=` | **运行前预检**（Redis 锁 + 登记），应先于 SSE |
| GET | `/app-info?taskId=` | Dify App 展示信息 |

### 4.2 状态与步骤

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/state/save-graph` | 仅保存 `graph_data`，**不**做步骤规则校验 |
| POST | `/step/validate` | 校验当前步，**不推进** |
| POST | `/step/complete` | 校验通过后事务内推进索引与 completed_steps |
| POST | `/state/submit` | 提交任务（业务规则如「至少跑过一次」由服务层校验） |
| POST | `/reset` | 重置进度 |

### 4.3 运行与辅助

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/run/stream` | `text/event-stream`；池分配 → sync draft → run → release → 写 trace |
| POST | `/run/stop` | body 含 `difyTaskId`（来自 SSE 事件） |
| POST | `/run/upload-file` | multipart，返回 file id 供 inputs 引用 |

---

## 五、推荐前端调用时序

```mermaid
sequenceDiagram
  participant FE as Frontend
  participant ST as standard_training
  participant Pool as AppPool
  participant Dify as Dify_Console
  FE->>ST: GET /view
  loop 编辑
    FE->>ST: POST /state/save-graph
  end
  FE->>ST: POST /step/validate
  FE->>ST: POST /step/complete
  Note over FE,ST: 重复直到所有步骤完成
  FE->>ST: GET /run/preflight
  alt running
    FE-->>FE: 提示勿重复 SSE
  else ok
    FE->>ST: POST /run/stream (SSE)
    ST->>Pool: allocate
    ST->>Dify: sync + run
    ST->>Pool: release
  end
```

---

## 六、与并发治理的关系

- **预检**：减少重复点击导致的 SSE 500 与池争用（`workflow-architecture.md` §8.3）。
- **运行锁 + 登记**：与 [[M09-lab-pool-应用池与并发/概览与论文要点]]、[[M09-lab-pool-应用池与并发/设计与优化-长文]] 一致；论文可 **交叉引用** 避免重复贴长代码。

---

## 七、Hook（实训增强）

Step Protocol 或任务级配置 **Pre/Post Hook**：在调用 Dify 前后注入约束或做输出质检。配置与手工验证见仓库 **`docs/guides/实训功能前端入口与测试说明.md`**。

---

## 八、核心类职责

| 类 | 职责 |
|----|------|
| `LabController` | 统一 HTTP 入口（standard/experiment 双模式路由） |
| `StandardTrainingServiceImpl` | 业务编排：调 task、进度服务、池、Dify、execution |
| `StandardStepValidator`（及同类） | 将协议 validators 落到图数据检查 |
| `LabService` | 核心业务逻辑（与标准/自由模式复用） |

---

## 九、前端挂载点

- 路由：`/learning/training/:taskId/standard`
- 组件：`WorkflowWorkbench` → `StandardTraining.vue`（见 [[M13-web-前端工程]]）

---

## 十、测试用例建议

| 场景 | 期望 |
|------|------|
| 未完成步骤调用 run | 拒绝 |
| validate 失败调用 complete | 拒绝 |
| preflight running=true | 前端不发起 stream |
| 跑通后 execution_trace | executionMode 标识 STANDARD，关联 standard_state |

---

## 十一、仓库延伸阅读

- `agent-training-backend/docs/architecture/standard-training.md`
- `agent-training-backend/docs/architecture/workflow-architecture.md`
- `StandardTrainingController.java`、`StandardTrainingServiceImpl.java`

---

## 十二、演练会话状态机（论文图）

```mermaid
stateDiagram-v2
  [*] --> IDLE
  IDLE --> RUNNING: run
  RUNNING --> RUNNING: stream chunk
  RUNNING --> STEP_DONE: step complete
  STEP_DONE --> RUNNING: next step run
  STEP_DONE --> COMPLETED: all steps + complete
  RUNNING --> FAILED: error / cancel
```

---

## 十三、与自由实验的差异（对照表）

| 维度 | 标准演练 | 自由实验 |
|------|----------|----------|
| 步骤 | 固定顺序 | 无固定步骤 |
| 校验 | validate 强约束 | 弱或无 |
| 论文侧重 | 教学可控性 | 探索性 |

---

## 十四、常见故障与排查

| 现象 | 可能原因 |
|------|----------|
| 重复发起 stream | 前端未读 `running` |
| 步骤卡住 | 某步未 validate 就 complete |
| trace 无 STANDARD 标识 | execution 写入路径未带 mode |

---

## 十五、论文可引用表述

> 标准演练通过 **步骤级状态机 + 服务端强校验**，在保留 Agent 灵活性的同时，满足实训 **过程可观测、结果可评分** 的需求。
