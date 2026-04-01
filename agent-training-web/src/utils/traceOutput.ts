/**
 * 浠庢墽琛岃褰曠殑 outputs 鍙栨鏂囥€佸幓 think銆佹彁鍙栨€濊€冮摼锛屼緵 StandardTraining / ExecutionTrace 绛夊鐢ㄣ€?
 */
export interface TraceLike {
  outputs?: unknown
}

function isImageUrl(v: unknown): v is string {
  if (typeof v !== 'string') return false
  const s = v.trim()
  if (!/^https?:\/\//i.test(s)) return false
  return /\.(png|jpg|jpeg|webp|gif|bmp|svg)(?:\?.*)?$/i.test(s)
}

function normalizeImageUrls(raw: unknown): string[] {
  const out: string[] = []
  const pushUrl = (v: unknown) => {
    if (!isImageUrl(v)) return
    const u = v.trim()
    if (!out.includes(u)) out.push(u)
  }

  if (raw && typeof raw === 'object' && !Array.isArray(raw)) {
    const obj = raw as Record<string, unknown>
    pushUrl(obj.image_url)
    pushUrl(obj.url)
    pushUrl(obj.result)
    pushUrl(obj.output)
    const arr = obj.image_urls
    if (Array.isArray(arr)) arr.forEach(pushUrl)
    const urls = obj.urls
    if (Array.isArray(urls)) urls.forEach(pushUrl)
    const result = obj.result
    if (Array.isArray(result)) result.forEach(pushUrl)
  }

  return out
}

function imageUrlsToMarkdown(urls: string[]): string {
  if (!urls.length) return ''
  return urls.map((url, idx) => `![鐢熸垚鍥剧墖${idx + 1}](${url})`).join('\n\n')
}

function structuredObjectToDisplayText(obj: Record<string, unknown>): string {
  let msgText = ''
  for (const k of MESSAGE_KEYS as readonly string[]) {
    const v = obj[k]
    if (typeof v === 'string') {
      const t = v.trim()
      if (!t) continue
      msgText = t
      break
    }
  }

  const imageMd = imageUrlsToMarkdown(normalizeImageUrls(obj))
  if (msgText) {
    if (isImageUrl(msgText)) return imageMd || `![生成图片](${msgText})`
    return msgText
  }
  if (imageMd) return imageMd

  return ''
}

export function getOutputText(trace: TraceLike | null | undefined): string {
  if (!trace) return ''
  const o = trace.outputs
  if (!o) return ''
  if (typeof o === 'string') return o
  if (typeof o === 'object' && !Array.isArray(o)) {
    const text = structuredObjectToDisplayText(o as Record<string, unknown>)
    if (text) return text
  }
  return ''
}

/** 琛ラ綈鏈棴鍚堢殑 <think> 鏍囩锛岃鍚庣画姝ｅ垯鑳芥甯稿尮閰?*/
function closeUnclosedThinkTags(text: string): string {
  const opens = (text.match(/<think>/gi) || []).length
  const closes = (text.match(/<\/think>/gi) || []).length
  return opens > closes ? text + '</think>'.repeat(opens - closes) : text
}

/** 鍘绘帀鎵€鏈?<think>...</think> 鍧楋紙鏀寔宓屽 + 鏈棴鍚堝厹搴曪級 */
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

/** 鎻愬彇绗竴涓?<think>...</think> 鍧楀唴瀹癸紙鍏滃簳鏈棴鍚堟爣绛撅級 */
export function extractThinkBlock(text: string): string {
  if (!text) return ''
  const fixed = closeUnclosedThinkTags(text)
  const m = fixed.match(/<think>([\s\S]*?)<\/think>/i)
  return m ? m[1].trim() : ''
}

/** 鎻愬彇鎵€鏈?<think>...</think> 鍧楀唴瀹癸紙鎸夊嚭鐜伴『搴忥紱鍏滃簳鏈棴鍚堟爣绛撅級 */
export function extractAllThinkBlocks(text: string): string[] {
  if (!text) return []
  const fixed = closeUnclosedThinkTags(text)
  const re = /<think>([\s\S]*?)<\/think>/gi
  const out: string[] = []
  let m: RegExpExecArray | null
  while ((m = re.exec(fixed)) !== null) out.push(m[1].trim())
  return out
}

/** 浠庢暣娈垫枃鏈腑鍘绘帀鎵€鏈?<think>...</think> 寰楀埌姝ｆ枃锛堟敮鎸佸祵濂楋紝鐢ㄤ簬鏈杩愯娴佸紡缁撴灉锛?*/
export function stripThinkFromText(text: string): string {
  return stripAllThinkBlocks(text || '')
}

/** 宸茬煡娑堟伅瀛楁锛岀敤浜庝粠銆屼粎 JSON銆嶄腑鍙栨鏂囷紱鏃犺繖浜涘瓧娈垫椂瑙嗕负缁撴瀯鍖栬緭鍑猴紝鏁存灞曠ず */
const MESSAGE_KEYS = ['text', 'result', 'answer', 'message', 'content', 'output'] as const

/**
 * 浠庛€屾帹鐞嗘鏂?+ 灏鹃儴 JSON銆嶄腑鎷嗗嚭鎺ㄧ悊涓庣粨鏋勫寲杈撳嚭锛堟ā鍨嬫湭鐢?<think> 鏃剁敤锛夈€?
 * 浠庢渶鍚庝竴涓畬鏁?JSON 瀵硅薄锛堝尮閰嶈姳鎷彿锛夊鍒囧紑锛氫箣鍓嶄负 reasoning锛屼箣鍚庝负 structuredOutput銆?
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
 * 浠庡師濮嬬粨鏋滀腑鍙栧嚭鍙睍绀虹殑姝ｆ枃锛氬尯鍒嗘€濊€冮摼涓庢渶缁堝洖绛旓紱
 * 鑻ヤ负銆屼粎缁撴瀯鍖?JSON銆嶅垯鏍煎紡鍖栧睍绀猴紝閬垮厤鍙充晶鏈€缁堝洖绛旇娓呯┖銆?
 */
export function getDisplayableResultText(raw: string): string {
  const t = stripThinkFromText(raw || '').trim()
  if (!t) return ''
  // 鍏堝皾璇曟媶鍒嗐€屾帹鐞?+ 灏鹃儴 JSON銆嶏細鏈€缁堝洖绛斿彧灞曠ず JSON 閮ㄥ垎
  const { reasoning, structuredOutput } = splitReasoningAndStructuredOutput(t)
  if (structuredOutput) {
    try {
      const parsed = JSON.parse(structuredOutput)
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        const text = structuredObjectToDisplayText(parsed as Record<string, unknown>)
        return text || formatJsonForDisplay(structuredOutput)
      }
    } catch {
      // 闈炲悎娉?JSON锛屼笅闈㈡寜鏁存澶勭悊
    }
  }
  // 鏁存鏄崟涓?JSON 瀵硅薄锛堟棤鎺ㄧ悊鍓嶇紑锛?
  if ((t.startsWith('{') && t.includes('}')) || (t.startsWith('[') && t.includes(']'))) {
    try {
      const parsed = JSON.parse(t)
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        const text = structuredObjectToDisplayText(parsed as Record<string, unknown>)
        if (text) return text
        // 鏃犳秷鎭瓧娈垫椂瑙嗕负缁撴瀯鍖栬緭鍑猴紝鏍煎紡鍖栧睍绀猴紝閬垮厤鍙充晶琚竻绌?
        return formatJsonForDisplay(t)
      }
    } catch {
      // 闈炲悎娉?JSON锛屾寜鍘熸枃灞曠ず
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

