/**
 * 默认模型统一入口：换模型时只改这里即可生效到 LLM 节点、Agent 节点、侧栏默认值等。
 */

/** 默认 LLM 模型名称（如 qwen3-8b、gpt-4 等） */
export const DEFAULT_LLM_MODEL_NAME = 'qwen3-max-2026-01-23'

/** 默认模型提供商（Dify provider 路径） */
export const DEFAULT_LLM_PROVIDER = 'langgenius/tongyi/tongyi'

/** 默认 temperature */
const DEFAULT_TEMPERATURE = 0.7

/**
 * LLM 节点用：默认 model 对象（name + provider + mode + completion_params）
 */
export function getDefaultLlmModel() {
  return {
    name: DEFAULT_LLM_MODEL_NAME,
    provider: DEFAULT_LLM_PROVIDER,
    mode: 'chat' as const,
    completion_params: { temperature: DEFAULT_TEMPERATURE }
  }
}

/**
 * Agent 节点用：agent_parameters.model.value 的默认值
 */
export function getDefaultAgentModelValue() {
  return {
    provider: DEFAULT_LLM_PROVIDER,
    model: DEFAULT_LLM_MODEL_NAME,
    model_type: 'llm',
    mode: 'chat',
    completion_params: { temperature: DEFAULT_TEMPERATURE },
    type: 'model-selector'
  }
}
