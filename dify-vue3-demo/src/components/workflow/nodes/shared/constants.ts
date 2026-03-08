import { DEFAULT_LLM_MODEL_NAME } from '@/config/defaultModel'

// 模型元数据：每个模型对应自己的配置项，不同模型参数可不同；personality 用于「模型性格卡片」引导非专业学生
export const MODEL_META: Record<string, { label: string; params: string[]; personality?: string }> = {
  [DEFAULT_LLM_MODEL_NAME]: {
    label: `${DEFAULT_LLM_MODEL_NAME} CHAT`,
    params: ['temperature'],
    personality: '适合通用对话与文本生成，平衡速度与效果，适合实训与快速验证想法。'
  }
  // 扩展示例: 'gpt-4': { label: 'GPT-4', params: ['temperature'], personality: '适合复杂推理与长文本理解。' }
}

/** 重排模型元数据，键为复合 id（provider__model），供知识检索节点与 LLM 一致的下拉选择 */
export const RERANK_MODEL_META: Record<
  string,
  { label: string; provider: string; model: string; params?: string[] }
> = {
  'langgenius/tongyi/tongyi__gte-rerank': {
    label: '通义 GTE-Rerank',
    provider: 'langgenius/tongyi/tongyi',
    model: 'gte-rerank',
    params: []
  }
  // 扩展更多重排模型时可在此追加，键格式保持 provider__model
}
