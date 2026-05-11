import { ref, computed, toValue, type Ref, type MaybeRefOrGetter } from 'vue'
import executionTraceApi from '@/api/executionTraceApi'
import { parseTraceToLogEntries } from '@/utils/executionTraceParse'
import type { ExecutionTrace } from '@/api/types'

export type LogEntryStep = { type: 'step'; step: Record<string, unknown> }

/**
 * 标准演练/自由实验「运行记录」与「选中历史 trace」逻辑：列表、详情、从 trace 推导的 logEntries。
 * taskId 可为 string 或 Ref/Computed，便于自由模式传入 currentTaskId。
 */
export function useStandardTrainingTraceHistory(taskId: MaybeRefOrGetter<string>, currentUserId: Ref<string>) {
  const traceList = ref<ExecutionTrace[]>([])
  const traceListLoading = ref(false)
  const traceTotal = ref(0)
  const tracePage = ref(1)
  const tracePageSize = ref(10)
  const selectedTraceForDetail = ref<ExecutionTrace | null>(null)
  const detailTrace = ref<ExecutionTrace | null>(null)
  const runDetailData = ref<any>(null)
  const runDetailLoading = ref(false)

  const nodeExecutionByNodeIdFromTrace = computed<Record<string, any>>(() => {
    const raw = detailTrace.value?.parsedLogs
    if (!raw) return {}
    try {
      const obj = typeof raw === 'string' ? JSON.parse(raw) : raw
      const steps = (obj?.steps as Array<{ event?: string; node_id?: string; [k: string]: unknown }>) ?? []
      const map: Record<string, any> = {}
      for (const s of steps) {
        if (s?.event === 'node_finished' && s.node_id) map[String(s.node_id)] = s
      }
      return map
    } catch {
      return {}
    }
  })

  const logEntriesFromTrace = computed<LogEntryStep[]>(() =>
    parseTraceToLogEntries(detailTrace.value?.parsedLogs)
  )

  const loadTraceList = async () => {
    const tid = toValue(taskId)
    if (!currentUserId.value || !tid) return
    try {
      traceListLoading.value = true
      const res = await executionTraceApi.getExecutionTraceList({
        userId: currentUserId.value,
        taskId: tid,
        page: tracePage.value,
        size: tracePageSize.value
      })
      traceList.value = res?.items ?? []
      traceTotal.value = res?.total ?? 0
    } catch (e) {
      traceList.value = []
      traceTotal.value = 0
    } finally {
      traceListLoading.value = false
    }
  }

  const onTracePageChange = (p: number) => {
    tracePage.value = p
    loadTraceList()
  }

  const clearDetailTrace = () => {
    detailTrace.value = null
    runDetailData.value = null
    selectedTraceForDetail.value = null
  }

  const openRunDetail = (trace: ExecutionTrace) => {
    const tid = toValue(taskId)
    selectedTraceForDetail.value = trace
    runDetailData.value = null
    detailTrace.value = null
    runDetailLoading.value = true
    Promise.all([
      executionTraceApi.getExecutionTraceById(trace.id),
      trace?.runId && tid ? executionTraceApi.getRunDetail(tid, trace.runId) : Promise.resolve(null)
    ])
      .then(([fullTrace, runDetail]) => {
        detailTrace.value = fullTrace ?? null
        runDetailData.value = runDetail
      })
      .catch(() => {
        detailTrace.value = null
        runDetailData.value = null
      })
      .finally(() => {
        runDetailLoading.value = false
      })
  }

  /** 用 trace 的 inputs 回填输入列表（需传入 inputList ref） */
  const fillInputsFromTrace = (trace: ExecutionTrace, inputListRef: Ref<{ key: string; value: string }[]>) => {
    const inp = trace.inputs
    if (!inp || typeof inp !== 'object') return
    const map = new Map(
      Object.entries(inp).map(([k, v]) => [k, typeof v === 'object' ? JSON.stringify(v) : String(v ?? '')])
    )
    inputListRef.value.forEach((p) => {
      if (map.has(p.key)) p.value = map.get(p.key)!
    })
  }

  return {
    traceList,
    traceListLoading,
    traceTotal,
    tracePage,
    tracePageSize,
    selectedTraceForDetail,
    detailTrace,
    runDetailData,
    runDetailLoading,
    nodeExecutionByNodeIdFromTrace,
    logEntriesFromTrace,
    loadTraceList,
    onTracePageChange,
    openRunDetail,
    clearDetailTrace,
    fillInputsFromTrace
  }
}
