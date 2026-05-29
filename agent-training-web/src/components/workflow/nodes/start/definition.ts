import * as meta from './meta'
import Config from './Config.vue'
import { defineNode, ensureArrayField } from '../shared/defineNode'

function normalizeStartVariableType(raw: unknown): string {
  const type = String(raw ?? 'text-input').toLowerCase()
  if (type === 'file[]' || type === 'files') return 'file-list'
  if (type === 'json' || type === 'object') return 'json_object'
  return type
}

function isStartSystemVariableName(raw: unknown): boolean {
  const name = String(raw ?? '').trim().toLowerCase()
  return name === 'query' || name === 'files' || name === 'input' || name === 'sys.query' || name === 'sys.files'
}

function startVariableTypeTags(vars: any[]): string[] {
  const types = new Set(vars.map((v: any) => normalizeStartVariableType(v?.type)))
  const tags: string[] = []
  if (types.has('file') || types.has('file-list')) tags.push('文件')
  if (types.has('json_object')) tags.push('JSON')
  if (types.has('select')) tags.push('选择')
  if (types.has('number') || types.has('checkbox')) tags.push('数字/布尔')
  return tags
}

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data, context) {
    const vars = Array.isArray(data.variables) ? data.variables : []
    const displayVars = context.nodeId === 'sys'
      ? vars.filter((v: any) => !isStartSystemVariableName(v?.variable ?? v?.label))
      : vars
    if (context.nodeId === 'sys') {
      const lines = ['对话输入']
      if (displayVars.length > 0) lines.push(`+ ${displayVars.length} 个自定义输入`)
      return lines
    }
    if (displayVars.length === 0) return ['无需额外输入']
    const requiredCount = displayVars.filter((v: any) => v?.required === true).length
    const tags = startVariableTypeTags(displayVars)
    const first = `${displayVars.length} 个输入${requiredCount > 0 ? ` · ${requiredCount} 必填` : ''}`
    return tags.length ? [first, tags.join(' · ')] : [first]
  },
  normalizeFormData(data) {
    ensureArrayField(data, 'variables')
    return data
  },
  sidebar: { category: 'start-end', draggable: true }
})

