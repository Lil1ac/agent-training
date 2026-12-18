import { completionForModel } from '@/config/modelParameters'
import * as meta from './meta'
import Config from './Config.vue'
import { getDefaultLlmModel, DEFAULT_COMPLETION_PARAMS } from '@/config/defaultModel'
import { randomUUID } from '@/utils/uuid'
import { defineNode } from '../shared/defineNode'

function normalizePromptItem(item: any): { role: string; text: string; id: string } {
  if (item && typeof item === 'object' && item.role != null) {
    return {
      role: String(item.role),
      text: item.text != null ? String(item.text) : '',
      id: item.id && typeof item.id === 'string' ? item.id : randomUUID()
    }
  }
  return { role: 'system', text: '', id: randomUUID() }
}

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    const model = data.model
    const modelLabel = typeof model === 'string' ? model : model?.name
    return modelLabel ? [modelLabel] : []
  },
  normalizeFormData(data) {
    if (!data.model) data.model = getDefaultLlmModel()
    if (!data.model.completion_params) {
      data.model.completion_params = completionForModel(data.model.provider, data.model.name, DEFAULT_COMPLETION_PARAMS)
    }
    if (!data.context) data.context = { enabled: false, variable_selector: [] }
    if (!Array.isArray(data.context.variable_selector)) data.context.variable_selector = []
    const promptTemplate = data.prompt_template
    data.prompt_template = promptTemplate.map(normalizePromptItem)
    return data
  },
  sidebar: { category: 'llm', draggable: true }
})
