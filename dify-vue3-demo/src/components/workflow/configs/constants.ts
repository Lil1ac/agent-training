import { DEFAULT_LLM_MODEL_NAME } from '@/config/defaultModel'

// 模型元数据：每个模型对应自己的配置项，不同模型参数可不同
export const MODEL_META: Record<string, { label: string; params: string[] }> = {
  [DEFAULT_LLM_MODEL_NAME]: { label: `${DEFAULT_LLM_MODEL_NAME} CHAT`, params: ['temperature'] }
  // 扩展示例: 'gpt-4': { label: 'GPT-4', params: ['temperature', 'top_p', 'max_tokens'] }
}
