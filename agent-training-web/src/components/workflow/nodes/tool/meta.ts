import type { Component } from 'vue'
import { SetUp } from '@element-plus/icons-vue'
import { getWorkflowToolByProviderAndName } from '../../tools'

export const type = 'tool'
export const label = '工具'
export const icon: Component = SetUp
export const defaultData = () => ({
  title: '工具',
  type: 'tool',
  provider_id: '',
  provider_type: 'api',
  provider_name: '',
  tool_name: '',
  tool_label: '',
  tool_configurations: {},
  tool_parameters: {},
  tool_node_version: '2',
  credential_id: null
})

const DEFAULT_OUTPUT_VARS = [
  { name: 'text', type: 'String' },
  { name: 'files', type: 'Array[File]' },
  { name: 'json', type: 'Array[Object]' }
]
export function outputVariables(data?: Record<string, any>): { name: string; type: string }[] {
  const providerName = String(data?.provider_name ?? '')
  const toolName = String(data?.tool_name ?? '')
  if (String(data?.provider_type ?? '') === 'mcp') return DEFAULT_OUTPUT_VARS
  const def = getWorkflowToolByProviderAndName(providerName, toolName)
  if (def?.outputVariables?.length) return def.outputVariables
  return DEFAULT_OUTPUT_VARS
}
