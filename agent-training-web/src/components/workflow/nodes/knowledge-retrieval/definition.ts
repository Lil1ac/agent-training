import * as meta from './meta'
import Config from './Config.vue'
import { defineNode, ensureArrayField } from '../shared/defineNode'
import { getDefaultRerankModel } from '@/config/defaultModel'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    const mode = data.retrieval_mode || 'multiple'
    const ids = data.dataset_ids ?? []
    const n = Array.isArray(ids) ? ids.length : 0
    const modeLabel = mode === 'multiple' ? '多路召回' : '单路'
    return [`${modeLabel}${n > 0 ? ` · ${n} 个知识库` : ''}`.trim()]
  },
  normalizeFormData(data) {
    ensureArrayField(data, 'query_variable_selector')
    ensureArrayField(data, 'query_attachment_selector')
    ensureArrayField(data, 'dataset_ids')
    if (!data.retrieval_mode) data.retrieval_mode = 'multiple'
    if (!data.multiple_retrieval_config) {
      const reranker = getDefaultRerankModel()
      data.multiple_retrieval_config = {
        top_k: 4,
        reranking_mode: 'reranking_model',
        reranking_model: reranker,
        reranking_enable: !!reranker.model
      }
    }
    if (!data.single_retrieval_config) {
      data.single_retrieval_config = {
        top_k: 3,
        score_threshold_enabled: false,
        score_threshold: 0.5
      }
    }
    return data
  },
  sidebar: { category: 'retrieval', draggable: true }
})

