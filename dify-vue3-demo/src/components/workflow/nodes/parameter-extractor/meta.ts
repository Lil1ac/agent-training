import type { Component } from 'vue'
import { Document } from '@element-plus/icons-vue'
import { getDefaultLlmModel } from '@/config/defaultModel'

export const type = 'parameter-extractor'
export const label = '参数提取'
export const icon: Component = Document
export const defaultData = () => ({
  title: '参数提取',
  type: 'parameter-extractor',
  model: getDefaultLlmModel(),
  query: [],
  parameters: [],
  instruction: '',
  reasoning_mode: 'function_call'
})

const OUTPUT_VARS = [{ name: 'result', type: 'Object' }]
export function outputVariables(): { name: string; type: string }[] {
  return OUTPUT_VARS
}
