import * as meta from './meta'
import Config from './Config.vue'
import { defineNode, ensureArrayField } from '../shared/defineNode'
import { DEFAULT_RERANK_MODEL } from '@/config/defaultModel'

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
      data.multiple_retrieval_config = {
        top_k: 4,
        reranking_mode: 'reranking_model',
        reranking_model: { ...DEFAULT_RERANK_MODEL },
        reranking_enable: true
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

