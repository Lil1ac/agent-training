import * as meta from './meta'
import Config from './Config.vue'
import { defineNode } from '../shared/defineNode'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    const vars = data.variables ?? []
    if (Array.isArray(vars) && vars.length > 0) {
      const names = vars.map((v: any) => (v.variable ?? v.label ?? '').toString().trim()).filter(Boolean)
      return names.length ? ['直接回复 · ' + names.join(', ')] : ['直接回复']
    }
    return ['直接回复']
  },
  normalizeFormData(data) {
    if (data.answer == null) data.answer = ''
    return data
  },
  sidebar: { category: 'answer', draggable: true }
})
