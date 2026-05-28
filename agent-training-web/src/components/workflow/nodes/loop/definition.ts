import * as meta from './meta'
import Config from './Config.vue'
import { defineNode, ensureArrayField } from '../shared/defineNode'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    const vars = data.loop_variables ?? []
    if (!Array.isArray(vars) || vars.length === 0) return []
    const labels = vars.map((v: any) => (v.label ?? '').toString().trim()).filter(Boolean)
    return labels.length ? [labels.join(', ')] : []
  },
  normalizeFormData(data) {
    ensureArrayField(data, 'loop_variables')
    if (data.loop_count == null) data.loop_count = 10
    ensureArrayField(data, 'break_conditions')
    if (!data.logical_operator) data.logical_operator = 'and'
    if (!data.error_handle_mode) data.error_handle_mode = 'terminated'
    if (data.start_node_id == null) data.start_node_id = ''
    return data
  },
  sidebar: { category: 'loop', draggable: true }
})

