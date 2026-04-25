# 工作流保存与执行架构 (Workflow Save & Execution Architecture)

**版本**: 2.2.0
**更新日期**: 2026-02-11
**状态**: 已实施

> **毕设写作（DSL 同步叙事、Sync-Before-Run 提纲）**：见仓库 [`docs/graduation-thesis-obsidian/工作流DSL与Dify同步.md`](../../../docs/graduation-thesis-obsidian/工作流DSL与Dify同步.md)。**本文以下为工程实现权威**，与论文向笔记分工，避免在两处重复扩写同一节。

## 1. 背景与目标
在旧架构中，后端采用 `mergeWorkflow` 逻辑试图合并前端提交的增量数据与后端存储的模板，且 VO/DTO/PO 概念混淆，导致了：
1.  **复杂性高**: 需要维护复杂的 JSON 合并逻辑。
2.  **数据丢失**: Dify DSL 的深层结构（如 `model`, `prompt_template`, `features`）容易在合并中丢失或损坏。
3.  **分层混乱**: Controller 层包含大量业务逻辑，Service 层返回 VO，导致接口复用性差。

**目标**:
*   解耦“保存”与“同步”。
*   实现严格的 **Controller -> Service -> Repository** 分层。
*   规范 **DTO (Data Transfer Object)** 与 **PO (Persistent Object)** 的使用。
*   实现“执行前即时同步”以确保运行逻辑的最新性。

## 2. 核心架构变更

### 2.1 保存策略：全量透传 (Pass-through)
后端不再尝试解析或合并前端提交的工作流 JSON。
*   **原则**: 前端（Vue3 + Vue Flow）作为单一真实数据源 (Single Source of Truth)。
*   **操作**: 前端负责构建完整的符合 Dify DSL 规范的 JSON 对象（包含 `graph` 和 `features`），后端接收后直接存入 PostgreSQL 的 `graph_data` 字段（类型为 `jsonb`）。
*   **优势**: 只要前端数据结构正确，后端存储永远是无损的。

### 2.2 执行策略：执行前即时同步 (Sync-Before-Run)
仅在用户点击“运行”时，才触发与 Dify 的同步。
*   **流程**:
    1.  **Run Request**: 用户发起运行请求。
    2.  **Fetch Hash**: 后端调用 Dify API 获取当前 App 的最新 Draft Hash。
    3.  **Inject Hash**: 将获取的 Hash 注入到本地存储的工作流 JSON 中（`hash` 字段）。
    4.  **Sync**: 调用 Dify `update-draft` 接口，强制将本地 JSON 推送给 Dify，覆盖 Dify 侧的草稿。
    5.  **Execute**: 同步成功后，调用 Dify `run` 接口执行工作流。

### 2.3 双模式执行语义（教学系统专用）
系统围绕 Task 提供两种执行模式，**均为动态工作流**（学生编辑的图即运行时的图），共享同一套工作流模型与 TaskConfig（GraphConfig + allowedNodes），并共用 **App 池**。

*   **App 池（应用池）**：Dify 应用不再按学生固定绑定；运行时从 `workflow_app_pool` 按需分配（按工作流 / 聊天工作流等 `app_mode`），用毕释放，供自由实验与标准演练共用。
*   **自由实验模式 (EXPERIMENT)**:
    *   **动态工作流 + App 池**：从池中分配 App → 将数据库中的学生工作流同步为该 App 的 Draft → 立即运行 Draft → 执行完毕释放回池。
    *   **运行互斥**：同一学生同一时间只允许运行一次（后端 Redis 锁 + 前端按钮禁用）。
*   **标准演练模式 (STANDARD)**:
    *   **动态工作流 + App 池**：同样从池中分配 App，将学生当前 `student_workflow.graph_data`（mode='standard'）同步为 Draft 后执行，用毕释放；即 STANDARD 也运行学生编辑的图，并非仅”发布态固定 App”。
    *   **教学状态机**：STANDARD 进度存放在 `student_workflow`（含 `graph_data`、步骤进度、协议版本等），用于步骤校验与审计。
    *   **执行审计关联**：STANDARD 运行写入 `execution_trace`（execution_mode='standard'），EXPERIMENT 使用 `workflow_id` 关联。
    *   **步骤强约束**：前端基于 Step Protocol 控制可编辑能力；后端在 `step/complete` 与 `run` 时二次校验。发布态 API（API Key）用于独立联调、第三方集成等，与教学主路径（Console 草稿 + App 池）分离。

