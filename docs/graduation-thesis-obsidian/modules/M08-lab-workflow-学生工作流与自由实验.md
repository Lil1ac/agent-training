# M08：service-lab / workflow 与 freemode（学生工作流与自由实验）

#Agent实训 #模块详解 #自由实验

---

## 一、设计背景

**自由实验（EXPERIMENT）** 强调 **探究式学习**：学生在画布上自由编排 Agent 工作流，与标准演练的「分步牵引」形成互补。历史上后端曾尝试 **merge 学生增量与模板**，导致 Dify DSL **深层字段丢失**（model、prompt_template、features 等），且 Controller 臃肿。

当前架构明确：

1. **保存**：前端为 **单一真相源（SSOT）**，提交 **完整图 JSON**，后端 **全量透传** 落库（**Pass-through**）。
2. **运行**：**Sync-Before-Run**——仅在点击运行时把当前图同步到 Dify 草稿再执行，避免编辑中途频繁打 Dify。
3. **与 STANDARD 隔离**：`student_workflow` 与标准演练进度 **不同表/不同服务边界**，禁止互相覆盖。

**HTTP 前缀**：`/api/lab/{mode}/**`（mode=standard/experiment）
> **注**：原 `/api/student-workflow/**`、`/api/free-mode/**` 已统一合并到 `LabController`（`/api/lab/{mode}/**`）

**包路径**：`com.agent.training.lab.core.controller`（`LabController` 统一入口）

---

## 二、全量透传保存策略

### 2.1 问题回顾（论文「问题分析」可用）

| 旧做法 | 风险 |
|--------|------|
| 后端 merge 模板与学生 JSON | 深层嵌套对象被覆盖或截断 |
| VO/DTO/PO 混用 | 接口契约不稳定 |

### 2.2 现行做法

- 前端 Vue Flow 序列化出符合 Dify 规范的 **完整 `graph` + `features`**。
- `POST` 保存接口将 body **直接写入** PostgreSQL **jsonb**（如 `student_workflow.graph_data`）。
- 后端 **不解析业务语义** 做合并（除安全/配额类校验若存在）。

**论文句**：「将一致性责任前移到编辑器层，后端只做持久化与权限校验，降低数据损坏概率。」

---

## 三、Sync-Before-Run 执行链

与标准演练共享 **App 池 + Console** 思想（详见 [[M09-lab-pool-应用池与并发/设计与优化-长文]]、[[M07-lab-standard-标准演练]]）：

1. （可选）获取用户 **运行锁**、**预检**。
2. **allocate(app_mode)** 从池取 `difyAppId`。
3. **获取 Draft hash** → 注入图 JSON → **update-draft** 覆盖 Dify 侧草稿。
4. **run**（SSE 或阻塞，视接口而定）。
5. **finally：release** + 解锁 + 写 **execution_trace**（`workflow_id` 关联学生工作流）。

```mermaid
flowchart TD
  A[Run_Click] --> B[Allocate_Pool]
  B --> C[Sync_Draft]
  C --> D[Run_Dify]
  D --> E[Save_Trace]
  E --> F[Release_Pool]
```

---

## 四、workflow 与 freemode 分工（已合并到 LabController）

| 子包 | 典型职责 |
|------|----------|
| `lab.core.LabController` | 统一 HTTP 入口（standard/experiment 双模式） |
| `lab.core.LabService` | 核心业务逻辑（与标准/自由模式复用） |

> **注**：原 `StudentWorkflowController`、`FreeModeWorkflowController` 已合并为统一的 `LabController`

---

## 五、与教学网关（WorkflowAdapter）的边界

- **运行主路径**不依赖 Adapter merge。
- **校验场景**若需要受控编辑，可参考历史 **teaching-gateway + Adapter** 思路；当前数据库主路径不依赖 `graph_config` 字段。

答辩时准备一句：**「合并用于教学校验与兼容，不用于日常 save 主路径。」**

---

## 六、与前端对应

- 路由：`/learning/training/:taskId/experiment`
- 组件：与标准模式共用 `WorkflowWorkbench`，**不**挂载 `StandardTraining`（无步骤校验 UI）。

---

## 七、并发与错误

- 与标准演练共享 **池耗尽、排队、错误码**（`app_pool_unavailable` 等），前端 **指数退避**（见 App 池长文 §4.8）。
- **同一用户单运行**：Redis 锁与登记（[[M09-lab-pool-应用池与并发/概览与论文要点]]）。

---

## 八、测试建议

| 用例 | 期望 |
|------|------|
| 保存极大图 | jsonb 可存；注意网关 body 大小限制 |
| 运行后 Dify 草稿 | 与编辑器一致 |
| 与标准模式切换 | 两路数据互不覆盖 |

---

## 九、与论文章节对应

- **详细设计-工作流子系统**：保存策略 + 执行策略双小节。
- **对比实验**：可与 STANDARD 对照表（目标、数据表、API）。

---

## 十、仓库延伸阅读

- `agent-training-backend/docs/architecture/workflow-architecture.md`
- `LabController`、`LabService`（已合并原 StudentWorkflow/FreeMode 控制器）

---

## 十一、图数据体积与性能

| 风险 | 缓解 |
|------|------|
| 节点过多导致 JSON 巨大 | 前端提示、后端单请求大小限制 |
| 保存频繁 | 防抖、批量保存策略（若已实现） |

---

## 十二、与标准演练的「切换」体验

学生从 **标准** 切到 **自由** 时：**不得**静默覆盖另一模式数据。论文可强调 **「模式即存储分区」** 的产品决策。

---

## 十三、执行失败后的草稿一致性

若 Dify run **失败** 但草稿已同步，**学生编辑器仍为权威**；下次 run 再次 sync。论文一句：**「失败不改变本地 SSOT，仅影响远端草稿瞬时状态。」**

---

## 十四、自由实验中的调试/对比能力

前端 **对比实验、调试运行** 等（见 `docs/guides/实训功能前端入口与测试说明.md`）往往 **基于标准演练 UI**；若在自由模式禁用，应在论文 **功能范围** 中写明。

---

## 十五、并发：同一用户多标签页

两标签同时保存可能 **后写覆盖先写**；可提 **乐观锁 version 字段** 作为未来工作（若当前未实现）。

---

## 十六、附录：与 workflow-architecture 章节映射

| 仓库章节 | 本文对应 |
|----------|----------|
| §2 保存策略 | 第二节 |
| §2.2 Sync-Before-Run | 第三节 |
| §6 关键代码 | 实现章节引用 |
