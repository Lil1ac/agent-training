/**
 * 执行记录解析用纯函数：是否有节点步骤、parsedLogs 摘要、解析步骤列表，供 experiment-analysis / execution-trace 统一使用。
 */
import type { ExecutionTrace, ParsedStep } from '@/types'

/** 是否包含 node_finished 步骤 */
export function hasNodeSteps(trace: ExecutionTrace | null | undefined): boolean {
  const raw = trace?.parsedLogs
  if (!raw) return false
  try {
    const obj = typeof raw === 'string' ? JSON.parse(raw) : raw
    const steps = obj?.steps
    if (!Array.isArray(steps)) return false
    return steps.some((s: { event?: string }) => s.event === 'node_finished')
  } catch {
    return false
  }
}

/** 从 parsedLogs 取 summary（total_tokens、cost 等） */
export function getSummaryFromParsedLogs(parsed: unknown): Record<string, unknown> | null {
  if (!parsed) return null
  try {
    const obj = typeof parsed === 'string' ? JSON.parse(parsed) : parsed
    return obj?.summary && typeof obj.summary === 'object' ? (obj.summary as Record<string, unknown>) : null
  } catch {
    return null
  }
}

/** 从 trace.parsedLogs 解析出 event === 'node_finished' 的 steps 数组 */
export function parseNodeSteps(trace: ExecutionTrace | null | undefined): ParsedStep[] {
  const raw = trace?.parsedLogs
  if (!raw) return []
  try {
    const obj = typeof raw === 'string' ? JSON.parse(raw) : raw
    const steps = obj?.steps as ParsedStep[] | undefined
    if (!Array.isArray(steps)) return []
    return steps.filter((s) => s.event === 'node_finished')
  } catch {
    return []
  }
}

/** 从 parsedLogs 解析为底部执行流用的 logEntries（仅 step 条目） */
export type LogEntryStep = { type: 'step'; step: Record<string, unknown> }

export function parseTraceToLogEntries(parsedLogs: unknown): LogEntryStep[] {
  if (!parsedLogs) return []
  try {
    const obj = typeof parsedLogs === 'string' ? JSON.parse(parsedLogs) : parsedLogs
    const steps = (obj?.steps as Array<Record<string, unknown>>) ?? []
    return steps.filter((s) => s?.node_id != null).map((step) => ({ type: 'step' as const, step }))
  } catch {
    return []
  }
}
