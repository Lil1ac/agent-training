# 工作流工具节点 - 适配工具

本目录用于存放**已适配的工具定义**，与 Dify 工作流工具节点一致。在画布上选中「工具」节点后，在属性面板内**先选择工具**，再展示该工具的**设置**（如 获取当前时间 的格式、时区）。

## 目录结构

- `types.ts` - 类型定义：`WorkflowToolDefinition`、`ToolSettingDef` 等
- `index.ts` - 注册表：`getWorkflowToolsList()`、`getWorkflowToolById()`，新工具在此注册
- `builtin/` - `provider_type: builtin` 的工具定义
- `api/` - `provider_type: api` 的工具定义
- `mcp/` - `provider_type: mcp` 的工具定义
- 新增工具：按 Dify DSL 的 `provider_type` 放入对应目录，导出定义，并在 `index.ts` 的 `registry` 中注册

## 如何新增一个适配工具

1. 按 Dify DSL 的 `provider_type` 选择目录，例如 `mcp/myTool.ts`。
2. 定义并导出 `WorkflowToolDefinition`：
   - `id`：唯一 id，如 `'time/current_time'`
   - `label`：节点内下拉显示名称
   - `provider_id`、`provider_type`、`provider_name`、`tool_name`、`tool_label`：与 Dify 一致
   - `settings`：该工具的「设置」项（对应 Dify `tool_configurations`），每项包含 `key`、`label`、`valueType`（`constant`/`variable`/`mixed`）、`default`、可选 `options`（下拉）、`description`
   - 若有参数：`parameters` 数组，结构同 `settings`
   - **执行流卡片**（可选）：增加 `card: { inputFields, outputFields }`，用于执行详情/实验分析中该工具步骤的输入输出展示；不填则使用通用展示（工具名 + result）。
     - `inputFields`: `{ key: string, label: string }[]`，对应 `step.inputs` 的键与展示标签（如 `{ key: 'format', label: '格式' }`）。
     - `outputFields`: `{ key: string, label: string }[]`，对应 `step.outputs` 的键与展示标签（如 `{ key: 'result', label: '结果' }`）。
3. 在 `index.ts` 中 import 并加入 `registry` 数组。
4. 保存后，属性面板「选择工具」下拉中会出现新工具，选中后即展示其配置表单；若配置了 `card`，执行流中该工具步骤会按配置展示输入输出。

## 参考

- Dify 工具节点实体：`dify/api/core/workflow/nodes/tool/entities.py`
- 当前示例：`currentTime.ts`（获取当前时间，格式 + 时区）
