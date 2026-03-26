import type { Component } from 'vue'
import { ChatDotRound } from '@element-plus/icons-vue'
import { getDefaultLlmModel } from '@/config/defaultModel'
import { randomUUID } from '@/utils/uuid'

export const type = 'llm'
export const label = '大模型'
export const icon: Component = ChatDotRound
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

const OUTPUT_VARS = [{ name: 'text', type: 'String' }]
export function outputVariables(): { name: string; type: string }[] {
  return OUTPUT_VARS
}
