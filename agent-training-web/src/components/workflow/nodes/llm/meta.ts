import type { Component } from 'vue'
import { MagicStick } from '@element-plus/icons-vue'
import { getDefaultLlmModel } from '@/config/defaultModel'
import { randomUUID } from '@/utils/uuid'

export const type = 'llm'
export const label = '大模型'
export const icon: Component = MagicStick
export const defaultData = () => ({
  type: 'llm',
  title: 'LLM',
  model: getDefaultLlmModel(),
  prompt_template: [
    { role: 'system', text: '', id: randomUUID() }
  ],
  context: { enabled: false, variable_selector: [] },
  vision: { enabled: false }
})

export function outputVariables(data?: Record<string, any>): { name: string; type: string }[] {
  const vars = [
    { name: 'text', type: 'String' },
    { name: 'reasoning_content', type: 'String' },
    { name: 'usage', type: 'Object' }
  ]
  if (data?.structured_output_enabled && data?.structured_output?.schema?.properties) {
    vars.push({ name: 'structured_output', type: 'Object' })
  }
  return vars
}
