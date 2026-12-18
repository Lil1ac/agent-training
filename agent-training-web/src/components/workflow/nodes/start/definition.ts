import * as meta from './meta'
import Config from './Config.vue'
import { defineNode, ensureArrayField } from '../shared/defineNode'

function startVariableTypeTags(vars: any[]): string[] {
  const types = new Set(vars.map((v: any) => v.type))
  const tags: string[] = []
  if (types.has('file')) tags.push('文件')
  if (types.has('select')) tags.push('选择')
  if (types.has('number') || types.has('checkbox')) tags.push('数字/布尔')
  return tags
}

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data, context) {
    const displayVars = data.variables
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
