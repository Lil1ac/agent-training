import * as meta from './meta'
import Config from './Config.vue'
import { defineNode } from '../shared/defineNode'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary: () => ['迭代'],
  normalizeFormData(data) {
    if (!Array.isArray(data.iterator_selector)) data.iterator_selector = ['', '']
    if (!Array.isArray(data.output_selector)) data.output_selector = ['', '']
    return data
  },
  sidebar: { category: 'loop', draggable: true }
})

