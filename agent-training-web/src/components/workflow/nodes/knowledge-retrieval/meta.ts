import type { Component } from 'vue'
import { Document } from '@element-plus/icons-vue'

export const type = 'knowledge-retrieval'
export const label = '知识检索'
export const icon: Component = Document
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
    reranking_model: {
      provider: 'langgenius/muxi/muxi',
      model: 'Qwen3-Reranker-8B'
    },
    reranking_enable: true
  }
})

const OUTPUT_VARS = [{ name: 'result', type: 'Array' }]
export function outputVariables(): { name: string; type: string }[] {
  return OUTPUT_VARS
}
