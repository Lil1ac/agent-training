/**
 * 执行记录展示用纯函数：状态文案、耗时、输入预览等，供 experiment-analysis / execution-trace 统一使用。
 */
import type { ExecutionTrace } from '@/types'

/** 状态 → 中文（SUCCEEDED/SUCCESS/COMPLETED→成功，FAILED/ERROR/STOPPED→失败，RUNNING/PROCESSING→运行中） */
export function traceStatusLabel(status: string): string {
  const s = (status || '').toUpperCase()
  if (s === 'SUCCEEDED' || s === 'SUCCESS' || s === 'COMPLETED') return '成功'
  if (s === 'FAILED' || s === 'STOPPED' || s === 'ERROR') return '失败'
  if (s === 'RUNNING' || s === 'PROCESSING') return '运行中'
  return status || '—'
}

/** 状态 → Element Plus tag type（用于 el-tag :type） */
export function getStatusTagType(status: string): 'success' | 'danger' | 'primary' | 'info' {
  const s = (status || '').toUpperCase()
  if (s === 'SUCCEEDED' || s === 'SUCCESS' || s === 'COMPLETED') return 'success'
  if (s === 'FAILED' || s === 'STOPPED' || s === 'ERROR') return 'danger'
  if (s === 'RUNNING' || s === 'PROCESSING') return 'primary'
  return 'info'
}

/** 毫秒耗时展示 */
export function formatDurationMs(ms?: number | null): string {
  if (ms == null) return '—'
  if (ms < 1000) return `${Math.round(ms)} ms`
  return `${(ms / 1000).toFixed(2)} s`
}

/** 秒耗时展示（节点 elapsed_time 等） */
export function formatDurationSeconds(seconds?: number | null): string {
  if (seconds == null) return ''
  if (seconds < 1) return `${(seconds * 1000).toFixed(0)} ms`
  return `${seconds.toFixed(2)} s`
}

/** 可配置的 JSON/值安全格式化，供日志、详情等统一使用 */
export function formatJsonSafe(
  val: unknown,
  options?: { nullPlaceholder?: string }
): string {
  const placeholder = options?.nullPlaceholder ?? ''
  if (val == null) return placeholder
  if (typeof val === 'string') {
    try {
      return JSON.stringify(JSON.parse(val), null, 2)
    } catch {
      return val
    }
  }
  try {
    return JSON.stringify(val, null, 2)
  } catch {
    return String(val)
  }
}

/** 日期时间展示（用于报告、详情等） */
export function formatDateTime(dateStr?: string | null): string {
  if (!dateStr) return 'N/A'
  return new Date(dateStr).toLocaleString()
}

const DEFAULT_PREVIEW_LEN = 15

/** 列表用短预览（截断） */
export function traceInputPreview(trace: ExecutionTrace, maxLen = DEFAULT_PREVIEW_LEN): string {
  const inp = trace.inputs
  if (!inp || typeof inp !== 'object') return '—'
  const parts: string[] = []
  for (const [k, v] of Object.entries(inp)) {
    if (k === 'system_prompt') continue
    const str = typeof v === 'object' ? JSON.stringify(v) : String(v ?? '')
    parts.push(str)
  }
  const joined = parts.join(' ')
  const t = joined.replace(/\s+/g, ' ').trim()
  return t.length <= maxLen ? t || '—' : t.slice(0, maxLen) + '…'
}

/** 详情/对比用完整预览（每项 key: value，单值超长截断） */
export function traceInputPreviewFull(trace: ExecutionTrace): string {
  const inp = trace.inputs
  if (!inp || typeof inp !== 'object') return '(无)'
  const parts: string[] = []
  for (const [k, v] of Object.entries(inp)) {
    if (k === 'system_prompt') continue
    const str = typeof v === 'object' ? JSON.stringify(v) : String(v ?? '')
    parts.push(str.length > 80 ? `${k}: ${str.slice(0, 80)}…` : `${k}: ${str}`)
  }
  return parts.length ? parts.join('\n') : '(无)'
}
