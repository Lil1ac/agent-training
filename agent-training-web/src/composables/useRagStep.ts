/**
 * 知识检索节点通用逻辑：识别 RAG 节点、解析 query/chunks、格式化相关度。
 * 供 ExecutionDetailPanel 与 ExecutionLogStrip 复用（运行记录详情与底部执行流弹层内容一致）。
 */

export interface RagStepLike {
  node_type?: string
  nodeType?: string
  title?: string
  inputs?: Record<string, unknown>
  outputs?: Record<string, unknown>
}

export interface RagChunk {
  content?: string
  text?: string
  score?: number
}

export function isRagStep(step: RagStepLike): boolean {
  const type = ((step.node_type ?? step.nodeType) ?? '').toLowerCase()
  const title = (step.title ?? '').toLowerCase()
  return (
    type.includes('knowledge') ||
    type.includes('retrieval') ||
    title.includes('知识') ||
    title.includes('检索')
  )
}

export function getRagQuery(step: RagStepLike): string {
  const inp = step.inputs
  if (!inp) return ''
  const q = inp.query ?? inp.query_text ?? inp.input
  return typeof q === 'string' ? q : ''
}

export function getRagChunks(step: RagStepLike): RagChunk[] {
  const out = step.outputs as Record<string, unknown> | undefined
  if (!out) return []
  const docs =
    out.documents ??
    (out.result as Record<string, unknown>)?.documents ??
    out.segments ??
    (Array.isArray(out.result) ? out.result : undefined)
  if (Array.isArray(docs) && docs.length > 0) {
    return docs.map((d: Record<string, unknown>) => {
      const meta = d.metadata as Record<string, unknown> | undefined
      const score = (meta?.score ?? d.score ?? d.similarity) as number | undefined
      return {
        content: (d.content ?? d.text ?? d.segment_content) as string,
        score: score != null ? Number(score) : undefined
      }
    })
  }
  const single = out.result ?? out.content
  if (single && typeof single === 'string') return [{ content: single }]
  return []
}

/** 是否为空输出（如 { result: [] }），避免展示为原始 JSON */
function isRagOutputEmpty(out: Record<string, unknown> | undefined): boolean {
  if (!out || typeof out !== 'object') return true
  const result = out.result
  if (Array.isArray(result) && result.length === 0) {
    const keys = Object.keys(out).filter((k) => out[k] !== undefined && out[k] !== null)
    if (keys.length <= 1) return true
    const rest = keys.filter((k) => k !== 'result')
    if (rest.every((k) => (Array.isArray(out[k]) && (out[k] as unknown[]).length === 0) || out[k] === '')) return true
  }
  return false
}

export function getRagResultText(step: RagStepLike): string {
  const out = step.outputs as Record<string, unknown> | undefined
  if (!out) return ''
  if (isRagOutputEmpty(out)) return '无检索结果'
  try {
    return JSON.stringify(out, null, 2)
  } catch {
    return ''
  }
}

export function formatRagScore(score: number): string {
  if (score <= 1) return (score * 100).toFixed(1) + '%'
  return String(score)
}
