/**
 * 从执行记录的 outputs 中取正文、移除 think、提取思考链，
 * 供 StandardTraining / ExecutionTrace 等页面复用。
 */

interface TraceLike {
  parsedLogs?: unknown
  outputs?: unknown
}

export function getOutputText(trace: TraceLike | null | undefined): string {
  if (!trace) return ''
  const o = trace.outputs
  if (!o) return ''
  if (typeof o === 'string') return o
  if (typeof o === 'object' && !Array.isArray(o)) {
    const fields = Object.entries(o)
    if (fields.length === 0) return ''
    const [name, value] = fields[0]!
    if (fields.length === 1 && ['answer', 'content', 'text'].includes(name) && typeof value === 'string') return value
    // 结构化输出按原始 JSON 导出。字段里的标签属于数据，不能被当作推理区间删除。
    const body = JSON.stringify(o, null, 2).replace(/</g, '\\u003c')
    return '```json\n' + body + '\n```'
  }
  return ''
}

/** 补齐未闭合的 <think> 标签，让后续正则能够正常匹配。 */
function closeUnclosedThinkTags(text: string): string {
  const opens = (text.match(/<think>/gi) || []).length
  const closes = (text.match(/<\/think>/gi) || []).length
  return opens > closes ? text + '</think>'.repeat(opens - closes) : text
}

/** 移除所有 <think>...</think> 块，支持嵌套和未闭合兜底。 */
function stripAllThinkBlocks(text: string): string {
  let s = closeUnclosedThinkTags(text || '')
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

/** 提取第一个 <think>...</think> 块内容，兼容未闭合标签。 */
export function extractThinkBlock(text: string): string {
  if (!text) return ''
  const fixed = closeUnclosedThinkTags(text)
  const m = fixed.match(/<think>([\s\S]*?)<\/think>/i)
  return m ? m[1].trim() : ''
}

/** 提取所有 <think>...</think> 块内容，按出现顺序返回，兼容未闭合标签。 */
export function extractAllThinkBlocks(text: string): string[] {
  if (!text) return []
  const fixed = closeUnclosedThinkTags(text)
  const re = /<think>([\s\S]*?)<\/think>/gi
  const out: string[] = []
  let m: RegExpExecArray | null
  while ((m = re.exec(fixed)) !== null) out.push(m[1].trim())
  return out
}

/** 从整段文本中移除所有 <think>...</think>，得到正文。 */
export function stripThinkFromText(text: string): string {
  return stripAllThinkBlocks(text || '')
}

/** 已知消息字段，用于从“仅 JSON”结果中取正文；无这些字段时按结构化输出展示。 */

/**
 * 从“推理正文 + 尾部 JSON”中拆出推理与结构化输出，供模型未使用 <think> 时使用。
 * 从最后一个完整 JSON 对象处切开：之前为 reasoning，之后为 structuredOutput。
 */
export function splitReasoningAndStructuredOutput(text: string): { reasoning: string; structuredOutput: string } {
  const t = (text || '').trim()
  if (!t) return { reasoning: '', structuredOutput: '' }
  const lastBrace = t.lastIndexOf('{')
  if (lastBrace === -1) return { reasoning: t, structuredOutput: '' }
  let depth = 0
  let end = -1
  for (let i = lastBrace; i < t.length; i++) {
    if (t[i] === '{') depth++
    else if (t[i] === '}') {
      depth--
      if (depth === 0) {
        end = i + 1
        break
      }
    }
  }
  if (end === -1) return { reasoning: t, structuredOutput: '' }
  const jsonStr = t.slice(lastBrace, end)
  try {
    JSON.parse(jsonStr)
  } catch {
    return { reasoning: t, structuredOutput: '' }
  }
  const reasoning = t.slice(0, lastBrace).trim()
  return { reasoning, structuredOutput: jsonStr }
}

/**
 * 从原始结果中取出可展示正文：区分思考链与最终回答。
 * 若为“仅结构化 JSON”，则格式化展示，避免右侧最终回答被清空。
 */
export function getDisplayableResultText(raw: string): string {
  const text = stripThinkFromText(raw || '').trim()
  if (!text.startsWith('{') && !text.startsWith('[')) return text
  try {
    return JSON.stringify(JSON.parse(text), null, 2)
  } catch {
    return text
  }
}
