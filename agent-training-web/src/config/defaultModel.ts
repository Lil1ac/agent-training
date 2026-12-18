import { completionForModel, PLATFORM_OUTPUT_LIMIT } from './modelParameters'
import { useModelCatalog } from '@/composables/useModelCatalog'
const DEFAULT_TEMPERATURE = 0.7

/** 平台模型节点可配置的采样参数。 */
export interface CompletionParamsDSL {
  temperature?: number
  max_tokens?: number
  top_p?: number
  top_k?: number
  seed?: number
  repetition_penalty?: number
  [key: string]: number | boolean | undefined
}

/** 默认 completion_params，新建节点与弹窗默认值 */
export const DEFAULT_COMPLETION_PARAMS: CompletionParamsDSL = {
  temperature: DEFAULT_TEMPERATURE,
  max_tokens: PLATFORM_OUTPUT_LIMIT,
  top_p: 0.7,
}

/** LLM 节点默认 model 对象 */
export function getDefaultLlmModel() {
  const selected = useModelCatalog('llm').catalog?.defaultModel
  return {
    name: selected?.model ?? '',
    provider: selected?.provider ?? '',
    mode: selected?.mode || 'chat',
    completion_params: completionForModel(selected?.provider, selected?.model, DEFAULT_COMPLETION_PARAMS)
  }
}
