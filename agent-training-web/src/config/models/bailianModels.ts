/**
 * 百炼 / 通义模型清单。
 * 来源：本地 Dify 插件卷 langgenius/tongyi-0.2.0 的 predefined models。
 */

export const BAILIAN_LLM_PROVIDER = 'langgenius/tongyi/tongyi'
export const BAILIAN_DEFAULT_LLM_MODEL_NAME = 'qwen3-32b'
export const BAILIAN_DEFAULT_RERANK_MODEL_NAME = 'qwen3-rerank'

export const BAILIAN_MODEL_META: Record<string, { label: string; personality?: string }> = {
  'deepseek-r1-distill-qwen-14B': { label: 'deepseek-r1-distill-qwen-14B' },
  'deepseek-r1-distill-qwen-32B': { label: 'deepseek-r1-distill-qwen-32B' },
  'deepseek-r1': { label: 'deepseek-r1' },
  'deepseek-v3.1': { label: 'deepseek-v3.1' },
  'deepseek-v3.2-exp': { label: 'deepseek-v3.2-exp' },
  'deepseek-v3.2': { label: 'deepseek-v3.2' },
  'deepseek-v3': { label: 'deepseek-v3' },
  'deepseek-v4-flash': { label: 'deepseek-v4-flash' },
  'deepseek-v4-pro': { label: 'deepseek-v4-pro' },
  'farui-plus': { label: 'farui-plus' },
  'glm-4.7': { label: 'glm-4.7' },
  'glm-5.1': { label: 'glm-5.1' },
  'glm-5': { label: 'glm-5' },
  'kimi-k2-thinking': { label: 'kimi-k2-thinking' },
  'kimi-k2.5': { label: 'kimi-k2.5' },
  'MiniMax-M2.5': { label: 'MiniMax-M2.5' },
  'Moonshot-Kimi-K2-Instruct': { label: 'Moonshot-Kimi-K2-Instruct' },
  'qvq-max': { label: 'qvq-max' },
  'qwen-coder-turbo': { label: 'qwen-coder-turbo' },
  'qwen-flash-2025-07-28': { label: 'qwen-flash-2025-07-28' },
  'qwen-flash': { label: 'qwen-flash' },
  'qwen-long': { label: 'qwen-long' },
  'qwen-math-plus-0816': { label: 'qwen-math-plus-0816' },
  'qwen-math-plus-0919': { label: 'qwen-math-plus-0919' },
  'qwen-math-plus-latest': { label: 'qwen-math-plus-latest' },
  'qwen-math-plus': { label: 'qwen-math-plus' },
  'qwen-math-turbo': { label: 'qwen-math-turbo' },
  'qwen-max-0403': { label: 'qwen-max-0403' },
  'qwen-max-longcontext': { label: 'qwen-max-longcontext' },
  'qwen-max': { label: 'qwen-max' },
  'qwen-mt-plus': { label: 'qwen-mt-plus' },
  'qwen-mt-turbo': { label: 'qwen-mt-turbo' },
  'qwen-plus-0112': { label: 'qwen-plus-0112' },
  'qwen-plus-0125': { label: 'qwen-plus-0125' },
  'qwen-plus-0723': { label: 'qwen-plus-0723' },
  'qwen-plus-0806': { label: 'qwen-plus-0806' },
  'qwen-plus-0919': { label: 'qwen-plus-0919' },
  'qwen-plus-1125': { label: 'qwen-plus-1125' },
  'qwen-plus-1127': { label: 'qwen-plus-1127' },
  'qwen-plus-1220': { label: 'qwen-plus-1220' },
  'qwen-plus-2025-04-28': { label: 'qwen-plus-2025-04-28' },
  'qwen-plus-2025-07-28': { label: 'qwen-plus-2025-07-28' },
  'qwen-plus-chat': { label: 'qwen-plus-chat' },
  'qwen-plus-latest': { label: 'qwen-plus-latest' },
  'qwen-plus': { label: 'qwen-plus' },
  'qwen-turbo-0624': { label: 'qwen-turbo-0624' },
  'qwen-turbo-0919': { label: 'qwen-turbo-0919' },
  'qwen-turbo-chat': { label: 'qwen-turbo-chat' },
  'qwen-turbo': { label: 'qwen-turbo' },
  'qwen-vl-max-0809': { label: 'qwen-vl-max-0809' },
  'qwen-vl-max': { label: 'qwen-vl-max' },
  'qwen-vl-plus-0809': { label: 'qwen-vl-plus-0809' },
  'qwen-vl-plus': { label: 'qwen-vl-plus' },
  'qwen3-14b': { label: 'qwen3-14b' },
  'qwen3-235b-a22b-instruct-2507': { label: 'qwen3-235b-a22b-instruct-2507' },
  'qwen3-235b-a22b-thinking-2507': { label: 'qwen3-235b-a22b-thinking-2507' },
  'qwen3-235b-a22b': { label: 'qwen3-235b-a22b' },
  'qwen3-30b-a3b-instruct-2507': { label: 'qwen3-30b-a3b-instruct-2507' },
  'qwen3-30b-a3b': { label: 'qwen3-30b-a3b' },
  [BAILIAN_DEFAULT_LLM_MODEL_NAME]: {
    label: 'qwen3-32b',
    personality: 'Qwen3 32B 通用大模型，支持工具调用与流式 Function Call。平衡速度与效果，适合实训与快速验证。'
  },
  'qwen3-8b': { label: 'qwen3-8b' },
  'qwen3-coder-30b-a3b-instruct': { label: 'qwen3-coder-30b-a3b-instruct' },
  'qwen3-coder-480b-a35b-instruct': { label: 'qwen3-coder-480b-a35b-instruct' },
  'qwen3-coder-plus-2025-09-23': { label: 'qwen3-coder-plus-2025-09-23' },
  'qwen3-coder-plus': { label: 'qwen3-coder-plus' },
  'qwen3-max-2025-09-23': { label: 'qwen3-max-2025-09-23' },
  'qwen3-max-2026-01-23': { label: 'qwen3-max-2026-01-23' },
  'qwen3-max-preview': { label: 'qwen3-max-preview' },
  'qwen3-max': { label: 'qwen3-max' },
  'qwen3-next-80b-a3b-instruct': { label: 'qwen3-next-80b-a3b-instruct' },
  'qwen3-next-80b-a3b-thinking': { label: 'qwen3-next-80b-a3b-thinking' },
  'qwen3-omni-flash-2025-12-01': { label: 'qwen3-omni-flash-2025-12-01' },
  'qwen3-vl-235b-a22b-instruct': { label: 'qwen3-vl-235b-a22b-instruct' },
  'qwen3-vl-235b-a22b-thinking': { label: 'qwen3-vl-235b-a22b-thinking' },
  'qwen3-vl-30b-a3b-instruct': { label: 'qwen3-vl-30b-a3b-instruct' },
  'qwen3-vl-30b-a3b-thinking': { label: 'qwen3-vl-30b-a3b-thinking' },
  'qwen3-vl-flash': { label: 'qwen3-vl-flash' },
  'qwen3-vl-plus-2025-09-23': { label: 'qwen3-vl-plus-2025-09-23' },
  'qwen3-vl-plus': { label: 'qwen3-vl-plus' },
  'qwen3.5-flash-2026-02-23': { label: 'qwen3.5-flash-2026-02-23' },
  'qwen3.5-flash': { label: 'qwen3.5-flash' },
  'qwen3.5-plus-2026-02-15': { label: 'qwen3.5-plus-2026-02-15' },
  'qwen3.5-plus': { label: 'qwen3.5-plus' },
  'qwen3.6-flash-2026-04-16': { label: 'qwen3.6-flash-2026-04-16' },
  'qwen3.6-flash': { label: 'qwen3.6-flash' },
  'qwen3.6-plus-2026-04-02': { label: 'qwen3.6-plus-2026-04-02' },
  'qwen3.6-plus': { label: 'qwen3.6-plus' },
  'qwen3.7-max': { label: 'qwen3.7-max' },
  'qwq-plus': { label: 'qwq-plus' }
}

/** 百炼重排模型，键保持 provider__model，方便知识检索节点直接使用。 */
export const BAILIAN_RERANK_MODEL_META: Record<
  string,
  { label: string; provider: string; model: string; params?: string[] }
> = {
  [`${BAILIAN_LLM_PROVIDER}__gte-rerank-v2`]: {
    label: 'gte-rerank-v2',
    provider: BAILIAN_LLM_PROVIDER,
    model: 'gte-rerank-v2',
    params: []
  },
  [`${BAILIAN_LLM_PROVIDER}__${BAILIAN_DEFAULT_RERANK_MODEL_NAME}`]: {
    label: BAILIAN_DEFAULT_RERANK_MODEL_NAME,
    provider: BAILIAN_LLM_PROVIDER,
    model: BAILIAN_DEFAULT_RERANK_MODEL_NAME,
    params: []
  }
}
