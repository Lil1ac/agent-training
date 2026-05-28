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
  normalizeFormData(data, context) {
    const defaultLlm = getDefaultLlmModel()
    if (!data.model) data.model = { ...defaultLlm }
    if (!data.model.name) data.model.name = defaultLlm.name
    if (!data.model.completion_params) data.model.completion_params = { ...DEFAULT_COMPLETION_PARAMS }
    if (context.isChatWorkflow && !data.model.mode) data.model.mode = 'chat'
    if (!data.context) data.context = { enabled: false, variable_selector: [] }
    if (!Array.isArray(data.context.variable_selector)) data.context.variable_selector = []
    if (context.isChatWorkflow) {
      if (!data.memory) {
        data.memory = {
          window: { size: 50, enabled: false },
          role_prefix: { user: '', assistant: '' },
          query_prompt_template: '{{#sys.query#}}\n\n{{#sys.files#}}'
        }
      }
      if (!data.memory.window) data.memory.window = { size: 50, enabled: false }
      if (!data.memory.role_prefix) data.memory.role_prefix = { user: '', assistant: '' }
      if (data.memory.query_prompt_template === undefined) data.memory.query_prompt_template = '{{#sys.query#}}\n\n{{#sys.files#}}'
    }
    const promptTemplate = data.prompt_template
    data.prompt_template = Array.isArray(promptTemplate)
      ? promptTemplate.map(normalizePromptItem)
      : promptTemplate != null && typeof promptTemplate === 'object' && promptTemplate.role != null
        ? [normalizePromptItem(promptTemplate)]
        : [{ role: 'system', text: '', id: randomUUID() }]
    return data
  },
  sidebar: { category: 'llm', draggable: true }
})

