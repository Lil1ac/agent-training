import * as meta from './meta'
import Config from './Config.vue'
import { defineNode } from '../shared/defineNode'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    if (!data.loop_id) return []
    const items = data.items ?? data.variables ?? []
    if (!Array.isArray(items) || items.length === 0) return []
    return items.slice(0, 6).map((item: any) => {
      const varName = Array.isArray(item.variable_selector) && item.variable_selector[1] != null
        ? String(item.variable_selector[1]).trim()
        : (item.variable ?? '—')
      const op = item.operation === 'add' ? '+=' : (item.write_mode === 'over-write' ? '覆盖' : (item.operation || '='))
      const val = (item.value ?? '').toString().trim()
      return `∞循环/${varName} ${op}${val ? ` ${val}` : ''}`
    })
  },
  normalizeFormData(data) {
    if (!Array.isArray(data.items)) {
      data.items = Array.isArray(data.variables) && data.variables.length > 0
        ? data.variables.map((v: any) => ({
            variable_selector: Array.isArray(v?.variable_selector) && v.variable_selector.length >= 2
              ? [String(v.variable_selector[0]), String(v.variable_selector[1])]
              : ['conversation', ''],
            write_mode: v?.write_mode ?? 'over-write',
            input_type: v?.input_type ?? 'constant',
            value: v?.value ?? '',
            operation: v?.operation ?? 'set'
          }))
        : [{
            variable_selector: ['conversation', ''],
            write_mode: 'over-write',
            input_type: 'constant',
            value: '',
            operation: 'set'
          }]
    }
    if (data.version !== '2') data.version = '2'
    return data
  },
  sidebar: { category: 'data', draggable: true }
})

