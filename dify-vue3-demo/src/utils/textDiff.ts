/**
 * 简单 diff：对比两段文本，将差异部分用 <mark> 标出，用于 A/B 对比高亮。
 * 采用按词（空格/换行分割）对比，便于长文本并排展示。
 */

export type DiffSegment = { type: 'same' | 'diff'; text: string }

function escapeHtml(s: string): string {
  return s
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

/**
 * 将 diff 片段数组转成 HTML，diff 部分用 <mark class="eaw-diff-highlight"> 包裹。
 */
export function diffSegmentsToHtml(segments: DiffSegment[]): string {
  return segments
    .map((s) => (s.type === 'diff' ? `<mark class="eaw-diff-highlight">${escapeHtml(s.text)}</mark>` : escapeHtml(s.text)))
    .join('')
}

/**
 * 按“词”分割：保留空白，便于还原。返回 tokens 和对应的分隔符（用于拼接）。
 */
function tokenize(s: string): string[] {
  if (!s) return []
  return s.split(/(\s+)/).filter(Boolean)
}

/**
 * 简单 LCS：返回 a 中每个 token 是否在公共子序列中（与 b 对齐）。
 * 使用 DP 求 LCS 长度，再回溯得到对齐。
 */
function lcsMask(a: string[], b: string[]): boolean[] {
  const n = a.length
  const m = b.length
  const dp: number[][] = Array(n + 1)
  for (let i = 0; i <= n; i++) dp[i] = Array(m + 1).fill(0)
  for (let i = 1; i <= n; i++) {
    for (let j = 1; j <= m; j++) {
      if (a[i - 1] === b[j - 1]) dp[i][j] = dp[i - 1][j - 1] + 1
      else dp[i][j] = Math.max(dp[i - 1][j], dp[i][j - 1])
    }
  }
  const maskA: boolean[] = Array(n).fill(false)
  let i = n
  let j = m
  while (i > 0 && j > 0) {
    if (a[i - 1] === b[j - 1]) {
      maskA[i - 1] = true
      i--
      j--
    } else if (dp[i - 1][j] >= dp[i][j - 1]) {
      i--
    } else {
      j--
    }
  }
  return maskA
}

/**
 * 两段文本按词对比，返回左右两侧的 DiffSegment 数组。
 */
export function diffChars(a: string, b: string): { left: DiffSegment[]; right: DiffSegment[] } {
  const tokensA = tokenize(a)
  const tokensB = tokenize(b)
  const maskA = lcsMask(tokensA, tokensB)
  const maskB = lcsMask(tokensB, tokensA)

  const left: DiffSegment[] = []
  const right: DiffSegment[] = []

  function push(segments: DiffSegment[], type: 'same' | 'diff', text: string) {
    if (!text) return
    if (segments.length > 0 && segments[segments.length - 1].type === type) segments[segments.length - 1].text += text
    else segments.push({ type, text })
  }

  for (let i = 0; i < tokensA.length; i++) {
    push(left, maskA[i] ? 'same' : 'diff', tokensA[i])
  }
  for (let i = 0; i < tokensB.length; i++) {
    push(right, maskB[i] ? 'same' : 'diff', tokensB[i])
  }

  return { left, right }
}

/**
 * 对比两个 trace 的 system_prompt 和指定变量，返回用于并排展示的 HTML。
 */
export function compareTraceFields(
  traceA: { inputs?: Record<string, unknown> },
  traceB: { inputs?: Record<string, unknown> },
  keys: string[] = ['system_prompt', 'query', 'context', 'input', 'question']
): { key: string; leftHtml: string; rightHtml: string }[] {
  const result: { key: string; leftHtml: string; rightHtml: string }[] = []
  const inpA = traceA.inputs || {}
  const inpB = traceB.inputs || {}

  for (const key of keys) {
    const valA = inpA[key]
    const valB = inpB[key]
    const strA = valA == null ? '' : typeof valA === 'object' ? JSON.stringify(valA) : String(valA)
    const strB = valB == null ? '' : typeof valB === 'object' ? JSON.stringify(valB) : String(valB)
    if (strA === '' && strB === '') continue
    const { left, right } = diffChars(strA, strB)
    result.push({
      key,
      leftHtml: diffSegmentsToHtml(left),
      rightHtml: diffSegmentsToHtml(right)
    })
  }
  return result
}
