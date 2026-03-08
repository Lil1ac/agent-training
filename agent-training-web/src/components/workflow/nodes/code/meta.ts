import type { Component } from 'vue'
import { Odometer } from '@element-plus/icons-vue'

export const type = 'code'
export const label = '代码执行'
export const icon: Component = Odometer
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
      type: (val && val.type) || 'Any'
    }))
  }
  return []
}
