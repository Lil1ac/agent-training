import * as meta from './meta'
import Config from './Config.vue'
import { defineNode } from '../shared/defineNode'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    const raw = data.template ?? ''
    const str = typeof raw === 'string' ? raw.trim() : ''
    if (str.length <= 24) return [str || '点击编辑']
    return [str.slice(0, 24) + '…']
  },
  sidebar: { category: 'data', draggable: true }
})

