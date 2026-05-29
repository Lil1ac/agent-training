import * as meta from './meta'
import Config from './Config.vue'
import { getToolDisplayLabel } from '../../tools'
import { defineNode } from '../shared/defineNode'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    const label =
      getToolDisplayLabel(data.provider_name ?? '', data.tool_name ?? '') ??
      data.tool_label ??
      data.tool_name ??
      data.name ??
      data.provider ??
      ''
    return typeof label === 'string' && label ? [label] : []
  },
  sidebar: { category: 'tool-request', draggable: true }
})

