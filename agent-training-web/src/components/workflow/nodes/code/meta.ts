import type { Component } from 'vue'
import { Monitor } from '@element-plus/icons-vue'
import { toDisplayValueType } from '../shared/valueTypes'

export const type = 'code'
export const label = '代码执行'
export const icon: Component = Monitor
export const defaultData = () => ({
  title: '代码执行',
  type: 'code',
  code: '',
  code_language: 'python3',
  variables: [],
  outputs: {}
})

export function outputVariables(data: Record<string, any>): { name: string; type: string }[] {
  const out = data?.outputs
  if (out && typeof out === 'object' && !Array.isArray(out)) {
    return Object.entries(out).map(([name, val]: [string, any]) => ({
      name,
      type: toDisplayValueType((val && val.type) || 'string')
    }))
  }
  return []
}
