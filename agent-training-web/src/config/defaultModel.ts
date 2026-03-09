/**
 * 模型配置统一入口：可选模型列表、默认模型、默认参数、工厂方法。
 * 修改默认模型或增删模型时只改本文件即可。
 */

// ─── 默认模型与可选列表 ─────────────────────────────────────────────────────

/** 默认 LLM 模型名称（与 MODEL_META 中某键一致），新建节点与未选模型时使用 */
export const DEFAULT_LLM_MODEL_NAME = 'qwen3-max-2026-01-23'

/** 模型元数据：下拉选项与「模型性格」文案，键为模型 id */
export const MODEL_META: Record<string, { label: string; personality?: string }> = {
  [DEFAULT_LLM_MODEL_NAME]: {
    label: `${DEFAULT_LLM_MODEL_NAME} CHAT`,
    personality: '适合通用对话与文本生成，平衡速度与效果，适合实训与快速验证想法。'
  },
  'qwen3.5-plus': {
    label: 'qwen3.5-plus',
    personality: '通义千问 3.5 Plus，能力与效率平衡，适合日常对话与中等复杂度任务。'
  },
  'qwen3-8b': {
    label: 'qwen3-8b',
    personality: '通义千问 3 轻量版，适合本地/轻量场景与常规对话。'
  }
}

/** 重排模型元数据，键为 provider__model，供知识检索节点等使用 */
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
}

// ─── 默认提供商与参数 ─────────────────────────────────────────────────────

/** 默认模型提供商（Dify provider 路径） */
export const DEFAULT_LLM_PROVIDER = 'langgenius/tongyi/tongyi'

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
  max_tokens: 8192,
  top_p: 0.8,
  top_k: 0,
  seed: 1234,
  repetition_penalty: 1.1,
  enable_thinking: true,
  thinking_budget: 512
}

// ─── 工厂方法 ─────────────────────────────────────────────────────────────

/** LLM 节点默认 model 对象 */
export function getDefaultLlmModel() {
  return {
    name: DEFAULT_LLM_MODEL_NAME,
    provider: DEFAULT_LLM_PROVIDER,
    mode: 'chat' as const,
    completion_params: { ...DEFAULT_COMPLETION_PARAMS }
  }
}

/** Agent 节点默认 model 值 */
export function getDefaultAgentModelValue() {
  return {
    provider: DEFAULT_LLM_PROVIDER,
    model: DEFAULT_LLM_MODEL_NAME,
    model_type: 'llm',
    mode: 'chat',
    completion_params: { ...DEFAULT_COMPLETION_PARAMS },
    type: 'model-selector'
  }
}
