import * as meta from './meta'
import Config from './Config.vue'
import { defineNode } from '../shared/defineNode'
import { normalizeDifyData } from './dsl'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    const lang = data.code_language || 'python3'
    const out = data.outputs
    const keys = out && typeof out === 'object' && !Array.isArray(out) ? Object.keys(out) : []
    return keys.length ? [`${lang} · ${keys.join(', ')}`] : [lang]
  },
  normalizeDifyData,
  sidebar: { category: 'data', draggable: true }
})