## 3. 分层架构规范 (Layered Architecture Standard)

本次重构严格遵循 **Domain-Driven Design (DDD)** 的分层思想，明确了各层对象的职责。

### 3.1 对象定义
| 对象类型 | 缩写 | 存放位置 | 职责 | 示例 |
| :--- | :--- | :--- | :--- | :--- |
| **Persistent Object** | **PO (Entity)** | `service-lab/.../entity`（工作流、进度、池等） | 数据库表的一对一映射，**严禁**流出 Service 层。 | `StudentWorkflow`、`WorkflowAppPool` |
| **Data Transfer Object** | **DTO** | `agent-training-api` | 服务间调用的标准契约，可用于 Controller 的入参和出参。 | `StudentWorkflowDTO` |
| **View Object** | **VO** | (可选) `service-lab/.../vo` | 仅用于特定 UI 展示需求，本架构中尽量直接复用 DTO。 | `StudentWorkflowVO` |

### 3.2 数据流向
*   **Request**: `Controller` 接收 DTO -> 转换为 Entity -> 调用 `Service`。
*   **Response**: `Service` 处理业务 -> 转换为 DTO -> 返回给 `Controller` -> 返回给前端。

### 3.3 MapStruct 集成
所有对象转换必须通过 `MapStruct` 自动完成，禁止手动 `set` 或使用反射 `BeanUtils`。

*   **Service 层 Entity**: 使用 `@AutoMapper(target = DTO.class)` 声明映射关系。
*   **API 层 DTO**: 使用 `@AutoMapper(target = Entity.class)` (如果是双向) 或在 Mapper 接口中定义。

## 4. 模块职责 (Module Responsibilities)

### 4.1 Controller (`StudentWorkflowController`)
*   **契约守护者**: 严格实现 `IStudentWorkflowService` 接口。
*   **无业务逻辑**: 只负责参数校验、对象转换 (DTO <-> Entity) 和服务调用。
*   **代码示例**:
    ```java
    @Override
    public StudentWorkflowDTO saveStudentWorkflow(StudentWorkflowDTO workflowDTO) {
        // DTO -> Entity
        StudentWorkflow entity = converter.convert(workflowDTO, StudentWorkflow.class);
        // Call Service
        return studentWorkflowService.saveStudentWorkflow(entity);
    }
    ```

### 4.2 Service (`StudentWorkflowService`)
*   **业务核心**: 处理保存、同步、执行、审计等逻辑。
*   **DTO 提供者**: 方法返回值必须是 DTO，**绝不返回 Entity**。
*   **代码示例**:
    ```java
    @Override
    public StudentWorkflowDTO saveStudentWorkflow(StudentWorkflow workflow) {
        // 业务逻辑...
        saveOrUpdate(workflow);
        // Entity -> DTO
        return converter.convert(workflow, StudentWorkflowDTO.class);
    }
    ```

## 5. 数据流图

```mermaid
sequenceDiagram
    participant FE as Frontend (Vue Flow)
    participant CTL as Controller
    participant SVC as Service
    participant DB as PostgreSQL
    participant Dify as Dify API

    Note over FE, DB: 保存阶段 (Save Phase)
    FE->>CTL: POST /workflows (StudentWorkflowDTO)
    CTL->>CTL: Convert DTO -> Entity
    CTL->>SVC: saveStudentWorkflow(Entity)
    SVC->>DB: UPDATE workflows
    DB-->>SVC: OK
    SVC->>SVC: Convert Entity -> DTO
    SVC-->>CTL: StudentWorkflowDTO
    CTL-->>FE: StudentWorkflowDTO

    Note over FE, Dify: 执行阶段 (Execution Phase)
    alt EXPERIMENT 自由实验模式
        FE->>CTL: POST /student-workflow/execute/stream 或经 Lab 统一入口
        CTL->>SVC: 从 App 池分配 App → Get Graph Data
        SVC->>Dify: Sync Draft → Run Draft (SSE)
        SVC->>SVC: 释放 App 回池
        Dify-->>SVC: Stream
    else STANDARD 标准演练模式
        FE->>CTL: POST /standard-training/run/stream
        CTL->>SVC: runStream(userId, taskId, inputs)
        SVC->>SVC: 从 App 池分配 App
        SVC->>DB: Load student_workflow (standard) & Step Protocol
        SVC->>Dify: Sync Draft (state graph_data) + Run Draft (SSE)
        SVC->>SVC: 释放 App 回池
        Dify-->>SVC: Stream
    end
    SVC->>DB: Save Execution Trace (executionMode)
    CTL-->>FE: Stream / Response
```

