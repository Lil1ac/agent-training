import { useModelCatalog } from '@/composables/useModelCatalog'
import { BAILIAN_LLM_PROVIDER, BAILIAN_MODEL_META } from './models/bailianModels'

export function getModelPersonality(provider?: string, model?: string): string {
  return provider === BAILIAN_LLM_PROVIDER && model ? BAILIAN_MODEL_META[model]?.personality ?? '' : ''
}

export function getDefaultRerankModel() {
  const selected = useModelCatalog('rerank').catalog?.defaultModel
  return { provider: selected?.provider ?? '', model: selected?.model ?? '' }
}

const DEFAULT_TEMPERATURE = 0.7

/** 模型 completion_params 的 DSL 类型（与 Dify 通义等一致） */
export interface CompletionParamsDSL {
  temperature?: number
  max_tokens?: number
  top_p?: number
  top_k?: number
  seed?: number
  repetition_penalty?: number
  enable_thinking?: boolean
  thinking_budget?: number
  [key: string]: number | boolean | undefined
}

/** 默认 completion_params，新建节点与弹窗默认值 */
export const DEFAULT_COMPLETION_PARAMS: CompletionParamsDSL = {
  temperature: DEFAULT_TEMPERATURE,
  max_tokens: 4096,
  top_p: 0.7,
  top_k: 50
}

// ─── 工厂方法 ─────────────────────────────────────────────────────────────

/** LLM 节点默认 model 对象 */
export function getDefaultLlmModel() {
  const selected = useModelCatalog('llm').catalog?.defaultModel
  return {
    name: selected?.model ?? '',
    provider: selected?.provider ?? '',
    mode: selected?.mode || 'chat',
    completion_params: { ...DEFAULT_COMPLETION_PARAMS }
  }
}

/** Agent 节点默认 model 值 */
export function getDefaultAgentModelValue() {
  const selected = getDefaultLlmModel()
  return {
    provider: selected.provider,
    model: selected.name,
    model_type: 'llm',
    mode: selected.mode,
    completion_params: selected.completion_params,
    type: 'model-selector'
  }
}
