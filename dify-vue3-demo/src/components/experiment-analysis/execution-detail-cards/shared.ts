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

export function isAgentStep(step: { node_type?: string }): boolean {
  return (step.node_type || '').toLowerCase() === 'agent'
}

export function isLlmStep(step: { node_type?: string; title?: string }): boolean {
  if (isAgentStep(step)) return false
  const type = (step.node_type || '').toLowerCase()
  const title = (step.title || '').toLowerCase()
  return (
    type.includes('llm') ||
    title.includes('llm') ||
    title.includes('大模型') ||
    title.includes('推理')
  )
}

/** 从 LLM 步骤的 inputs 中取出 context（供 RAG 卡片计算「入选 Prompt」高亮） */
export function getLlmContextFromStep(step: { inputs?: Record<string, unknown> }): string {
  const inp = step.inputs
  if (!inp || typeof inp !== 'object') return ''
  const ctx = inp.context ?? inp.retrieval_context
  return typeof ctx === 'string' ? ctx : ''
}
