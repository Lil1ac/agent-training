import { ref, computed, type Ref } from 'vue'
import executionTraceApi from '@/api/executionTraceApi'
import { parseTraceToLogEntries } from '@/utils/executionTraceParse'
import type { ExecutionTrace } from '@/api/types'

export type LogEntryStep = { type: 'step'; step: Record<string, unknown> }

/**
 * 标准演练页「运行记录」与「选中历史 trace」逻辑：列表、详情、从 trace 推导的 logEntries 与节点执行数据。
 */
export function useStandardTrainingTraceHistory(taskId: string, currentUserId: Ref<string>) {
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
    if (!currentUserId.value) return
    try {
      traceListLoading.value = true
      const res = await executionTraceApi.getExecutionTraceList({
        userId: currentUserId.value,
        taskId,
        page: tracePage.value,
        size: tracePageSize.value
      })
      traceList.value = res?.list ?? []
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

  const openRunDetail = (trace: ExecutionTrace) => {
    selectedTraceForDetail.value = trace
    runDetailData.value = null
    detailTrace.value = null
    runDetailLoading.value = true
    Promise.all([
      executionTraceApi.getExecutionTraceById(trace.id),
      trace?.runId && taskId ? executionTraceApi.getRunDetail(taskId, trace.runId) : Promise.resolve(null)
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
    fillInputsFromTrace
  }
}
