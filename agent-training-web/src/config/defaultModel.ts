/**
 * 模型配置统一入口。
 * 当前前端只展示百炼 / 通义模型；muxi 历史模型保留在 ./models/muxiModels.ts，不参与下拉。
 */
import {
  BAILIAN_DEFAULT_LLM_MODEL_NAME,
  BAILIAN_DEFAULT_RERANK_MODEL_NAME,
  BAILIAN_LLM_PROVIDER,
  BAILIAN_MODEL_META,
  BAILIAN_RERANK_MODEL_META
} from './models/bailianModels'

// ─── 默认模型与可选列表 ─────────────────────────────────────────────────────

/** 默认 LLM 模型名称（与 Dify 百炼通义插件模型 id 一致） */
export const DEFAULT_LLM_MODEL_NAME = BAILIAN_DEFAULT_LLM_MODEL_NAME

/** 当前启用的模型下拉列表：只使用百炼模型 */
export const MODEL_META = BAILIAN_MODEL_META

/** 当前启用的重排模型下拉列表：只使用百炼模型 */
export const RERANK_MODEL_META = BAILIAN_RERANK_MODEL_META

// ─── 默认提供商与参数 ─────────────────────────────────────────────────────

/** 默认模型提供商（Dify provider 路径） */
export const DEFAULT_LLM_PROVIDER = BAILIAN_LLM_PROVIDER

/** 默认知识检索重排模型，使用百炼通义插件 */
export const DEFAULT_RERANK_MODEL = {
  provider: DEFAULT_LLM_PROVIDER,
  model: BAILIAN_DEFAULT_RERANK_MODEL_NAME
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
