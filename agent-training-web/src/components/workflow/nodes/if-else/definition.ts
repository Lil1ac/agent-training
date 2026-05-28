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
    const cases = data.cases
    if (!Array.isArray(cases) || cases.length === 0) return [{ id: 'true', label: 'IF' }, { id: 'false', label: 'ELSE' }]
    const list = cases.map((c: { case_id?: string }, idx: number) => ({
      id: idx === 0 ? 'true' : (c.case_id || 'true'),
      label: idx === 0 ? 'IF' : `ELIF ${idx}`
    }))
    list.push({ id: 'false', label: 'ELSE' })
    return list.sort((a, b) => {
      if (a.id === 'true') return -1
      if (b.id === 'true') return 1
      if (a.id === 'false') return 1
      if (b.id === 'false') return -1
      return 0
    })
  },
  sidebar: { category: 'branch', draggable: true }
})

