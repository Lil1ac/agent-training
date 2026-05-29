import * as meta from './meta'
import Config from './Config.vue'
import { getDefaultLlmModel, DEFAULT_COMPLETION_PARAMS } from '@/config/defaultModel'
import { defineNode, ensureArrayField } from '../shared/defineNode'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    const classes = data.classes
    if (!Array.isArray(classes)) return []
    return classes.map((c: { name?: string }) => (c.name || '').trim() || '—')
  },
  sourceHandles(data) {
    const classes = data.classes
    if (!Array.isArray(classes) || classes.length === 0) return []
    return classes.map((c: { id?: string; name?: string }) => ({
      id: c.id || '',
      label: (c.name || '').trim() || '—'
    })).filter((h: { id: string }) => h.id)
  },
  normalizeFormData(data) {
    if (!data.model) data.model = getDefaultLlmModel()
    if (!data.model.name) data.model.name = data.model.name || getDefaultLlmModel().name
    if (!data.model.completion_params) data.model.completion_params = { ...DEFAULT_COMPLETION_PARAMS }
    ensureArrayField(data, 'query_variable_selector')
    ensureArrayField(data, 'classes')
    if (data.instruction == null) data.instruction = ''
    return data
  },
  sidebar: { category: 'branch', draggable: true }
})

