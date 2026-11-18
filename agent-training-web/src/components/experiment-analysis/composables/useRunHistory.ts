/**
 * 执行分析运行历史组合逻辑：统一处理注入态/本地态的历史抽屉和详情。
 * 供标准演练和工作台复用，避免页面直接管理运行记录状态。
 */
import { ref, computed, inject, type Ref } from 'vue'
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
    loadTraceList: () => Promise<void>
    onTracePageChange: (p: number) => void
    openRunDetail: (trace: any) => void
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
    nodeExecutionByNodeIdFromTrace: localNodeExecutionByNodeIdFromTrace,
    logEntriesFromTrace: localLogEntriesFromTrace,
    loadTraceList: localLoadTraceList,
    onTracePageChange: localOnTracePageChange,
    openRunDetail: localOpenRunDetail
  } = useStandardTrainingTraceHistory(taskId, currentUserId)

  function localClearDetailTrace() {
    localDetailTrace.value = null
    localSelectedTraceForDetail.value = null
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

  const loadTraceList = () => (injectedRunHistory ? injectedRunHistory.loadTraceList() : localLoadTraceList())
  const onTracePageChange = (p: number) => (injectedRunHistory ? injectedRunHistory.onTracePageChange(p) : localOnTracePageChange(p))
  const openRunDetail = (t: any) => (injectedRunHistory ? injectedRunHistory.openRunDetail(t) : localOpenRunDetail(t))
  const clearDetailTrace = () => (injectedRunHistory ? injectedRunHistory.clearDetailTrace() : localClearDetailTrace())

  const nodeExecutionByNodeIdFromTrace = injectedRunHistory ? (injectedRunHistory as any).nodeExecutionByNodeIdFromTrace : localNodeExecutionByNodeIdFromTrace
  const logEntriesFromTrace = computed(() => (injectedRunHistory ? (injectedRunHistory as any).logEntriesFromTrace?.value : localLogEntriesFromTrace.value) ?? [])

  const detailTraceRef = injectedRunHistory ? injectedRunHistory.detailTrace : localDetailTrace
  const selectedTraceForDetailRef = injectedRunHistory ? (injectedRunHistory as any).selectedTraceForDetail : localSelectedTraceForDetail

  return {
    drawerVisible,
    traceList, traceListLoading, traceTotal, tracePage, tracePageSize,
    detailTrace, detailTraceRef,
    selectedTraceForDetailRef,
    loadTraceList, onTracePageChange, openRunDetail, clearDetailTrace,
    nodeExecutionByNodeIdFromTrace, logEntriesFromTrace
  }
}
