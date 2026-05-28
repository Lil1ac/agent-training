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

function fileDisplayName(file: unknown, index: number): string {
  if (!file || typeof file !== 'object') return `文件 ${index + 1}`
  const obj = file as Record<string, unknown>
  const name = obj.name ?? obj.filename ?? obj.file_name ?? obj.upload_file_id ?? obj.url
  return String(name ?? `文件 ${index + 1}`).trim() || `文件 ${index + 1}`
}

function looksLikeFileValue(value: unknown): boolean {
  if (!value || typeof value !== 'object') return false
  const obj = value as Record<string, unknown>
  return obj.upload_file_id != null || obj.transfer_method != null || obj.filename != null || obj.file_name != null
}

export function summarizeStartFiles(value: unknown): string {
  const files = Array.isArray(value)
    ? value
    : looksLikeFileValue(value) || typeof value === 'string'
      ? [value]
      : []
  if (files.length === 0) return ''
  const names = files.slice(0, 3).map(fileDisplayName)
  const suffix = files.length > names.length ? ` 等 ${files.length - names.length} 个` : ''
  return `已上传 ${files.length} 个文件${names.length ? `：${names.join('、')}${suffix}` : ''}`
}

export function isStartSystemInputKey(key: string): boolean {
  const normalized = String(key || '').trim().toLowerCase()
  return (
    normalized === 'sys' ||
    normalized.startsWith('sys.') ||
    normalized === 'query' ||
    normalized === 'query_text' ||
    normalized === 'input' ||
    normalized === 'message' ||
    normalized === 'files' ||
    normalized === 'system_prompt'
  )
}

export function formatStartInputValue(value: unknown, key = ''): string {
  const lowerKey = key.toLowerCase()
  if (lowerKey.includes('file') || lowerKey === 'files' || lowerKey === 'sys.files') {
    const summary = summarizeStartFiles(value)
    if (summary) return summary
  }
  if (value == null || value === '') return '—'
  if (typeof value === 'boolean') return value ? '是' : '否'
  if (typeof value === 'number') return String(value)
  if (typeof value === 'string') return value
  if (Array.isArray(value) && value.every((item) => looksLikeFileValue(item) || typeof item === 'string')) {
    const summary = summarizeStartFiles(value)
    if (summary) return summary
  }
  try {
    return JSON.stringify(value, null, 2)
  } catch {
    return String(value)
  }
}

/** 统一归一化 node_type：小写并替换下划线为连字符，便于与 Dify 约定一致 */
export function normalizedNodeType(step: { node_type?: string }): string {
  return (step.node_type || '').toLowerCase().replace(/_/g, '-')
}

export function isAgentStep(step: { node_type?: string }): boolean {
  return normalizedNodeType(step) === 'agent'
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

export function isCodeStep(step: { node_type?: string }): boolean {
  return normalizedNodeType(step) === 'code'
}

export function isAssignerStep(step: { node_type?: string }): boolean {
  return normalizedNodeType(step) === 'assigner'
}

export function isVariableAggregatorStep(step: { node_type?: string }): boolean {
  return normalizedNodeType(step) === 'variable-aggregator'
}

export function isHttpRequestStep(step: { node_type?: string }): boolean {
  return normalizedNodeType(step) === 'http-request'
}

export function isIfElseStep(step: { node_type?: string }): boolean {
  return normalizedNodeType(step) === 'if-else'
}

export function isQuestionClassifierStep(step: { node_type?: string }): boolean {
  return normalizedNodeType(step) === 'question-classifier'
}

export function isToolStep(step: { node_type?: string }): boolean {
  return normalizedNodeType(step) === 'tool'
}

export function isParameterExtractorStep(step: { node_type?: string }): boolean {
  return normalizedNodeType(step) === 'parameter-extractor'
}

export function isDocumentExtractorStep(step: { node_type?: string }): boolean {
  return normalizedNodeType(step) === 'document-extractor'
}

export function isListOperatorStep(step: { node_type?: string }): boolean {
  return normalizedNodeType(step) === 'list-operator'
}

export function isIterationStep(step: { node_type?: string }): boolean {
  const t = normalizedNodeType(step)
  return t === 'iteration' || t === 'iteration-start'
}

export function isAnswerStep(step: { node_type?: string; outputs?: unknown }): boolean {
  if (normalizedNodeType(step) !== 'answer') return false
  const out = step.outputs as Record<string, unknown> | undefined
  return out != null && typeof out.answer === 'string'
}

/** 是否为“空结果”（空数组或 null/undefined），用于避免把 [] 显示成 "[]" 或 {"result":[]} */
export function isEmptyResultValue(v: unknown): boolean {
  if (v == null) return true
  if (Array.isArray(v)) return v.length === 0
  return false
}

/** 判断 outputs 是否等价于空输出（如 { result: [] }），用于不展示原始 JSON */
export function isOutputsEmpty(outputs: Record<string, unknown> | null | undefined): boolean {
  if (!outputs || typeof outputs !== 'object') return true
  const keys = Object.keys(outputs)
  if (keys.length === 0) return true
  for (const k of keys) {
    const val = outputs[k]
    if (val == null) continue
    if (Array.isArray(val) && val.length === 0) continue
    if (typeof val === 'string' && val.trim() === '') continue
    return false
  }
  return true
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
