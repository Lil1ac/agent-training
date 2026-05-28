import * as meta from './meta'
import Config from './Config.vue'
import { defineNode } from '../shared/defineNode'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    const lang = data.code_language || 'python3'
    const out = data.outputs
    const keys = out && typeof out === 'object' && !Array.isArray(out) ? Object.keys(out) : []
    return keys.length ? [`${lang} · ${keys.join(', ')}`] : [lang]
  },
  sidebar: { category: 'data', draggable: true }
})

