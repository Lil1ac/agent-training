/**
 * 执行记录解析用纯函数：是否有节点步骤、parsedLogs 摘要、解析步骤列表，供 experiment-analysis / execution-trace 统一使用。
 */
import type { ExecutionTrace, ParsedStep } from '@/types'

/** 层级时间轴：普通步骤、循环组或迭代组（循环/迭代占一项，内部分轮） */
export type TimelineItem =
  | { type: 'step'; step: ParsedStep }
  | { type: 'loop'; loopStep: ParsedStep; rounds: { roundIndex: number; steps: ParsedStep[] }[] }
  | { type: 'iteration'; iterationStep: ParsedStep; rounds: { roundIndex: number; steps: ParsedStep[] }[] }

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

/** 是否包含 node_finished 步骤 */
export function hasNodeSteps(trace: ExecutionTrace | null | undefined): boolean {
  const steps = parseParsedLogs(trace?.parsedLogs)?.steps
  if (!Array.isArray(steps)) return false
  return steps.some((s) => s.event === 'node_finished')
}

/** 从 parsedLogs 取 summary（total_tokens、cost、workflow_error 等） */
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

function getLoopIndex(step: ParsedStep): number {
  if (step.loop_index !== undefined) return Number(step.loop_index)
  const meta = step.execution_metadata as Record<string, unknown> | undefined
  return meta?.loop_index != null ? Number(meta.loop_index) : 0
}

function isLoopNodeStep(step: ParsedStep): boolean {
  return (step.node_type || '').toLowerCase() === 'loop'
}

function getIterationId(step: ParsedStep): string | undefined {
  if (step.iteration_id != null) return String(step.iteration_id)
  const meta = step.execution_metadata as Record<string, unknown> | undefined
  return meta?.iteration_id != null ? String(meta.iteration_id) : undefined
}

function getIterationIndex(step: ParsedStep): number {
  const meta = step.execution_metadata as Record<string, unknown> | undefined
  if (step.iteration_index !== undefined) return Number(step.iteration_index)
  return meta?.iteration_index != null ? Number(meta.iteration_index) : 0
}

function isIterationNodeStep(step: ParsedStep): boolean {
  return (step.node_type || '').toLowerCase() === 'iteration'
}

/**
 * 从步骤数组构建层级时间轴。
 * snapshot 表和 parsedLogs 的来源不同，但循环/迭代分组规则必须保持一致。
 */
export function buildTimelineFromSteps(steps: ParsedStep[]): TimelineItem[] {
  if (steps.length === 0) return []

  const items: TimelineItem[] = []
  let i = 0

  while (i < steps.length) {
    const step = steps[i]
    const loopId = step.loop_id != null ? String(step.loop_id) : undefined
    const iterationId = getIterationId(step)

    if (loopId) {
      const block: ParsedStep[] = []
      while (i < steps.length) {
        const s = steps[i]
        const inLoop = s.loop_id != null && String(s.loop_id) === loopId
        const isLoopStep = isLoopNodeStep(s) && s.node_id === loopId
        if (inLoop || isLoopStep) {
          block.push(s)
          i++
        } else {
          break
        }
      }

      const loopStep = block.find((s) => isLoopNodeStep(s) && s.node_id === loopId)
      const bodySteps = block.filter((s) => !(isLoopNodeStep(s) && s.node_id === loopId))

      const roundsMap = new Map<number, ParsedStep[]>()
      for (const s of bodySteps) {
        const idx = getLoopIndex(s)
        const list = roundsMap.get(idx) ?? []
        list.push(s)
        roundsMap.set(idx, list)
      }
      const rounds = Array.from(roundsMap.keys())
        .sort((a, b) => a - b)
        .map((roundIndex) => ({ roundIndex, steps: roundsMap.get(roundIndex)! }))

      const fallbackLoopStep: ParsedStep = loopStep ?? {
        ...bodySteps[0],
        node_id: loopId,
        node_type: 'loop',
        title: '循环'
      }
      items.push({ type: 'loop', loopStep: loopStep ?? fallbackLoopStep, rounds })
      continue
    }

    if (iterationId != null) {
      const block: ParsedStep[] = []
      while (i < steps.length) {
        const s = steps[i]
        const inIter = getIterationId(s) === iterationId
        const isIterStep = isIterationNodeStep(s) && s.node_id === iterationId
        if (inIter || isIterStep) {
          block.push(s)
          i++
        } else {
          break
        }
      }

      const iterationStep = block.find((s) => isIterationNodeStep(s) && s.node_id === iterationId)
      const bodySteps = block.filter((s) => !(isIterationNodeStep(s) && s.node_id === iterationId))

      const roundsMap = new Map<number, ParsedStep[]>()
      const iterIndexAuto = new Map<string, number>()
      for (const s of bodySteps) {
        const meta = s.execution_metadata as Record<string, unknown> | undefined
        const hasExplicitIndex = s.iteration_index !== undefined || (meta?.iteration_index != null)
        let idx = getIterationIndex(s)
        if (!hasExplicitIndex) {
          const key = `${String(s.node_id ?? '')}_${iterationId}`
          idx = iterIndexAuto.get(key) ?? 0
          iterIndexAuto.set(key, idx + 1)
        }
        const list = roundsMap.get(idx) ?? []
        list.push(s)
        roundsMap.set(idx, list)
      }
      const rounds = Array.from(roundsMap.keys())
        .sort((a, b) => a - b)
        .map((roundIndex) => ({ roundIndex, steps: roundsMap.get(roundIndex)! }))

      const fallbackIterationStep: ParsedStep = iterationStep ?? {
        ...bodySteps[0],
        node_id: iterationId,
        node_type: 'iteration',
        title: '迭代'
      }
      items.push({ type: 'iteration', iterationStep: iterationStep ?? fallbackIterationStep, rounds })
      continue
    }

    items.push({ type: 'step', step })
    i++
  }

  return items
}

