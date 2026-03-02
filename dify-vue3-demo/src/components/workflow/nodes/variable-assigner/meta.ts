import type { Component } from 'vue'
import { Setting } from '@element-plus/icons-vue'

export const type = 'variable-assigner'
export const label = '变量赋值器'
export const icon: Component = Setting

export const defaultData = () => ({
  version: '2',
  title: '变量赋值器',
  type: 'variable-assigner',
  items: [
    {
      variable_selector: ['conversation', ''],
      write_mode: 'over-write',
      input_type: 'constant',
      value: '',
      operation: 'set'
    }
  ]
})

const OUTPUT_VARS = [{ name: 'result', type: 'Any' }]
export function outputVariables(): { name: string; type: string }[] {
  return OUTPUT_VARS
}
