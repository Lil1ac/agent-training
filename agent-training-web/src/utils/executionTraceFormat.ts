/**
 * 执行记录展示用纯函数：状态文案、耗时、输入预览等，供 experiment-analysis / execution-trace 统一使用。
 */
import type { ExecutionTrace } from '@/types'

/** 停止是独立终态，不能归入执行失败，列表与详情共用此映射。 */
export function traceStatusLabel(status: string): string {
  const s = (status || '').toUpperCase()
  if (s === 'SUCCEEDED' || s === 'SUCCESS' || s === 'COMPLETED') return '成功'
  if (s === 'STOPPED') return '已停止'
  if (s === 'QUEUED' || s === 'CLAIMED') return '排队中'
  if (s === 'UNKNOWN') return '待核对'
  if (s === 'FAILED' || s === 'ERROR') return '失败'
  if (s === 'RUNNING' || s === 'PROCESSING') return '运行中'
  return status || '—'
}

/** 状态 → Element Plus tag type（用于 el-tag :type） */
export function getStatusTagType(status: string): 'success' | 'danger' | 'primary' | 'info' {
  const s = (status || '').toUpperCase()
  if (s === 'SUCCEEDED' || s === 'SUCCESS' || s === 'COMPLETED') return 'success'
  if (s === 'FAILED' || s === 'ERROR') return 'danger'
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

/** 日期时间展示（用于报告、详情等），输出本地时间 YYYY-MM-DD HH:mm:ss */
export function formatDateTime(dateStr?: string | null): string {
  if (!dateStr) return '—'
  const d = new Date(dateStr)
  if (Number.isNaN(d.getTime())) return '—'
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

const DEFAULT_PREVIEW_LEN = 15

/** 从 trace.outputs 中取首段文本（聊天工作流助手回复等） */
function getOutputTextPreview(outputs: unknown, maxLen: number): string {
  if (!outputs || typeof outputs !== 'object') return ''
  const o = outputs as Record<string, unknown>
  const text = o.text ?? o.result ?? o.answer ?? o.response
  if (typeof text === 'string' && text.trim()) return text.trim().slice(0, maxLen) + (text.length > maxLen ? '…' : '')
  if (Array.isArray(text) && text[0] && typeof text[0] === 'string') return String(text[0]).slice(0, maxLen) + '…'
  return ''
}

interface TraceInputPreviewOptions {
  /** 聊天工作流：inputs 为空时用 outputs 或「对话」作为预览 */
  isChatWorkflow?: boolean
}

/** 列表用短预览（截断）。聊天工作流无 inputs 时显示 outputs 首句或「对话」 */
export function traceInputPreview(
  trace: ExecutionTrace,
  maxLen = DEFAULT_PREVIEW_LEN,
  options?: TraceInputPreviewOptions
): string {
  const inp = trace.inputs
  const parts: string[] = []
  if (inp && typeof inp === 'object') {
    for (const [k, v] of Object.entries(inp)) {
      if (k === 'system_prompt') continue
      const str = typeof v === 'object' ? JSON.stringify(v) : String(v ?? '')
      if (str.trim()) parts.push(str)
    }
  }
  const joined = parts.join(' ').replace(/\s+/g, ' ').trim()
  if (joined) return joined.length <= maxLen ? joined : joined.slice(0, maxLen) + '…'

  // Fall back to pre-computed inputPreview from list API
  if (trace.inputPreview) {
    return trace.inputPreview.length <= maxLen ? trace.inputPreview : trace.inputPreview.slice(0, maxLen) + '…'
  }

  if (options?.isChatWorkflow) {
    const outPreview = getOutputTextPreview(trace.outputs, maxLen)
    if (outPreview) return outPreview
    // Fall back to pre-computed outputPreview from list API
    if (trace.outputPreview) {
      return trace.outputPreview.length <= maxLen ? trace.outputPreview : trace.outputPreview.slice(0, maxLen) + '…'
    }
    return '对话'
  }

  return '—'
}

/** 详情用完整预览（每项 key: value，单值超长截断）。聊天工作流无 inputs 时可传 isChatWorkflow 显示 outputs */
export function traceInputPreviewFull(
  trace: ExecutionTrace,
  options?: { isChatWorkflow?: boolean }
): string {
  const inp = trace.inputs
  const parts: string[] = []
  if (inp && typeof inp === 'object') {
    for (const [k, v] of Object.entries(inp)) {
      if (k === 'system_prompt') continue
      const str = typeof v === 'object' ? JSON.stringify(v) : String(v ?? '')
      parts.push(str.length > 80 ? `${k}: ${str.slice(0, 80)}…` : `${k}: ${str}`)
    }
  }
  if (parts.length) return parts.join('\n')
  // Fall back to pre-computed inputPreview from list API
  if (trace.inputPreview) return trace.inputPreview
  if (options?.isChatWorkflow) {
    if (trace.outputs) {
      const text = (trace.outputs as Record<string, unknown>)?.text ?? (trace.outputs as Record<string, unknown>)?.result
      if (typeof text === 'string' && text.trim()) return `回复: ${text.length > 80 ? text.slice(0, 80) + '…' : text}`
    }
    // Fall back to pre-computed outputPreview from list API
    if (trace.outputPreview) return `回复: ${trace.outputPreview.length > 80 ? trace.outputPreview.slice(0, 80) + '…' : trace.outputPreview}`
  }
  return '(无)'
}
