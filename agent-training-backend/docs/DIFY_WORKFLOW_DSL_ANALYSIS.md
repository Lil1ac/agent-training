# Dify 工作流 DSL 结构分析

## 1. 整体结构

```yaml
app:  # 应用基本信息
 dependencies:  # 依赖项列表
 kind: app  # 类型标识
 version: 0.5.0  # DSL 版本
 workflow:  # 工作流核心配置
   conversation_variables: []  # 会话变量
   environment_variables: []  # 环境变量
   features: {}  # 功能配置
   graph: {}  # 工作流图结构
   rag_pipeline_variables: []  # RAG 管道变量
```

## 2. 工作流图 (graph) 结构

### 2.1 核心结构

```yaml
graph:
  edges: []  # 边集合
  nodes: []  # 节点集合
  viewport: {}  # 画布视图配置
```

## 3. 节点 (Nodes) 分析

### 3.1 节点通用结构

```yaml
- data:  # 节点核心业务数据
    selected: false  # 是否被选中
    title: 用户输入1231  # 节点显示名称
    type: start  # 节点业务类型
    variables: []  # 节点变量
  height: 72  # 节点高度
  id: '1767103892160'  # 节点唯一标识符
  position:  # 节点位置
    x: 50
    y: 281.12944943670385
  positionAbsolute:  # 节点绝对位置
    x: 50
    y: 281.12944943670385
  selected: false  # 节点选中状态
  sourcePosition: right  # 源连接点位置
  targetPosition: left  # 目标连接点位置
  type: custom  # 节点渲染类型
  width: 242  # 节点宽度
```

### 3.2 节点字段说明

| 字段 | 类型 | 描述 |
|------|------|------|
| `id` | String | 节点唯一ID |
| `type` | String | 渲染类型 (`custom`) |
| `data` | Object | 核心业务数据 |
| `data.type` | String | 业务类型 (`start`/`llm`/`answer`等) |
| `data.title` | String | 显示名称 |
| `position` | Object | 相对位置 `{x, y}` |
| `positionAbsolute` | Object | 绝对位置 `{x, y}` |
| `width` | Number | 节点宽度 |
| `height` | Number | 节点高度 |
| `sourcePosition` | String | 源连接点位置 |
| `targetPosition` | String | 目标连接点位置 |

### 3.3 节点类型

| 类型 | 描述 |
|------|------|
| `start` | 开始节点 |
| `end` | 结束节点 (Workflow应用) |
| `llm` | 大语言模型节点 |
| `answer` | 直接回复节点 (Chat应用) |
| `retriever` | 检索器节点 |
| `tool` | 工具调用节点 |
| `condition` | 条件分支节点 |
| `loop` | 循环节点 |
| `iteration` | 迭代节点 |

### 3.4 结束节点 (End) 结构示例

End 节点用于 Workflow 类型应用，定义工作流的最终输出。

```yaml
- data:
    title: 结束
    type: end
    outputs:
      - variable: result
        value_selector:
          - 1767103892160  # 来源节点ID (如 LLM 节点)
          - text           # 来源变量 Key
  id: 'end-node-1'
  # ... 其他通用字段
```

### 3.5 节点输出与可用变量（变量选择器）

以下根据 DSL 约定，说明各节点在「变量选择器」中可用的输出/参数，引用格式为 `{{#节点ID.变量名#}}`。

| 节点类型 | 可用变量来源 | 说明 |
|----------|--------------|------|
| **start** | `data.variables[]` | 每个元素的 `variable`/`label` 作为变量名；类型由 `type` 推导（如 text-input → String）。引用：`{{#start节点ID.topic#}}`。 |
| **llm** | 固定 | 输出 `text`（String）。引用：`{{#llm节点ID.text#}}`。 |
| **parameter-extractor** | `data.parameters[]` + 汇总 | 每个参数的 `name` 作为独立输出（类型由 `type`，如 array[string]）；另有 `result`（Object）为完整解析结果。引用：`{{#节点ID.topics#}}` 等。 |
| **iteration** | 视上下文 | **迭代外**（如 End 节点选来源）：输出 `output`（Array），即 `output_selector` 收集的结果。**迭代内**（编辑迭代内子节点时）：暴露「当前迭代」`item`（当前元素，类型由 `iterator_input_type` 推导，如 array[string]→String）、`index`（Number）。引用：`{{#迭代节点ID.item#}}`、`{{#迭代节点ID.index#}}`。 |
| **loop** | 循环变量 | 由 `data.loop_variables` 定义；终止条件等使用 `variable_selector: [loop节点ID, 变量名]`。 |
| **end** | 仅消费 | `outputs[].value_selector` 为 `[节点ID, 变量名]`，从上游节点取输出。 |
| **if-else / question-classifier** | 仅分支 | 不作为变量来源出现在选择器中。 |

- **迭代节点**：`iterator_selector` 为 `[节点ID, 变量名]`，表示对该节点的该变量（多为数组）逐项迭代；迭代内子节点可引用 `item`、`index`。`output_selector` 为 `[迭代内节点ID, 变量名]`，表示收集该节点该输出组成迭代的 `output`。

## 4. 边 (Edges) 分析

### 4.1 边通用结构

```yaml
- data:  # 边的核心数据
    sourceType: start  # 源节点业务类型
    targetType: llm  # 目标节点业务类型
  id: 1767103892160-llm  # 边唯一标识符
  source: '1767103892160'  # 源节点id
  sourceHandle: source  # 源连接点id
  target: llm  # 目标节点id
  targetHandle: target  # 目标连接点id
  type: custom  # 边渲染类型
```

