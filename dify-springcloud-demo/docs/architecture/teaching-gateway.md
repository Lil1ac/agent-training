# 教学网关架构设计 (Teaching Gateway Architecture)

> **与保存/执行策略的关系**：**学生工作流保存**已采用**全量透传**（前端提交完整 Dify DSL，后端直接落库，不做合并），详见 [workflow-architecture.md](workflow-architecture.md)。本文中的 **WorkflowAdapter.mergeWorkflow（底色涂抹 + 差异覆盖）** 适用于：需要“任务底图 + 学生差异”的**教学校验**或**标准演练（STANDARD）** 等场景；**EXPERIMENT 模式下的保存**不再使用 merge，执行前采用“执行前即时同步”（Sync-Before-Run）。

## 1. 概述
教学网关旨在 Dify 引擎之上构建一层“受控”的教学环境，实现老师下发半成品任务、学生进行有限配置的闭环。通过“底色涂抹 + 差异覆盖”策略（在需要底图+差异校验的场景），确保学生只能在老师划定的安全范围内进行创新。

## 2. 核心数据模型

### 2.1 数据库扩展 (TaskRepository)
在 `task_repository` 表中新增了三个核心 JSONB 字段：

| 字段名 | 类型 | 说明 |
| :--- | :--- | :--- |
| `graph_data` | JSONB | **任务底图 (Template)**: 老师预设的完整 Dify DSL，包含所有节点、边及默认配置。 |
| `allowed_nodes` | JSONB | **准入白名单**: 定义学生允许使用的节点类型列表（如 `['llm', 'retriever']`）。 |
| `graph_config` | JSONB | **三层权限配置**: 定义节点锁定、可编辑字段及全局操作权限。 |

### 2.2 权限配置结构 (GraphConfig)
`graph_config` 采用三层校验结构：

```json
{
  "nodes": {
    "node-uuid-1": { 
      "locked": true, 
      "editableFields": ["data.prompt_template", "data.model"] 
    }
  },
  "defaultRules": {
    "llm": { 
      "editableFields": ["data.temperature"] 
    }
  },
  "global": {
    "allowAddNode": false,
    "allowDeleteNode": false
  }
}
```

## 3. Workflow Adapter (后端适配器)

位于 `service-workflow` 模块，核心类为 [WorkflowAdapter.java](file:///d:/prog/agent-training/dify-springcloud-demo/service-workflow/service-workflow-server/src/main/java/com/agent/training/workflow/service/WorkflowAdapter.java)。

### 3.1 核心逻辑：底色涂抹 + 差异覆盖
合并过程以老师的 `graph_data` 为画布（底色），将学生提交的 `studentJson` 作为差异层进行覆盖。

**合并步骤**：
1.  **加载底图**：读取 `task.graph_data`，将其所有节点作为初始状态。
2.  **应用差异**：遍历学生提交的节点列表。
    *   **更新现有节点**：如果节点 ID 存在于底图中，检查权限后更新允许的字段。
    *   **添加新节点**：如果节点 ID 不存在，检查 `global.allowAddNode` 权限。
3.  **处理删除**：遍历底图节点，若学生提交中缺失且 `global.allowDeleteNode` 为 `true`，则移除该节点；否则保留（防止误删）。

### 3.2 三层校验机制
适配器在合并每个节点时执行严格校验：

1.  **ID 级校验 (Specific Node)**:
    *   检查 `config.nodes[nodeId]`。
    *   如果存在配置，仅允许修改 `editableFields` 指定的字段路径。
2.  **类型级校验 (Type Category)**:
    *   如果 ID 级未命中，检查 `config.defaultRules[nodeType]`。
    *   应用该类型的通用编辑规则。
3.  **全局拦截 (Global Guard)**:
    *   如果上述规则均未命中，且节点为新增节点，检查 `global.allowAddNode`。
    *   如果为 false，直接拒绝并抛出异常。

### 3.3 安全性增强
*   **路径解析**：支持 `data.model.name` 等深层 JSON 路径解析，确保只修改特定叶子节点，不覆盖整个对象。
*   **变量引用检查**：在合并 `text` 类型字段（如 Prompt）时，正则扫描 `{{#node_id.var#}}` 格式变量。
    *   校验 `node_id` 是否存在于当前上下文。
    *   防止学生注入指向不存在节点的引用导致引擎崩溃。
*   **只读保护**：敏感参数（如 `provider`, `api_key`）如果不包含在 `editableFields` 中，始终保持老师底图中的原值。

## 4. 交互流程

1.  **加载任务**：
    *   前端调用 `GET /api/tasks/{id}`。
    *   后端返回 `TaskDTO`，包含 `graphData` (完整底图), `allowedNodes`, `graphConfig`。
    *   前端根据 `graphConfig` 渲染只读/锁定状态。

2.  **保存/执行**：
    *   **保存**：当前 EXPERIMENT 模式为全量透传，前端提交完整 graph，后端直接写入 `workflow` 表，不再走 `mergeWorkflow`。
    *   **需合并时**（如 STANDARD 教学校验或历史兼容）：可调用 `WorkflowAdapter.mergeWorkflow(template, studentDiff, config)` 生成最终 DSL，再落库或发送 Dify。

## 5. 数据库变更记录
参见 [V20240101_add_task_constraints.sql](file:///d:/prog/agent-training/dify-springcloud-demo/docs/sql/V20240101_add_task_constraints.sql)。
