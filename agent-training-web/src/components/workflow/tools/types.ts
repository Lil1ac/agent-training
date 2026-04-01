/**
 * 工作流工具节点 - 适配工具类型定义
 * 与 Dify 工作流工具节点数据结构对齐，用于「先选工具、再展示该工具配置」
 */

/** 配置项取值类型：常量 / 变量（引用上游） / mixed（可含变量插值） */
export type ToolSettingValueType = 'constant' | 'variable' | 'mixed'

/** 单个配置项定义（对应 Dify 工具设置，如 格式、时区） */
export interface ToolSettingDef {
  key: string
  label: string
  description?: string
  valueType: ToolSettingValueType
  /** 文本/数字输入控件类型（无 options 时生效） */
  inputType?: 'text' | 'number'
  default?: string
  /** 可选：下拉选项，有则渲染为 select */
  options?: { value: string; label: string }[]
  placeholder?: string
}

/** 执行流卡片：单个字段展示配置 */
export interface ToolCardFieldConfig {
  /** 对应 step.inputs / step.outputs 的键名 */
  key: string
  /** 卡片上显示的标签 */
  label: string
}

/** 执行流卡片适配配置：定义该工具在执行详情中的输入/输出展示 */
export interface ToolCardConfig {
  /** 要展示的输入字段（键名 + 展示标签），顺序即展示顺序 */
  inputFields: ToolCardFieldConfig[]
  /** 要展示的输出字段（键名 + 展示标签），顺序即展示顺序 */
  outputFields: ToolCardFieldConfig[]
}

/** 适配工具定义：供节点内选择工具后展示其配置 */
export interface WorkflowToolDefinition {
  id: string
  label: string
  /** Dify 工具身份 */
  provider_id: string
  provider_type: 'api' | 'builtin'
  provider_name: string
  tool_name: string
  tool_label: string
  /** 该工具的设置项（对应 Dify tool_configurations） */
  settings: ToolSettingDef[]
  /** 可选：工具参数（对应 Dify tool_parameters），多数 builtin 无 */
  parameters?: ToolSettingDef[]
  /** 可选：该工具可被下游节点引用的输出变量定义 */
  outputVariables?: { name: string; type: string }[]
  /** 可选：执行流卡片适配，不填则使用通用 tool 展示（工具名 + result） */
  card?: ToolCardConfig
}

/** Dify tool_configurations 单项：扁平结构 { type, value }，如 format: { type: "mixed", value: "%Y-%m-%d %H:%M:%S" } */
export interface DifyToolSettingValue {
  type: 'constant' | 'variable' | 'mixed'
  value: string | [string, string]
}
