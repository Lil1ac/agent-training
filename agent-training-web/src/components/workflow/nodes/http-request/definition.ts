import * as meta from './meta'
import Config from './Config.vue'
import { defineNode } from '../shared/defineNode'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    const method = (data.method || 'GET').toUpperCase()
    const url = (data.url || '').toString().trim()
    const short = url.length > 30 ? url.slice(0, 30) + '…' : url
    return short ? [`${method} ${short}`] : [method]
  },
  sidebar: { category: 'tool-request', draggable: true }
})

