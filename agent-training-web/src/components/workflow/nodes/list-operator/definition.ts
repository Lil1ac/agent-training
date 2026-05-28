import * as meta from './meta'
import Config from './Config.vue'
import { defineNode, ensureArrayField } from '../shared/defineNode'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    return [String(data.operation || 'get')]
  },
  normalizeFormData(data) {
    ensureArrayField(data, 'list')
    if (!data.operation) data.operation = 'get'
    if (data.index == null) data.index = 0
    return data
  },
  sidebar: { category: 'data', draggable: true }
})

