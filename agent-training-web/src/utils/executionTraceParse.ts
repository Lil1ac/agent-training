/**
 * 执行记录解析用纯函数：是否有节点步骤、parsedLogs 摘要、解析步骤列表，供 experiment-analysis / execution-trace 统一使用。
 */
import type { ExecutionTrace, ParsedStep } from '@/types'

/** 层级时间轴：普通步骤、循环组或迭代组（循环/迭代占一项，内部分轮） */
export interface TimelineItem {
  type: 'step' | 'loop' | 'iteration'
  step: ParsedStep
  rounds: { roundIndex: number; steps: ParsedStep[] }[]
}

interface ParsedLogsObject {
  steps?: ParsedStep[]
  summary?: Record<string, unknown>
}

function parseParsedLogs(raw: unknown): ParsedLogsObject | null {
  if (!raw) return null
  try {
    const obj = typeof raw === 'string' ? JSON.parse(raw) : raw
    return obj && typeof obj === 'object' ? (obj as ParsedLogsObject) : null
  } catch {
    return null
  }
}

export function nativeInstance(meta: Record<string, unknown> | null | undefined): string | undefined {
  if (typeof meta?.instance === 'string' && meta.instance) return meta.instance
}

function instanceTitle(title: string, meta: Record<string, unknown> | null | undefined): string {
  if (nativeInstance(meta) && meta?.agent_step != null) {
    if (meta.agent_phase === 'model') return `${title} · 决策 ${meta.agent_step}`
    if (meta.observation_read) return title + ' · 回读 ' + meta.agent_step
    if (meta.agent_phase === 'tool') return `${title} · 工具 ${meta.agent_step}`
  }
  return title
}


/** 是否包含 node_finished 步骤 */
export function hasNodeSteps(trace: ExecutionTrace | null | undefined): boolean {
  const steps = parseParsedLogs(trace?.parsedLogs)?.steps
  if (!Array.isArray(steps)) return false
  return steps.some((s) => s.event === 'node_finished')
}

/** 从 parsedLogs 取 summary（total_tokens、workflow_error 等） */
export function getSummaryFromParsedLogs(parsed: unknown): Record<string, unknown> | null {
  return parseParsedLogs(parsed)?.summary ?? null
}

/** 从执行记录取 workflow_error（引擎返回的失败原因），供统计页等复用 */
export function getWorkflowErrorFromTrace(trace: ExecutionTrace | null | undefined): string | null {
  const summary = getSummaryFromParsedLogs(trace?.parsedLogs)
  const err = summary?.workflow_error
  return err != null && typeof err === 'string' ? err : null
}

/** 从 trace.parsedLogs 解析出 event === 'node_finished' 的 steps 数组 */
export function parseNodeSteps(trace: ExecutionTrace | null | undefined): ParsedStep[] {
  const steps = parseParsedLogs(trace?.parsedLogs)?.steps
  if (!Array.isArray(steps)) return []
  return steps.filter((s) => s.event === 'node_finished')
}

/** 按 node_id 建立 node_finished 快照索引，供执行流详情快速取节点结果。 */
export function getNodeExecutionByNodeIdFromParsedLogs(parsedLogs: unknown): Record<string, ParsedStep> {
  const steps = parseParsedLogs(parsedLogs)?.steps
  if (!Array.isArray(steps)) return {}
  const map: Record<string, ParsedStep> = {}
  for (const step of steps) {
    if (step?.event === 'node_finished' && step.node_id) map[String(step.node_id)] = step
  }
  return map
}

/** 从 parsedLogs 的步骤输入中提取第一个 system_prompt。 */
export function getSystemPromptFromParsedLogs(parsedLogs: unknown): string {
  const steps = parseParsedLogs(parsedLogs)?.steps
  if (!Array.isArray(steps)) return ''
  for (const step of steps) {
    const inputs = step?.inputs as Record<string, unknown> | undefined
    const systemPrompt = inputs?.system_prompt
    if (typeof systemPrompt === 'string') return systemPrompt
  }
  return ''
}

/** 每次模型决策、工具调用、循环体执行都有独立实例。终态覆盖开始事件，位置按首次出现保留。 */
function mergeNodeEvents(source: ParsedStep[]): ParsedStep[] {
  const instances = new Map<string, ParsedStep>()
  for (const step of source) {
    if (step.event !== 'node_started' && step.event !== 'node_finished') continue
    const key = nativeInstance(step.execution_metadata)
    if (!key || !step.node_id || instances.get(key)?.event === 'node_finished') continue
    instances.set(key, step.execution_metadata?.agent_phase
      ? { ...step, title: instanceTitle(step.title || 'Agent', step.execution_metadata) }
      : step)
  }
  return [...instances.values()]
}

/** 容器结果可能晚于子步骤到达。只用引擎给出的归属和轮次，不能从相邻事件推断并行顺序。 */
export function buildTimelineFromSteps(source: ParsedStep[], ended = false): TimelineItem[] {
  const items: TimelineItem[] = []
  const containers = new Map<string, TimelineItem>()
  for (const event of mergeNodeEvents(source)) {
    // 中途停止时可能只有开始事件。保留实际事件，并明确节点尚无结果。
    const step = ended && event.event === 'node_started' ? { ...event, status: 'unknown' } : event
    const meta = step.execution_metadata
    const owner = meta?.loop_id ?? meta?.iteration_id
    const kind = meta?.loop_id ? 'loop' : meta?.iteration_id ? 'iteration' : step.node_type
    if (kind !== 'loop' && kind !== 'iteration') {
      items.push({ type: 'step', step, rounds: [] })
      continue
    }
    const id = String(owner ?? step.node_id)
    let group = containers.get(id)
    if (!group) {
      // 首个子步骤出现时先显示容器，不借用子步骤的输出、耗时或成功状态。
      const header = { node_id: id, node_type: kind, event: 'node_started', status: ended ? 'unknown' : undefined, title: kind === 'loop' ? '循环' : '迭代' }
      group = { type: kind, step: header, rounds: [] }
      containers.set(id, group)
      items.push(group)
    }
    if (!owner) {
      group.step = step
      continue
    }
    const index = meta?.[kind + '_index']
    if (typeof index !== 'number') continue
    let round = group.rounds.find(r => r.roundIndex === index)
    if (!round) {
      round = { roundIndex: index, steps: [] }
      group.rounds.push(round)
    }
    round.steps.push(step)
  }
  for (const group of containers.values()) group.rounds.sort((a, b) => a.roundIndex - b.roundIndex)
  return items
}

/**
 * 解析为层级时间轴：顶层步骤 + 循环合并为一项（循环在时间轴上占一行，内部按轮次分组）。
 * 顺序为执行顺序：循环项出现在其首轮步骤的位置（循环先于子步骤展示）。
 */
export function parseNodeStepsHierarchical(trace: ExecutionTrace | null | undefined): TimelineItem[] {
  const steps = parseParsedLogs(trace?.parsedLogs)?.steps
  return Array.isArray(steps) ? buildTimelineFromSteps(steps, true) : []
}

/** 底部执行流使用的 step 日志条目。 */
export type LogEntryStep = { type: 'step'; step: Record<string, unknown> }

/** 审计数组已按提交顺序记录。画布下标无法表达并发分支和同一容器的多次执行。 */
export function parseTraceToLogEntries(parsedLogs: unknown): LogEntryStep[] {
  const steps = parseParsedLogs(parsedLogs)?.steps ?? []
  return steps.filter(s => s?.node_id != null).map(step => ({ type: 'step', step: { ...step } }))
}
