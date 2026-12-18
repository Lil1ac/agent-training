/**
 * 执行详情卡片共用：类型再导出、格式化与判断函数
 */
export type { ExecutionTrace, ParsedStep } from '@/api/types'
export { formatDurationSeconds, formatJsonSafe } from '@/utils/executionTraceFormat'

export function formatJson(obj: unknown): string {
  if (obj == null) return ''
  try {
    return JSON.stringify(obj, null, 2)
  } catch {
    return String(obj)
  }
}

/** 节点类型与画布标识保持一致 */
export function normalizedNodeType(step: { node_type?: string }): string {
  return (step.node_type || '').toLowerCase().replace(/_/g, '-')
}

export function isAgentStep(step: { node_type?: string }): boolean {
  return normalizedNodeType(step) === 'agent'
}

export function isLlmStep(step: { node_type?: string }): boolean {
  if (isAgentStep(step)) return false
  return normalizedNodeType(step) === 'llm'
}


/** 完整展示用：不截断，返回字符串或 JSON；空数组返回「无结果」便于教学 */
export function formatValueFull(v: unknown): string {
  if (v == null) return '—'
  if (Array.isArray(v) && v.length === 0) return '无结果'
  if (typeof v === 'string') return v
  if (typeof v === 'number' || typeof v === 'boolean') return String(v)
  try {
    return JSON.stringify(v, null, 2)
  } catch {
    return String(v)
  }
}

/** 从 LLM 步骤的 inputs 中取出 context（供 RAG 卡片计算「入选 Prompt」高亮） */
export function getLlmContextFromStep(step: { inputs?: Record<string, unknown> }): string {
  const inp = step.inputs
  if (!inp || typeof inp !== 'object') return ''
  const ctx = inp.context ?? inp.retrieval_context
  return typeof ctx === 'string' ? ctx : ''
}
