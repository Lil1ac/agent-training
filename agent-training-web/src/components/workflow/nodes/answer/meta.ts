import type { Component } from 'vue'
import { ChatLineSquare } from '@element-plus/icons-vue'

export const type = 'answer'
export const label = '直接回复'
export const icon: Component = ChatLineSquare
export const defaultData = () => ({
  type: 'answer',
  title: '直接回复',
  variables: [],
  answer: ''
})

/** 直接回复节点输出：根据 variables 配置返回（与 Dify 一致） */
export function outputVariables(data: Record<string, any>): { name: string; type: string }[] {
  const vars = data?.variables
  if (!Array.isArray(vars) || vars.length === 0) return []
  return vars.map((v: { variable?: string; label?: string }) => ({
    name: String(v?.variable ?? v?.label ?? '').trim() || '—',
    type: 'String'
  })).filter((x: { name: string }) => x.name && x.name !== '—')
}
