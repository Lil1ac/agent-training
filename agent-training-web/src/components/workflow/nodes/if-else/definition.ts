import { branchHandles } from '@/utils/workflowGraphSpec'
import * as meta from './meta'
import Config from './Config.vue'
import { defineNode } from '../shared/defineNode'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    const cases = data.cases
    if (!Array.isArray(cases) || cases.length === 0) return ['IF —', 'ELSE']
    const lines: string[] = []
    cases.forEach((c: { conditions?: Array<{ variable_selector?: string[]; comparison_operator?: string; value?: string }> }, idx: number) => {
      const tag = idx === 0 ? 'IF' : `ELIF ${idx}`
      const conds = c.conditions || []
      const text = conds.length
        ? conds.map(cond => {
            const varName = Array.isArray(cond.variable_selector) && cond.variable_selector.length >= 2
              ? String(cond.variable_selector[1]).trim() || '?'
              : '?'
            const op = cond.comparison_operator || 'is'
            const val = (cond.value ?? '').toString().trim()
            return val ? `${varName} ${op} ${val}` : `${varName} ${op}`
          }).join(', ')
        : '—'
      lines.push(`${tag} ${text}`.trim())
    })
    lines.push('ELSE')
    return lines
  },
  sourceHandles(data) {
    return branchHandles(data.cases)
  },
  sidebar: { category: 'branch', draggable: true }
})
