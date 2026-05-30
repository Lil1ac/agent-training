/**
 * 执行分析运行历史组合逻辑：统一处理注入态/本地态的历史抽屉、详情和对比选择。
 * 供标准演练和工作台复用，避免页面直接管理运行记录状态。
 */
import { ref, computed, inject, type Ref } from 'vue'
import type { ExecutionTrace } from '@/api/types'
import { useStandardTrainingTraceHistory } from '@/components/experiment-analysis/composables/useStandardTrainingTraceHistory'

export interface InputParam {
  key: string
  value: any
  fixedKey?: boolean
  label?: string
  required?: boolean
  controlType?: 'text-input' | 'paragraph' | 'select' | 'number' | 'checkbox' | 'json_object'
  options?: string[]
}

/**
 * 统一管理运行历史抽屉的 injected vs local 状态。
 */
export function useRunHistory(taskId: Ref<string>, currentUserId: Ref<string>) {
  const injectedRunHistory = inject<{
    runHistoryDrawerVisible: Ref<boolean>
    setRunHistoryDrawerVisible: (v: boolean) => void
    clearDetailTrace: () => void
    traceList: Ref<any[]>
    traceListLoading: Ref<boolean>
    traceTotal: Ref<number>
    tracePage: Ref<number>
    tracePageSize: Ref<number>
    detailTrace: Ref<any>
    runDetailData: Ref<any>
    loadTraceList: () => Promise<void>
    onTracePageChange: (p: number) => void
    openRunDetail: (trace: any) => void
    createFillInputsFromTraceAndCloseDrawer: (inputListRef: Ref<{ key: string; value: any }[]>) => (trace: any) => void
    selectedTraceIdsForCompare: Ref<Set<string>>
    compareTraces: Ref<[any, any] | null>
    compareTracesLoading: Ref<boolean>
    feedbackLoading: Ref<boolean>
    toggleTraceForCompare: (trace: any, selected: boolean) => void
    openCompareFromHistory: () => Promise<void>
    onSetFeedback: (traceId: string, feedback: 'satisfied' | 'unsatisfied') => Promise<void>
  }>('workbenchRunHistory')

  // ---- local state ----

  const localDrawerVisible = ref(false)

  const {
    traceList: localTraceList,
    traceListLoading: localTraceListLoading,
    traceTotal: localTraceTotal,
    tracePage: localTracePage,
    tracePageSize: localTracePageSize,
    selectedTraceForDetail: localSelectedTraceForDetail,
    detailTrace: localDetailTrace,
    runDetailData: localRunDetailData,
    runDetailLoading: localRunDetailLoading,
    nodeExecutionByNodeIdFromTrace: localNodeExecutionByNodeIdFromTrace,
    logEntriesFromTrace: localLogEntriesFromTrace,
    loadTraceList: localLoadTraceList,
    onTracePageChange: localOnTracePageChange,
    openRunDetail: localOpenRunDetail,
    fillInputsFromTrace: localFillInputsFromTrace
  } = useStandardTrainingTraceHistory(taskId, currentUserId)

  const localSelectedTraceIdsForCompare = ref<Set<string>>(new Set())
  const localCompareTraces = ref<[ExecutionTrace, ExecutionTrace] | null>(null)
  const localCompareTracesLoading = ref(false)
  const localFeedbackLoading = ref(false)

  function localClearDetailTrace() {
    localDetailTrace.value = null
    localSelectedTraceForDetail.value = null
  }

  async function localOpenCompareFromHistory() {
    const set = localSelectedTraceIdsForCompare.value
    if (set.size !== 2) return
    const [id1, id2] = Array.from(set)
    const t1 = localTraceList.value.find((t: any) => t.id === id1)
    const t2 = localTraceList.value.find((t: any) => t.id === id2)
    if (!t1 || !t2) return
    localCompareTraces.value = null
    localCompareTracesLoading.value = true
    try {
      const { default: executionTraceApi } = await import('@/api/executionTraceApi')
      const [full1, full2] = await Promise.all([
        executionTraceApi.getExecutionTraceById(t1.id),
        executionTraceApi.getExecutionTraceById(t2.id)
      ])
      localCompareTraces.value = [full1, full2]
    } catch (e) {
      localCompareTraces.value = [t1, t2]
    } finally {
      localCompareTracesLoading.value = false
    }
  }

  function localToggleTraceForCompare(trace: ExecutionTrace, selected: boolean) {
    const set = new Set(localSelectedTraceIdsForCompare.value)
    if (selected) {
      if (set.size >= 2) return
      set.add(trace.id)
    } else set.delete(trace.id)
    localSelectedTraceIdsForCompare.value = set
    if (set.size === 2) localOpenCompareFromHistory()
  }

  async function localOnSetFeedback(traceId: string, feedback: 'satisfied' | 'unsatisfied') {
    localFeedbackLoading.value = true
    try {
      const { default: executionTraceApi } = await import('@/api/executionTraceApi')
      const next = localDetailTrace.value?.id === traceId && localDetailTrace.value?.feedback === feedback ? null : feedback
      await executionTraceApi.updateFeedback(traceId, next)
      if (localDetailTrace.value?.id === traceId) localDetailTrace.value = { ...localDetailTrace.value, feedback: next ?? undefined }
    } finally {
      localFeedbackLoading.value = false
    }
  }

  // ---- unified accessors ----

  const drawerVisible = computed({
    get: () => injectedRunHistory ? injectedRunHistory.runHistoryDrawerVisible.value : localDrawerVisible.value,
    set: (v) => injectedRunHistory ? injectedRunHistory.setRunHistoryDrawerVisible(v) : (localDrawerVisible.value = v)
  })

  const traceList = computed(() => injectedRunHistory?.traceList.value ?? localTraceList.value)
  const traceListLoading = computed(() => injectedRunHistory?.traceListLoading.value ?? localTraceListLoading.value)
  const traceTotal = computed(() => injectedRunHistory?.traceTotal.value ?? localTraceTotal.value)
  const tracePage = computed(() => injectedRunHistory?.tracePage.value ?? localTracePage.value)
  const tracePageSize = computed(() => injectedRunHistory?.tracePageSize.value ?? localTracePageSize.value)
  const detailTrace = computed(() => injectedRunHistory?.detailTrace.value ?? localDetailTrace.value)
  const runDetailData = computed(() => injectedRunHistory?.runDetailData.value ?? localRunDetailData.value)

  const loadTraceList = () => (injectedRunHistory ? injectedRunHistory.loadTraceList() : localLoadTraceList())
  const onTracePageChange = (p: number) => (injectedRunHistory ? injectedRunHistory.onTracePageChange(p) : localOnTracePageChange(p))
  const openRunDetail = (t: any) => (injectedRunHistory ? injectedRunHistory.openRunDetail(t) : localOpenRunDetail(t))
  const clearDetailTrace = () => (injectedRunHistory ? injectedRunHistory.clearDetailTrace() : localClearDetailTrace())

  const selectedTraceIdsForCompare = injectedRunHistory ? injectedRunHistory.selectedTraceIdsForCompare : localSelectedTraceIdsForCompare
  const compareTraces = injectedRunHistory ? injectedRunHistory.compareTraces : localCompareTraces
  const compareTracesLoading = injectedRunHistory ? injectedRunHistory.compareTracesLoading : localCompareTracesLoading
  const feedbackLoading = injectedRunHistory ? injectedRunHistory.feedbackLoading : localFeedbackLoading
  const runDetailLoading = injectedRunHistory ? (injectedRunHistory as any).runDetailLoading : localRunDetailLoading
  const nodeExecutionByNodeIdFromTrace = injectedRunHistory ? (injectedRunHistory as any).nodeExecutionByNodeIdFromTrace : localNodeExecutionByNodeIdFromTrace
  const logEntriesFromTrace = computed(() => (injectedRunHistory ? (injectedRunHistory as any).logEntriesFromTrace?.value : localLogEntriesFromTrace.value) ?? [])

  const detailTraceRef = injectedRunHistory ? injectedRunHistory.detailTrace : localDetailTrace
  const runDetailDataRef = injectedRunHistory ? injectedRunHistory.runDetailData : localRunDetailData
  const selectedTraceForDetailRef = injectedRunHistory ? (injectedRunHistory as any).selectedTraceForDetail : localSelectedTraceForDetail
  const tracePageRef = injectedRunHistory ? injectedRunHistory.tracePage : localTracePage

  const toggleTraceForCompare = (trace: ExecutionTrace, selected: boolean) =>
    injectedRunHistory ? injectedRunHistory.toggleTraceForCompare(trace, selected) : localToggleTraceForCompare(trace, selected)

  const openCompareFromHistory = () => (injectedRunHistory ? injectedRunHistory.openCompareFromHistory() : localOpenCompareFromHistory())

  const onSetFeedback = (traceId: string, feedback: 'satisfied' | 'unsatisfied') =>
    injectedRunHistory ? injectedRunHistory.onSetFeedback(traceId, feedback) : localOnSetFeedback(traceId, feedback)

  function createFillInputsFromTraceAndCloseDrawer(inputListRef: Ref<{ key: string; value: any }[]>) {
    if (injectedRunHistory) {
      return injectedRunHistory.createFillInputsFromTraceAndCloseDrawer(inputListRef)
    }
    return (trace: ExecutionTrace) => {
      localFillInputsFromTrace(trace, inputListRef)
      localDrawerVisible.value = false
    }
  }

  return {
    drawerVisible,
    traceList, traceListLoading, traceTotal, tracePage, tracePageSize,
    detailTrace, runDetailData, detailTraceRef, runDetailDataRef,
    selectedTraceForDetailRef, tracePageRef,
    loadTraceList, onTracePageChange, openRunDetail, clearDetailTrace,
    selectedTraceIdsForCompare, compareTraces, compareTracesLoading,
    feedbackLoading, runDetailLoading,
    nodeExecutionByNodeIdFromTrace, logEntriesFromTrace,
    toggleTraceForCompare, onSetFeedback, openCompareFromHistory,
    createFillInputsFromTraceAndCloseDrawer
  }
}
