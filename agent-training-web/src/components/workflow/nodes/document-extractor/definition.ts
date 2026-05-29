import * as meta from './meta'
import Config from './Config.vue'
import { defineNode } from '../shared/defineNode'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary: () => ['文档解析'],
  normalizeFormData(data) {
    if (!Array.isArray(data.variable_selector) || data.variable_selector.length < 2) data.variable_selector = ['', '']
    if (data.is_array_file == null) data.is_array_file = false
    if (!data.extract_mode) data.extract_mode = 'text'
    if (!data.preview_mode) data.preview_mode = 'auto'
    return data
  },
  sidebar: { category: 'data', draggable: true }
})

