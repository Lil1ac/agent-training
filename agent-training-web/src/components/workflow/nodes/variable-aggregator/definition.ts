import * as meta from './meta'
import Config from './Config.vue'
import { defineNode } from '../shared/defineNode'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    const outType = data.output_type || 'string'
    const vars = data.variables ?? []
    const n = Array.isArray(vars) ? vars.length : 0
    return [`${outType} · ${n} 项`]
  },
  sidebar: { category: 'data', draggable: true }
})

