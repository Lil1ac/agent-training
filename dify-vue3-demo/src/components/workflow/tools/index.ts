/**
 * 工作流工具节点 - 适配工具注册表
 * 工作流工具节点与 Agent 节点共用本列表，在本目录新增工具并在此注册即可
 */
import type { WorkflowToolDefinition } from './types'
import { currentTimeDefinition } from './currentTime'

const registry: WorkflowToolDefinition[] = [
  currentTimeDefinition
]

export type { WorkflowToolDefinition, ToolSettingDef, ToolSettingValueType, DifyToolSettingValue } from './types'

/** 所有已适配工具列表（供工作流工具节点 / Agent 节点下拉选择） */
export function getWorkflowToolsList(): WorkflowToolDefinition[] {
  return registry
}

/** 根据 id 获取工具定义 */
export function getWorkflowToolById(id: string): WorkflowToolDefinition | undefined {
  return registry.find((t) => t.id === id)
}

/** 根据节点当前 provider + tool_name 解析出工具 id（便于回显选择） */
export function resolveWorkflowToolId(providerName: string, toolName: string): string | undefined {
  const found = registry.find(
    (t) => t.provider_name === providerName && t.tool_name === toolName
  )
  return found?.id
}

/**
 * 将适配工具定义转为 Agent 节点使用的工具项（agent_parameters.tools.value 数组元素）
 * Agent 使用 settings[key].value = { type, value } 的嵌套结构
 */
export function toAgentToolItem(definition: WorkflowToolDefinition): Record<string, unknown> {
  const settings: Record<string, { value: { type: string; value: string | [string, string] } }> = {}
  definition.settings?.forEach((s) => {
    settings[s.key] = {
      value: {
        type: s.valueType,
        value: s.default ?? (s.options?.[0]?.value ?? '')
      }
    }
  })
  return {
    provider_name: definition.provider_name,
    provider_show_name: definition.provider_name,
    type: definition.provider_type === 'builtin' ? 'builtin' : 'api',
    tool_name: definition.tool_name,
    tool_label: definition.tool_label,
    tool_description: `${definition.tool_label}（来自工作流工具列表）`,
    settings,
    parameters: {},
    enabled: true,
    extra: { description: definition.label }
  }
}

export { currentTimeToolId, currentTimeDefinition, TIMEZONE_OPTIONS } from './currentTime'
