import * as meta from './meta'
import Config from './Config.vue'
import { getDefaultAgentModelValue, DEFAULT_COMPLETION_PARAMS } from '@/config/defaultModel'
import { getToolDisplayLabel } from '../../tools'
import { defineNode } from '../shared/defineNode'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    const ap = data.agent_parameters || {}
    const toolsVal = ap.tools?.value ?? data.tools ?? []
    const toolsList = Array.isArray(toolsVal) ? toolsVal : []
    return toolsList.map((tool: any, idx: number) =>
      getToolDisplayLabel(tool?.provider_name ?? '', tool?.tool_name ?? '') ||
      tool?.tool_label ||
      tool?.tool_name ||
      `工具 ${idx + 1}`
    )
  },
  normalizeFormData(data) {
    if (!data.agent_parameters) data.agent_parameters = {}
    if (!data.agent_parameters.instruction) data.agent_parameters.instruction = { type: 'constant', value: '' }
    if (!data.agent_parameters.query) data.agent_parameters.query = { type: 'constant', value: '' }
    if (!data.agent_parameters.tools) data.agent_parameters.tools = { type: 'constant', value: [] }
    if (data.agent_parameters.max_iterations?.value == null) data.agent_parameters.max_iterations = { type: 'constant', value: 3 }
    let model = data.agent_parameters.model
    if (!model || typeof model.value !== 'object') {
      model = { type: 'constant', value: getDefaultAgentModelValue() }
      data.agent_parameters.model = model
    }
    if (!model.value.completion_params) model.value.completion_params = { ...DEFAULT_COMPLETION_PARAMS }
    return data
  },
  sidebar: { category: 'llm', draggable: true }
})

