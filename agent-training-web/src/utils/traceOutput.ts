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

/** 补齐未闭合的 <think> 标签，让后续正则能正常匹配 */
function closeUnclosedThinkTags(text: string): string {
  const opens = (text.match(/<think>/gi) || []).length
  const closes = (text.match(/<\/think>/gi) || []).length
  return opens > closes ? text + '</think>'.repeat(opens - closes) : text
}

/** 去掉所有 <think>...</think> 块（支持嵌套 + 未闭合兜底） */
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

/** 提取第一个 <think>...</think> 块内容（兜底未闭合标签） */
export function extractThinkBlock(text: string): string {
  if (!text) return ''
  const fixed = closeUnclosedThinkTags(text)
  const m = fixed.match(/<think>([\s\S]*?)<\/think>/i)
  return m ? m[1].trim() : ''
}

/** 提取所有 <think>...</think> 块内容（按出现顺序；兜底未闭合标签） */
export function extractAllThinkBlocks(text: string): string[] {
  if (!text) return []
  const fixed = closeUnclosedThinkTags(text)
  const re = /<think>([\s\S]*?)<\/think>/gi
  const out: string[] = []
  let m: RegExpExecArray | null
  while ((m = re.exec(fixed)) !== null) out.push(m[1].trim())
  return out
}

/** 从整段文本中去掉所有 <think>...</think> 得到正文（支持嵌套，用于本次运行流式结果） */
export function stripThinkFromText(text: string): string {
  return stripAllThinkBlocks(text || '')
}

/** 已知消息字段，用于从「仅 JSON」中取正文；无这些字段时视为结构化输出，整段展示 */
const MESSAGE_KEYS = ['text', 'result', 'answer', 'message', 'content', 'output'] as const

/**
 * 从「推理正文 + 尾部 JSON」中拆出推理与结构化输出（模型未用 <think> 时用）。
 * 从最后一个完整 JSON 对象（匹配花括号）处切开：之前为 reasoning，之后为 structuredOutput。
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
 * 从原始结果中取出可展示的正文：区分思考链与最终回答；
 * 若为「仅结构化 JSON」则格式化展示，避免右侧最终回答被清空。
 */
export function getDisplayableResultText(raw: string): string {
  const t = stripThinkFromText(raw || '').trim()
  if (!t) return ''
  // 先尝试拆分「推理 + 尾部 JSON」：最终回答只展示 JSON 部分
  const { reasoning, structuredOutput } = splitReasoningAndStructuredOutput(t)
  if (structuredOutput) {
    try {
      const parsed = JSON.parse(structuredOutput)
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        return formatJsonForDisplay(structuredOutput)
      }
    } catch {
      // 非合法 JSON，下面按整段处理
    }
  }
  // 整段是单个 JSON 对象（无推理前缀）
  if ((t.startsWith('{') && t.includes('}')) || (t.startsWith('[') && t.includes(']'))) {
    try {
      const parsed = JSON.parse(t)
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        const msg = (MESSAGE_KEYS as readonly string[]).map((k) => parsed[k]).find((v) => typeof v === 'string' && (v as string).trim())
        if (typeof msg === 'string') return (msg as string).trim()
        // 无消息字段时视为结构化输出，格式化展示，避免右侧被清空
        return formatJsonForDisplay(t)
      }
    } catch {
      // 非合法 JSON，按原文展示
    }
  }
  return t
}

function formatJsonForDisplay(jsonStr: string): string {
  try {
    const o = JSON.parse(jsonStr)
    return JSON.stringify(o, null, 2)
  } catch {
    return jsonStr
  }
}