## 6. 关键代码实现

### 6.1 EXPERIMENT 执行链路（service-lab）
废弃了 `mergeWorkflow`，采用全量透传保存。EXPERIMENT 执行时：从 App 池分配 `difyAppId`（`WorkflowAppPoolService.allocate`）→ 同步学生工作流为 Draft（Sync-Before-Run）→ 执行 → 释放回池（`release`）。核心逻辑在 `LabWorkflowServiceImpl`、`LabWorkflowExecutionService` 与 FreeMode 相关类中。

```java
// 执行逻辑概要：difyAppId 来自 App 池分配
// 1. 从池分配
String difyAppId = workflowAppPoolService.allocate(userId, appMode);
// 2. 同步草稿并执行（Sync-Before-Run）
consoleDraftSyncService.syncDraft(difyAppId, graph, appMode);
DifyWorkflowRunResponse response = difyWorkflowClient.runWorkflow(difyAppId, request);
// 3. 释放回池（在 doFinally 中）
workflowAppPoolService.release(difyAppId);
```

### 6.2 StandardTrainingService（STANDARD）
STANDARD 模式由 `service-lab` 内的 `StandardTrainingServiceImpl` 负责：维护 `student_workflow`（mode='standard'）、下发 Step Protocol、校验并推进步骤；运行链路为从 App 池分配 → 同步学生 `graph_data` 为 Draft → Console Draft 执行 → 释放回池并写入审计。发布态 API 用于独立联调等场景，非课堂主路径。

## 8. 近期补充

本阶段在既有 App 池架构基础上，完成了“可运维、可审计、可观测、可并发治理”的增强，重点如下。

### 8.1 App 池运维能力补齐（教师端与管理侧）
*   **管理接口完善**：补齐 App 池运维 API，支持新增槽位、删除槽位、强制释放占用、队列统计查询等能力，支持教学现场快速干预与故障恢复。
*   **前端监控页落地**：新增教师端 `PoolMonitor` 页面（概览卡片 + 槽位表 + 操作按钮），并接入路由与侧边栏入口，形成可视化运维闭环。
*   **统一 API 契约**：在 `workflowPoolApi` 中沉淀池管理接口，前后端字段语义统一，降低联调与运维沟通成本。

### 8.2 审计与指标体系增强

*   **审计表新增**：新增 App 池运维审计表，关键操作（分配、释放、强制释放、槽位变更等）均落审计日志，满足教学管理与毕业设计可追溯要求。
*   **指标扩展**：补充 `queue/stale/force_release` 等核心指标，并统一监控 tags 规范，提升多维检索与看板可读性。
*   **观测告警完善**：已接入 Prometheus / Grafana，看板覆盖占用率、耗尽风险与恢复效率，并配置对应告警规则。

### 8.3 单学生单并发运行治理（后端权威判断）

为避免同一学生重复点击导致并发运行冲突、SSE 接口 500 噪声与资源争用，本阶段补齐了“后端判定 + 前端预检”的联合治理链路：

*   **后端互斥锁（权威）**：通过 Redis 运行锁（`WorkflowRunLockManager`）与运行登记（`RunningWorkflowRegistry`）保证同一学生同一时刻仅允许一个工作流运行。
*   **预检接口新增**：STANDARD 新增运行前预检接口 `GET /api/standard-training/run/preflight?userId=...`，返回 `running` 状态，作为是否允许发起 SSE 的后端权威依据。
*   **前端调用策略调整**：`run/stream` 等发起前先调用预检；若已在运行，则直接提示“该学生已有正在运行的实验，请稍后重试”，不再继续发起 SSE 请求。
*   **效果**：显著降低重复触发下的冲突请求与错误噪声，提升学生端运行体验与 App 池资源稳定性；同时保留后端二次拦截作为竞态兜底。