/**
 * 解析为层级时间轴：顶层步骤 + 循环合并为一项（循环在时间轴上占一行，内部按轮次分组）。
 * 顺序为执行顺序：循环项出现在其首轮步骤的位置（循环先于子步骤展示）。
 */
export function parseNodeStepsHierarchical(trace: ExecutionTrace | null | undefined): TimelineItem[] {
  return buildTimelineFromSteps(parseNodeSteps(trace))
}

/** 底部执行流使用的 step 日志条目。 */
export type LogEntryStep = { type: 'step'; step: Record<string, unknown> }

/** 取 step 的执行顺序用于排序（index / created_at / at） */
function stepOrder(step: Record<string, unknown>): number {
  const idx = step.index
  if (typeof idx === 'number' && !Number.isNaN(idx)) return idx
  const created = step.created_at
  if (typeof created === 'number' && !Number.isNaN(created)) return created
  const at = step.at
  if (typeof at === 'number' && !Number.isNaN(at)) return at
  return 0
}

export function parseTraceToLogEntries(parsedLogs: unknown): LogEntryStep[] {
  const rawSteps = parseParsedLogs(parsedLogs)?.steps ?? []
  const steps = rawSteps
    .filter((s) => s?.node_id != null)
    .map((s) => s as Record<string, unknown>)
  const sortedSteps = [...steps].sort((a, b) => stepOrder(a) - stepOrder(b))

  // 按事件顺序推断 iteration_id（与 ExecutionLogStrip mergedNodes 一致）：
  // iteration_started 开启区间，iteration 容器的 node_finished 关闭区间，
  // 区间内的步骤若自身无 iteration_id 则继承当前迭代容器 id。
  let currentIterationId: string | null = null
  const enriched = sortedSteps.map((step) => {
    const nodeId = String(step.node_id ?? '')
    const execMeta = (step.execution_metadata as Record<string, unknown>) ?? {}
    const nodeType = String(step.node_type ?? '').toLowerCase()
    let iterId: string | undefined =
      step.iteration_id != null ? String(step.iteration_id) : (execMeta?.iteration_id != null ? String(execMeta.iteration_id) : undefined)

    const isIterationStart =
      step.event === 'iteration_started' ||
      (step.event === 'node_started' && nodeType === 'iteration' && !iterId)
    const isIterationContainerFinish =
      step.event === 'node_finished' && nodeType === 'iteration' && nodeId === currentIterationId

    if (isIterationStart) currentIterationId = nodeId
    if (iterId == null && currentIterationId != null && (nodeId !== currentIterationId || nodeType !== 'iteration')) {
      iterId = currentIterationId
    }

    let enrichedStep: Record<string, unknown> = step
    if (iterId != null && step.iteration_id == null) {
      enrichedStep = { ...step, iteration_id: iterId }
    }

    if (isIterationContainerFinish) currentIterationId = null
    return { type: 'step' as const, step: enrichedStep }
  })

  return enriched
}
