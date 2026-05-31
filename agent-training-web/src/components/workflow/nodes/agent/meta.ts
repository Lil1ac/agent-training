import type { Component } from 'vue'
import { Cpu } from '@element-plus/icons-vue'
import { getDefaultAgentModelValue } from '@/config/defaultModel'

export const type = 'agent'
export const label = 'Agent'
export const icon: Component = Cpu
export const defaultData = () => ({
  type: 'agent',
  title: 'Agent',
  agent_strategy_provider_name: 'langgenius/agent/agent',
  agent_strategy_name: 'function_calling',
  agent_strategy_label: 'FunctionCalling',
  tool_node_version: '2',
  output_schema: {},
  agent_parameters: {
    instruction: { type: 'constant', value: '' },
    query: { type: 'constant', value: '' },
    model: { type: 'constant', value: getDefaultAgentModelValue() },
    tools: { type: 'constant', value: [] },
    max_iterations: { type: 'constant', value: 3 }
  }
})

function schemaTypeToDisplay(raw: any): string {
  const type = String(raw?.type ?? '').toLowerCase()
  if (type === 'array') {
    const itemType = String(raw?.items?.type ?? 'Unknown')
    return `Array[${itemType.charAt(0).toUpperCase()}${itemType.slice(1)}]`
  }
  return type ? `${type.charAt(0).toUpperCase()}${type.slice(1)}` : 'Unknown'
}

export function outputVariables(data?: Record<string, any>): { name: string; type: string }[] {
  const schema = data?.output_schema?.properties
  const schemaVars = schema && typeof schema === 'object'
    ? Object.entries(schema).map(([name, value]) => ({ name, type: schemaTypeToDisplay(value) }))
    : []
  return [
    ...schemaVars,
    { name: 'text', type: 'String' },
    { name: 'files', type: 'Array[File]' },
    { name: 'json', type: 'Array[Object]' },
    { name: 'usage', type: 'Object' }
  ]
}
