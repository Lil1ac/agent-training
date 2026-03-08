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
系统围绕 Task 提供两种执行模式，底层执行语义不同，但共享同一套工作流模型与 TaskConfig（GraphConfig + allowedNodes）。

*   **自由实验模式 (EXPERIMENT)**:
    *   **一学生一 App**：每个学生在 `users.dify_app_id` 绑定专属 Dify App，同一个学生跨 Task 复用同一 App。
    *   **Draft + Run**：执行前将数据库中的学生工作流同步为该 App 的 Draft，然后立即运行 Draft。
    *   **运行互斥**：同一学生同一时间只允许运行一次（后端 Redis 锁 + 前端按钮禁用）。
*   **标准演练模式 (STANDARD)**:
    *   **教学状态机**：学生的 STANDARD 进度存放在 `student_standard_state`，其中 `graph_data` 仅用于教学校验，不参与真实执行。
    *   **发布态运行**：运行时只调用“老师发布的 Dify App”（发布态 run/parameters），不使用学生草稿，不使用 Draft。
    *   **执行审计关联**：STANDARD 运行写入 `execution_trace.standard_state_id`（EXPERIMENT 仍使用 `workflow_id`）。
    *   **步骤强约束**：前端基于 Step Protocol 控制可编辑能力；后端在 `step/complete` 与 `run` 时二次校验。

## 3. 分层架构规范 (Layered Architecture Standard)

本次重构严格遵循 **Domain-Driven Design (DDD)** 的分层思想，明确了各层对象的职责。

### 3.1 对象定义
| 对象类型 | 缩写 | 存放位置 | 职责 | 示例 |
| :--- | :--- | :--- | :--- | :--- |
| **Persistent Object** | **PO (Entity)** | `service-workflow/.../entity` | 数据库表的一对一映射，**严禁**流出 Service 层。 | `StudentWorkflow` |
| **Data Transfer Object** | **DTO** | `agent-training-api` | 服务间调用的标准契约，可用于 Controller 的入参和出参。 | `StudentWorkflowDTO` |
| **View Object** | **VO** | `service-workflow/.../vo` | (可选) 仅用于特定 UI 展示需求，本架构中尽量直接复用 DTO。 | `StudentWorkflowVO` |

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
        FE->>CTL: POST /student-workflow/execute/stream
        CTL->>SVC: executeStudentWorkflowStream(DTO)
        SVC->>DB: Get Graph Data
        SVC->>Dify: Sync Draft (Student App)
        SVC->>Dify: Run Draft (SSE)
        Dify-->>SVC: Stream
    else STANDARD 标准演练模式
        FE->>CTL: POST /standard-training/run/stream
        CTL->>SVC: runStream(userId, taskId, inputs)
        SVC->>DB: Load student_standard_state & Step Protocol
        SVC->>Dify: Run Published App (SSE)
        Dify-->>SVC: Stream
    end
    SVC->>DB: Save Execution Trace (executionMode)
    CTL-->>FE: Stream / Response
```

## 6. 关键代码实现

### 6.1 StudentWorkflowServiceImpl.java（EXPERIMENT）
废弃了 `mergeWorkflow`，采用直接保存逻辑。在 EXPERIMENT 的执行链路中实现了 Sync-Before-Run。

```java
// 执行逻辑
@Override
public StudentWorkflowRunDTO executeStudentWorkflow(StudentWorkflowRunDTO runDTO) {
    // ...
    // 1. 获取最新 Hash
    DifyWorkflowDraftDTO currentDraft = difyWorkflowClient.getWorkflowDraft(difyAppId);
    // 2. 注入 Hash 并同步
    syncDTO.setHash(currentDraft.getHash());
    difyWorkflowClient.syncWorkflowDraft(difyAppId, syncDTO);
    // 3. 执行
    DifyWorkflowResponse response = difyWorkflowClient.runWorkflow(difyAppId, request);
    // 4. 审计并转换
    ExecutionTraceDTO trace = saveTrace(response);
    return converter.convert(trace, StudentWorkflowRunDTO.class);
}
```

### 6.2 StandardTrainingService（STANDARD）
STANDARD 模式由独立服务 `service-standard-training` 负责：维护 `student_standard_state`、下发 Step Protocol、校验并推进步骤、以及调用发布态 App 运行并写入审计。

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