### 8.4 工程验证结论

*   后端 `service-lab` 模块完成编译通过（`mvn -DskipTests compile` / `clean compile`）。
*   App 池管理、审计、监控与并发互斥链路已完成联调与回归验证，可支撑教学高峰场景下的稳定运行。

### 8.5 DB / Redis 三源补偿与池审计事件

*   **三源对齐**：PostgreSQL `workflow_app_pool`（槽位 busy/idle）、Redis `RunningWorkflowRegistry`（运行中登记）、Redis `WorkflowRunLockManager`（用户级互斥）在进程崩溃或僵死占用时可能短暂不一致。在**僵死槽位回收**（定时、手动、分配前抢收）及**强制释放**成功后，对受影响 `locked_by_user_id` 执行运行登记注销并删除运行锁键，使预检与互斥状态与池状态一致。
*   **观察者式池审计**：池侧运维写审计由 `PoolAuditEvent` + `PoolAuditEventListener` 完成，与 `WorkflowAppPoolServiceImpl` 业务方法解耦，便于后续扩展异步或跨模块订阅。

### 8.6 App 池耗尽排队与 SSE 错误闭环

当 `workflow_app_pool` 中指定 `app_mode` 没有空闲槽位时，系统不再只返回“暂无可用执行环境”，而是进入可恢复的排队流程：

1. `WorkflowAppPoolServiceImpl.allocate(userId, appMode)` 在重试和僵死槽位回收后仍无法获得 App 时，调用 `AppPoolWaitQueueService.enqueue(...)`，将 `userId + appMode + expireAtMs` 写入 Redis List，并抛出 `BusinessException(PoolErrorCodes.APP_POOL_QUEUED, ...)`。
2. `LabWorkflowServiceImpl` 对 `APP_POOL_QUEUED` 保持语义码透传，避免把它改写成 `APP_POOL_UNAVAILABLE`，使前端能够区分“已排队等待通知”和“普通不可用”。
3. App 槽位在正常释放、手动强制释放或僵死回收后，`notifyQueuedUsers(appMode, slots)` 从 Redis 等待队列中 `leftPop` 有效用户，并通过 `/api/lab/pool/queue/subscribe` 对应的 SSE 连接发送 `slot_available` 事件。
4. 为避免释放发生在前端订阅之前导致通知丢失，`AppPoolQueueNotifyService` 对无连接用户记录一次 pending 通知；用户随后订阅时立即补发 `slot_available`。
5. 前端收到 `app_pool_queued` 后调用 `waitForPoolSlot(userId)` 订阅队列通知；收到 `slot_available` 后重新发起当前运行请求，再次走“分配 App → 同步草稿 → 执行 → 释放”的主路径。

SSE 运行接口还需要特殊处理业务异常。由于前端运行请求通常带有 `Accept: text/event-stream`，如果直接让 `BusinessException` 落入普通 `GlobalExceptionHandler`，Spring 可能尝试返回 JSON 并触发 `HttpMediaTypeNotAcceptableException`。因此 `LabController.sseResponse(...)` 会将 `BusinessException` 转为 SSE `event:error`，其中 `data` 保留 `code` 与 `message`；前端 `sseRequest` 再将该错误事件还原为 rejected error，继续进入排队/重试分支。

> 说明：`draft_workflow_not_exist` 日志通常表示 Dify 中该 App 的 Draft 尚未初始化。当前同步服务会记录 warn 并尝试无 hash 同步；只要后续 `syncWorkflowDraft` 返回 success，该日志不是 App 池耗尽的根因。App 池耗尽的可编程信号以 `app_pool_queued` / `app_pool_unavailable` 为准。

## 9. 前端规范 (NodeSidebar)
前端 `NodeSidebar.vue` 定义的 `defaultData` 必须严格符合 Dify 节点结构，以保证直接保存的数据是合法的。

示例 (LLM Node):
```javascript
{
  type: 'llm',
  title: 'LLM',
  model: {
    provider: 'langgenius/muxi/muxi',
    name: 'Qwen3-32B',
    mode: 'chat',
    completion_params: { temperature: 0.7 }
  },
  prompt_template: [
    { role: 'system', text: '' }
  ]
}
```
