import type { Component } from 'vue'
import { Connection } from '@element-plus/icons-vue'

export const type = 'if-else'
export const label = '逻辑判断'
export const icon: Component = Connection
export const defaultData = () => ({
  title: '条件分支',
  type: 'if-else',
  logical_operator: 'and',
  conditions: [],
  cases: [
    { id: 'true', case_id: 'true', logical_operator: 'and', conditions: [] }
  ]
})

export function outputVariables(): { name: string; type: string }[] {
  return []
}
