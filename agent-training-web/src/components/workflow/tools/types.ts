/**
 * 工作流工具节点适配类型定义。
 * 与 Dify 工作流工具节点数据结构对齐，用于先选工具、再展示该工具配置。
 */

/** 配置项取值类型：常量、变量引用、混合文本。 */
export type ToolSettingValueType = 'constant' | 'variable' | 'mixed'

/** 单个配置项定义，对应 Dify 工具配置。 */
export interface ToolSettingDef {
  key: string
  label: string
  description?: string
  valueType: ToolSettingValueType
  /** 文本或数字输入控件类型，无 options 时生效。 */
  inputType?: 'text' | 'number'
  default?: string
  /** 可选下拉项，有值时渲染为 select。 */
  options?: { value: string; label: string }[]
  placeholder?: string
}

/** 执行流卡片字段展示配置。 */
export interface ToolCardFieldConfig {
  /** 对应 step.inputs / step.outputs 的键名。 */
  key: string
  /** 卡片上显示的标签。 */
  label: string
}

/** 执行流卡片适配配置。 */
export interface ToolCardConfig {
  /** 要展示的输入字段，按数组顺序展示。 */
  inputFields: ToolCardFieldConfig[]
  /** 要展示的输出字段，按数组顺序展示。 */
  outputFields: ToolCardFieldConfig[]
}

/** 适配工具定义，供工具节点和 Agent 节点选择使用。 */
export interface WorkflowToolDefinition {
  id: string
  label: string
  /** Dify 工具身份字段。 */
  provider_id: string
  provider_type: 'api' | 'builtin' | 'plugin' | 'mcp' | 'workflow'
  provider_name: string
  provider_icon?: unknown
  provider_icon_dark?: unknown
  plugin_id?: string
  plugin_unique_identifier?: string
  is_team_authorization?: boolean
  tool_name: string
  tool_label: string
  tool_description?: string
  paramSchemas?: Record<string, any>[]
  params?: Record<string, any>
  /** 工具配置项，对应 Dify tool_configurations。 */
  settings: ToolSettingDef[]
  /** 工具参数项，对应 Dify tool_parameters。 */
  parameters?: ToolSettingDef[]
  /** 可被下游节点引用的输出变量定义。 */
  outputVariables?: { name: string; type: string }[]
  /** 执行流卡片适配，不填则使用通用 tool 展示。 */
  card?: ToolCardConfig
}

/** Dify tool_configurations 单项扁平结构。 */
export interface DifyToolSettingValue {
  type: 'constant' | 'variable' | 'mixed'
  value: string | number | boolean | [string, string]
}
