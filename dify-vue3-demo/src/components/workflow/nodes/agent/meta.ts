import type { Component } from 'vue'
import { ChatDotRound } from '@element-plus/icons-vue'
import { getDefaultAgentModelValue } from '@/config/defaultModel'

export const type = 'agent'
export const label = 'Agent'
export const icon: Component = ChatDotRound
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

const OUTPUT_VARS = [{ name: 'text', type: 'String' }]
export function outputVariables(): { name: string; type: string }[] {
  return OUTPUT_VARS
}
