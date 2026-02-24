/**
 * 从执行记录的 outputs 取正文、去 think、提取思考链，供 StandardTraining / ExecutionTrace 等复用。
 */
export interface TraceLike {
  outputs?: unknown
}

export function getOutputText(trace: TraceLike | null | undefined): string {
  if (!trace) return ''
  const o = trace.outputs
  if (!o) return ''
  if (typeof o === 'string') return o
  if (typeof (o as Record<string, unknown>).text === 'string') return (o as Record<string, string>).text
  return ''
}

export function getOutputTextWithoutThink(trace: TraceLike | null | undefined): string {
  return getOutputText(trace).replace(/<think>[\s\S]*?<\/think>/gi, '').trim()
}

/** 提取 <think>...</think> 块内容 */
export function extractThinkBlock(text: string): string {
  if (!text) return ''
  const m = text.match(/<think>([\s\S]*?)<\/think>/i)
  return m ? m[1].trim() : ''
}

/** 从 trace 取回复摘要（去 think 后前 maxLen 字符，默认 10） */
export function outputSummary(trace: TraceLike | null | undefined, maxLen = 10): string {
  const text = getOutputTextWithoutThink(trace)
  if (!text) return '-'
  const t = text.replace(/\s+/g, ' ').trim()
  return t.length <= maxLen ? t : t.slice(0, maxLen) + '…'
}

/** 从整段文本中去掉 <think>...</think> 得到正文（用于本次运行流式结果） */
export function stripThinkFromText(text: string): string {
  return (text || '').replace(/<think>[\s\S]*?<\/think>/gi, '').trim()
}
