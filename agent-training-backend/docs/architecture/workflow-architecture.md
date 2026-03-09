# 工作流保存与执行架构 (Workflow Save & Execution Architecture)

**版本**: 2.2.0
**更新日期**: 2026-02-11
**状态**: 已实施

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
    *   **动态工作流 + App 池**：同样从池中分配 App，将学生当前 `student_standard_state.graph_data` 同步为 Draft 后执行，用毕释放；即 STANDARD 也运行学生编辑的图，并非仅“发布态固定 App”。
    *   **教学状态机**：STANDARD 进度存放在 `student_standard_state`（含 `graph_data`、步骤进度、协议版本等），用于步骤校验与审计。
    *   **执行审计关联**：STANDARD 运行写入 `execution_trace.standard_state_id`（EXPERIMENT 使用 `workflow_id`）。
    *   **步骤强约束**：前端基于 Step Protocol 控制可编辑能力；后端在 `step/complete` 与 `run` 时二次校验。发布态 API（API Key）用于调试/对比等独立场景。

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
        SVC->>DB: Load student_standard_state & Step Protocol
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
STANDARD 模式由 `service-lab` 内的 `StandardTrainingServiceImpl` 负责：维护 `student_standard_state`、下发 Step Protocol、校验并推进步骤；运行链路为从 App 池分配 → 同步学生 `graph_data` 为 Draft → Console Draft 执行 → 释放回池并写入审计。发布态 API 用于调试/对比等场景。

## 7. 前端规范 (NodeSidebar)
前端 `NodeSidebar.vue` 定义的 `defaultData` 必须严格符合 Dify 节点结构，以保证直接保存的数据是合法的。

示例 (LLM Node):
```javascript
{
  type: 'llm',
  title: 'LLM',
  model: {
    provider: 'langgenius/tongyi/tongyi',
    name: 'qwen3-8b',
    mode: 'chat',
    completion_params: { temperature: 0.7 }
  },
  prompt_template: [
    { role: 'system', text: '' }
  ]
}
```
