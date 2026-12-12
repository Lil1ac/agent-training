/**
 * 标准演练 Trace 历史组合逻辑：分页加载执行记录、详情与反馈数据。
 * 面向标准演练审计视图，不处理自由实验实时执行流。
 */
import { ref, computed, toValue, type MaybeRefOrGetter, type Ref } from 'vue'
import executionTraceApi from '@/api/executionTraceApi'
import { getNodeExecutionByNodeIdFromParsedLogs, parseTraceToLogEntries } from '@/utils/executionTraceParse'
import type { LogEntryStep } from '@/utils/executionTraceParse'
import type { ExecutionTrace } from '@/api/types'

export function useStandardTrainingTraceHistory(taskId: MaybeRefOrGetter<string>, currentUserId: Ref<string>) {
  const traceList = ref<ExecutionTrace[]>([])
  const traceListLoading = ref(false)
  const traceTotal = ref(0)
  const tracePage = ref(1)
  const tracePageSize = ref(10)
  const selectedTraceForDetail = ref<ExecutionTrace | null>(null)
  const detailTrace = ref<ExecutionTrace | null>(null)

  const nodeExecutionByNodeIdFromTrace = computed(() =>
    getNodeExecutionByNodeIdFromParsedLogs(detailTrace.value?.parsedLogs)
  )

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
    selectedTraceForDetail.value = null
  }

  const openRunDetail = (trace: ExecutionTrace) => {
    selectedTraceForDetail.value = trace
    detailTrace.value = null
    executionTraceApi.getExecutionTraceById(trace.id)
      .then((fullTrace) => {
        // 快速切换记录或返回列表后，较早的响应不应重新打开旧详情。
        if (selectedTraceForDetail.value?.id === trace.id) detailTrace.value = fullTrace ?? null
      })
      .catch(() => {
        if (selectedTraceForDetail.value?.id === trace.id) detailTrace.value = null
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
    nodeExecutionByNodeIdFromTrace,
    logEntriesFromTrace,
    loadTraceList,
    onTracePageChange,
    openRunDetail,
    clearDetailTrace
  }
}
