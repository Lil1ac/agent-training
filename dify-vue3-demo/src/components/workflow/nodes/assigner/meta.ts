import type { Component } from 'vue'
import { Setting } from '@element-plus/icons-vue'

export const type = 'assigner'
export const label = '变量赋值'
export const icon: Component = Setting

/** 单条赋值项，与 Dify DSL 一致 */
export interface AssignerItem {
  variable_selector: [string, string]
  write_mode: string
  input_type: string
  value: string
  operation: string
}

const defaultItem = (): AssignerItem => ({
  variable_selector: ['conversation', ''],
  write_mode: 'over-write',
  input_type: 'constant',
  value: '',
  operation: 'set'
})

export const defaultData = () => ({
  version: '2',
  title: '变量赋值',
  type: 'assigner',
  items: [defaultItem()]
})

const OUTPUT_VARS = [{ name: 'result', type: 'Any' }]
export function outputVariables(): { name: string; type: string }[] {
  return OUTPUT_VARS
}