### 4.2 边字段说明

| 字段 | 类型 | 描述 |
|------|------|------|
| `id` | String | 边唯一ID |
| `type` | String | 渲染类型 (`custom`) |
| `source` | String | 源节点ID |
| `target` | String | 目标节点ID |
| `sourceHandle` | String | 源连接点标识 |
| `targetHandle` | String | 目标连接点标识 |
| `data` | Object | 边核心数据 |
| `data.sourceType` | String | 源节点业务类型 |
| `data.targetType` | String | 目标节点业务类型 |

## 5. 视口 (Viewport) 分析

```yaml
viewport:
  x: 59.245592174099556  # 画布x偏移
  y: 41.52465933834708  # 画布y偏移
  zoom: 1.1486983549970349  # 画布缩放比例
```

## 6. 数据库设计

### 6.1 核心表结构

| 字段名 | 数据类型 | 描述 |
|--------|----------|------|
| `id` | `VARCHAR(36)` | 工作流唯一标识 |
| `app_id` | `VARCHAR(36)` | 应用ID（外键） |
| `name` | `VARCHAR(255)` | 工作流名称 |
| `graph_data` | `JSONB` | 完整工作流图结构 |
| `features` | `JSONB` | 功能配置 |
| `environment_variables` | `JSONB` | 环境变量 |
| `conversation_variables` | `JSONB` | 会话变量 |
| `hash` | `VARCHAR(64)` | 工作流内容哈希值 |
| `created_at` | `TIMESTAMP` | 创建时间 |
| `updated_at` | `TIMESTAMP` | 更新时间 |

### 6.2 SQL 表定义

```sql
CREATE TABLE student_workflow (
  id SERIAL PRIMARY KEY,
  user_id VARCHAR(36) NOT NULL,
  task_id VARCHAR(36) NOT NULL,
  app_id VARCHAR(36) NOT NULL,
  name VARCHAR(255) NOT NULL,
  graph_data JSONB NOT NULL,
  features JSONB NOT NULL,
  environment_variables JSONB NOT NULL,
  conversation_variables JSONB NOT NULL,
  hash VARCHAR(64) NOT NULL,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
```

## 7. 前端画布生成

### 7.1 渲染流程

```
1. 从数据库加载 graph_data
2. 解析 viewport 配置，初始化画布视图
3. 遍历 nodes 数组，渲染每个节点
4. 遍历 edges 数组，渲染连接线
5. 绑定交互事件（拖动、连接、编辑等）
```

### 7.2 节点渲染示例

```javascript
// 节点类型映射
const nodeTypeMap = {
  start: StartNode,
  llm: LLMNode,
  answer: AnswerNode,
  retriever: RetrieverNode,
  tool: ToolNode,
};

// 生成节点
const reactFlowNodes = graph.nodes.map(node => ({
  ...node,
  type: nodeTypeMap[node.data.type] || 'custom',
}));

// 生成边
const reactFlowEdges = graph.edges.map(edge => ({
  ...edge,
  type: 'smoothstep',
}));
```

## 8. 关键技术点

### 8.1 节点类型扩展

- 支持动态注册新节点类型
- 节点类型与组件的映射关系
- 节点配置表单的动态生成

### 8.2 边的连接规则

- 不同类型节点之间的连接限制
- 连接点位置的动态计算
- 边的可视化样式定制

### 8.3 数据一致性

- 前端修改与后端同步
- hash 校验机制
- 并发冲突处理

## 9. 最佳实践

### 9.1 数据库设计

1. **使用 JSONB**：优先使用 PostgreSQL 的 JSONB 类型，支持高效查询和索引
2. **版本控制**：保存 DSL 版本号，便于数据迁移
3. **增量更新**：使用 hash 字段实现增量更新，避免全量更新

### 9.2 前端设计

1. **组件化设计**：将不同类型的节点封装为独立组件
2. **状态管理**：使用 Zustand 或 Redux 管理画布状态
3. **性能优化**：
   - 大量节点时使用虚拟滚动
   - 使用 React.memo 优化组件渲染
   - 防抖处理节点拖拽和连接

### 9.3 后端设计

1. **API 设计**：
   - GET /workflows/{id}/graph：获取工作流图
   - POST /workflows/{id}/graph：更新工作流图
   - PUT /workflows/{id}/graph/nodes：添加/更新节点
   - DELETE /workflows/{id}/graph/nodes/{nodeId}：删除节点
2. **验证机制**：验证工作流结构的合法性
3. **并发控制**：使用乐观锁（hash 字段）处理并发编辑

## 10. 总结

Dify 工作流 DSL 采用了清晰的层级结构，通过 `nodes`、`edges` 和 `viewport` 三个核心字段描述完整的工作流图。数据库设计应完整保存这些结构，前端画布根据这些数据渲染可视化界面。

**核心设计要点**：

1. **数据完整性**：完整保存 DSL 结构，支持双向转换
2. **类型安全**：使用强类型 JSON 处理库（如 Zod、TypeBox）
3. **扩展性**：设计灵活的架构，支持未来版本扩展
4. **性能优化**：合理设计索引和渲染策略
5. **用户体验**：提供直观的可视化编辑界面

通过遵循这些设计原则，可以构建一个高效、可靠、易用的工作流管理系统。