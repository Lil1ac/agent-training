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

/** 去掉所有 <think>...</think> 块（支持嵌套：循环直到无匹配） */
function stripAllThinkBlocks(text: string): string {
  let s = text || ''
  let prev = ''
  while (prev !== s) {
    prev = s
    s = s.replace(/<think>[\s\S]*?<\/think>/gi, '').trim()
  }
  return s
}

export function getOutputTextWithoutThink(trace: TraceLike | null | undefined): string {
  return stripAllThinkBlocks(getOutputText(trace))
}

/** 提取第一个 <think>...</think> 块内容 */
export function extractThinkBlock(text: string): string {
  if (!text) return ''
  const m = text.match(/<think>([\s\S]*?)<\/think>/i)
  return m ? m[1].trim() : ''
}

/** 提取所有 <think>...</think> 块内容（按出现顺序，用于嵌套 think 展示） */
export function extractAllThinkBlocks(text: string): string[] {
  if (!text) return []
  const re = /<think>([\s\S]*?)<\/think>/gi
  const out: string[] = []
  let m: RegExpExecArray | null
  while ((m = re.exec(text)) !== null) out.push(m[1].trim())
  return out
}

/** 从整段文本中去掉所有 <think>...</think> 得到正文（支持嵌套，用于本次运行流式结果） */
export function stripThinkFromText(text: string): string {
  return stripAllThinkBlocks(text || '')
}

/**
 * 从原始结果中取出可展示的正文：若为空或为「仅结构 JSON 无正文」则返回空，
 * 避免底部卡片显示 raw JSON（例如输入为空时后端返回的 {} / {"result":""} 等）。
 */
export function getDisplayableResultText(raw: string): string {
  const t = stripThinkFromText(raw || '').trim()
  if (!t) return ''
  if ((t.startsWith('{') && t.includes('}')) || (t.startsWith('[') && t.includes(']'))) {
    try {
      const parsed = JSON.parse(t)
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        const msg = parsed.text ?? parsed.result ?? parsed.answer ?? parsed.message ?? parsed.content
        if (typeof msg === 'string') return msg.trim()
        if (msg == null) return ''
      }
    } catch {
      // 非合法 JSON，按原文展示
    }
  }
  return t
}
