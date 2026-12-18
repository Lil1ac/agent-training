import * as meta from './meta'
import Config from './Config.vue'
import { defineNode } from '../shared/defineNode'

const methods: Record<string, string> = {
  full_text_search: '全文检索', semantic_search: '语义检索', hybrid_search: '混合检索'
}

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    if (!data.dataset_id) return ['未选择资料集']
    const config = data.retrieval
    return [methods[config.search_method] + ' · Top ' + config.top_k]
  },
  sidebar: { category: 'retrieval', draggable: true }
})
