import type { Component } from 'vue'
import { Odometer } from '@element-plus/icons-vue'

export const type = 'list-operator'
export const label = '列表操作'
export const icon: Component = Odometer
export const defaultData = () => ({
  title: '列表操作',
  type: 'list-operator',
  list: [],
  operation: 'get',
  index: 0
})

const OUTPUT_VARS = [{ name: 'result', type: 'Any' }]
export function outputVariables(): { name: string; type: string }[] {
  return OUTPUT_VARS
}
