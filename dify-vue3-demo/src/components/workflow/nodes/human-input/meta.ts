import type { Component } from 'vue'
import { ChatDotRound } from '@element-plus/icons-vue'

export const type = 'human-input'
export const label = '人工输入'
export const icon: Component = ChatDotRound
export const defaultData = () => ({
  title: '人工输入',
  type: 'human-input',
  variables: [],
  timeout: 3600
})

const OUTPUT_VARS = [{ name: 'result', type: 'Any' }]
export function outputVariables(): { name: string; type: string }[] {
  return OUTPUT_VARS
}
