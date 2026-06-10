import type { Component } from 'vue'
import { Search } from '@element-plus/icons-vue'
import { DEFAULT_RERANK_MODEL } from '@/config/defaultModel'

export const type = 'knowledge-retrieval'
export const label = '知识检索'
export const icon: Component = Search
export const defaultData = () => ({
  title: '知识检索',
  type: 'knowledge-retrieval',
  query_variable_selector: [],
  query_attachment_selector: [],
  dataset_ids: [],
  retrieval_mode: 'multiple',
  multiple_retrieval_config: {
    top_k: 4,
    reranking_mode: 'reranking_model',
    reranking_model: { ...DEFAULT_RERANK_MODEL },
    reranking_enable: true
  }
})

const OUTPUT_VARS = [{ name: 'result', type: 'Array[Object]' }]
export function outputVariables(): { name: string; type: string }[] {
  return OUTPUT_VARS
}
