import * as meta from './meta'
import Config from './Config.vue'
import { getDefaultLlmModel, DEFAULT_COMPLETION_PARAMS } from '@/config/defaultModel'
import { defineNode, ensureArrayField } from '../shared/defineNode'
import { normalizeDifyData } from './dsl'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    const params = data.parameters ?? []
    if (!Array.isArray(params) || params.length === 0) return []
    const names = params.map((p: any) => (p.name ?? '').toString().trim()).filter(Boolean)
    return names.length ? [names.join(', ')] : []
  },
  normalizeFormData(data) {
    if (!data.model) data.model = getDefaultLlmModel()
    if (!data.model.name) data.model.name = data.model.name || getDefaultLlmModel().name
    if (!data.model.completion_params) data.model.completion_params = { ...DEFAULT_COMPLETION_PARAMS }
    ensureArrayField(data, 'query')
    ensureArrayField(data, 'parameters')
    if (data.instruction == null) data.instruction = ''
    if (!data.reasoning_mode) data.reasoning_mode = 'function_call'
    return data
  },
  normalizeDifyData,
  sidebar: { category: 'data', draggable: true }
})

