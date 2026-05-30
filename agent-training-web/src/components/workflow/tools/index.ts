/**
 * 工作流工具节点适配注册表。
 * 工具节点与 Agent 节点共用本列表，在本目录新增工具并在此注册即可。
 */
import type { WorkflowToolDefinition, ToolCardConfig } from './types'
import { currentTimeDefinition } from './builtin/currentTime'
import { muxiImageDefinition } from './api/muxiImage'
import {
  amapMapDirectionsDefinition,
  amapMapGeocodeDefinition,
  amapMapSearchPlacesDefinition,
  amapMapWeatherDefinition
} from './builtin/amapMap'
import { bailianWebSearchDefinition } from './builtin/bailianWebSearch'
import {
  amapMcpDrivingDefinition,
  amapMcpGeoDefinition,
  amapMcpTextSearchDefinition,
  amapMcpWeatherDefinition
} from './mcp/amap'
import { bailianMcpWebSearchDefinition } from './mcp/bailian'

const registry: WorkflowToolDefinition[] = [
  // currentTimeDefinition,
  // muxiImageDefinition,
  amapMcpTextSearchDefinition,
  amapMcpGeoDefinition,
  amapMcpDrivingDefinition,
  amapMcpWeatherDefinition,
  bailianMcpWebSearchDefinition,
  // amapMapSearchPlacesDefinition,
  // amapMapGeocodeDefinition,
  // amapMapDirectionsDefinition,
  // amapMapWeatherDefinition,
  // bailianWebSearchDefinition
]

export type { WorkflowToolDefinition, ToolSettingDef, ToolSettingValueType, DifyToolSettingValue, ToolCardConfig, ToolCardFieldConfig } from './types'

/** 所有已适配工具列表，供工具节点和 Agent 节点下拉选择。 */
export function getWorkflowToolsList(): WorkflowToolDefinition[] {
  return registry
}

/** 根据 id 获取工具定义。 */
export function getWorkflowToolById(id: string): WorkflowToolDefinition | undefined {
  return registry.find((t) => t.id === id)
}

/** 根据 provider_name + tool_name 获取工具定义。 */
export function getWorkflowToolByProviderAndName(
  providerName: string,
  toolName: string
): WorkflowToolDefinition | undefined {
  if (!toolName) return undefined
  if (providerName) {
    return registry.find((t) => t.provider_name === providerName && t.tool_name === toolName)
  }
  const byName = registry.filter((t) => t.tool_name === toolName)
  return byName.length === 1 ? byName[0] : undefined
}

/** 根据节点当前 provider + tool_name 解析工具 id，便于回显选择。 */
export function resolveWorkflowToolId(providerName: string, toolName: string): string | undefined {
  const found = getWorkflowToolByProviderAndName(providerName, toolName)
  return found?.id
}

/**
 * 根据 provider_name + tool_name 获取执行流卡片配置。
 * providerName 为空时仅按 toolName 匹配，只有唯一匹配时返回。
 */
export function getToolCardConfig(providerName: string, toolName: string): ToolCardConfig | undefined {
  if (toolName) {
    if (providerName) {
      const tool = registry.find(
        (t) => t.provider_name === providerName && t.tool_name === toolName
      )
      return tool?.card
    }
    const byName = registry.filter((t) => t.tool_name === toolName)
    if (byName.length === 1) return byName[0].card
  }
  return undefined
}

/**
 * 根据步骤标题匹配工具并返回卡片配置，用于执行流缺少 provider_name/tool_name 时回退匹配。
 */
export function getToolCardConfigByTitle(stepTitle: string): ToolCardConfig | undefined {
  if (!stepTitle || typeof stepTitle !== 'string') return undefined
  const t = stepTitle.trim()
  const tool = registry.find((def) => def.label === t || def.tool_label === t)
  return tool?.card
}

/**
 * 根据 provider_name + tool_name 解析工具展示名，用于画布与执行流卡片统一显示。
 */
export function getToolDisplayLabel(providerName: string, toolName: string): string | undefined {
  const tool = getWorkflowToolByProviderAndName(providerName, toolName)
  return tool ? (tool.tool_label ?? tool.label) : undefined
}

/**
 * 将适配工具定义转为 Agent 节点使用的工具项。
 * Agent 使用 settings[key].value = { type, value } 的嵌套结构。
 */
export function toAgentToolItem(definition: WorkflowToolDefinition): Record<string, unknown> {
  const settings: Record<string, { value: { type: string; value: string | number | boolean | [string, string] } }> = {}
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
    provider_show_name: definition.tool_label,
    type: definition.provider_type,
    tool_name: definition.tool_name,
    tool_label: definition.tool_label,
    tool_description: `${definition.tool_label}（来自工作流工具列表）`,
    settings,
    parameters: {},
    enabled: true,
    extra: { description: definition.label }
  }
}

export { currentTimeToolId, currentTimeDefinition, TIMEZONE_OPTIONS } from './builtin/currentTime'
export { muxiImageToolId, muxiImageDefinition } from './api/muxiImage'
export {
  amapMapDirectionsDefinition,
  amapMapDirectionsToolId,
  amapMapGeocodeDefinition,
  amapMapGeocodeToolId,
  amapMapSearchPlacesDefinition,
  amapMapSearchPlacesToolId,
  amapMapWeatherDefinition,
  amapMapWeatherToolId
} from './builtin/amapMap'
export {
  baiduMapDirectionsDefinition,
  baiduMapDirectionsToolId,
  baiduMapSearchPlacesDefinition,
  baiduMapSearchPlacesToolId,
  baiduMapWeatherDefinition,
  baiduMapWeatherToolId
} from './builtin/baiduMap'
export { bailianWebSearchDefinition, bailianWebSearchToolId } from './builtin/bailianWebSearch'
export {
  amapMcpDrivingDefinition,
  amapMcpDrivingToolId,
  amapMcpGeoDefinition,
  amapMcpGeoToolId,
  amapMcpTextSearchDefinition,
  amapMcpTextSearchToolId,
  amapMcpWeatherDefinition,
  amapMcpWeatherToolId
} from './mcp/amap'
export { bailianMcpWebSearchDefinition, bailianMcpWebSearchToolId } from './mcp/bailian'
