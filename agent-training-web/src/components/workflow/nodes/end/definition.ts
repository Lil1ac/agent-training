import * as meta from './meta'
import Config from './Config.vue'
import { defineNode, ensureArrayField } from '../shared/defineNode'
import { normalizeDifyData } from './dsl'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    const outs = data.outputs
    if (!Array.isArray(outs) || outs.length === 0) return []
    const names = outs.map((o: any) => (o.variable ?? o.value_variable ?? o).toString?.() ?? String(o)).filter(Boolean)
    return names.length ? [names.join(', ')] : []
  },
  normalizeFormData(data) {
    ensureArrayField(data, 'outputs')
    data.outputs.forEach((o: any) => {
      if (!o.value_selector) o.value_selector = ['', '']
    })
    return data
  },
  normalizeDifyData,
  sidebar: { category: 'start-end', draggable: true }
})

