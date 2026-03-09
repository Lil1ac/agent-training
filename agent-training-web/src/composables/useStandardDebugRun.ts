/**
 * 标准演练「调试运行」单一状态源：断点、会话、暂停、单步/继续。
 * 与实训流程对齐，供 StandardTraining 与 WorkflowWorkbenchLayout 消费。
 */
import { ref, computed, nextTick, type Ref } from 'vue'
import { ElMessage } from 'element-plus'
import standardTrainingApi from '@/api/standardTrainingApi'

export interface UseStandardDebugRunOptions {
  /** 开始调试运行（由父组件构建 inputs 并调用 runDebugStream，composable 只负责置状态） */
  onStart: (breakpoints: string[]) => void
  appendLog: (message: string, logType?: 'info' | 'success' | 'error' | 'warning') => void
  canRun: Ref<boolean>
}

export interface StandardDebugRunWorkbench {
  sessionId: Ref<string | null>
  isPaused: Ref<boolean>
  pausedNodeId: Ref<string | null>
  pausedObservation: Ref<any>
  pausedNodeTitle: Ref<string | undefined>
  breakpoints: Ref<string[]>
  dialogVisible: Ref<boolean>
  runLoading: Ref<boolean>
  stepNextLoading: Ref<boolean>
  openDialog: () => void
  closeDialog: () => void
  setDialogVisible: (v: boolean) => void
  setBreakpoint: (nodeId: string, checked: boolean) => void
  startDebugRun: () => void
  resumeDebug: () => Promise<void>
  stepNextDebug: () => Promise<void>
  reset: () => void
  /** 供 handleSSEEvent 合并的 SSE 回调 */
  getSSEHandlers: () => {
    onDebugSession: (sessionId: string) => void
    onDebugPaused: (nodeId: string | null, observation: any) => void
    onDebugNodeStarted?: (nodeId: string, data: Record<string, any>) => void
  }
}

export function useStandardDebugRun(options: UseStandardDebugRunOptions): StandardDebugRunWorkbench {
  const { onStart, appendLog, canRun } = options

  const sessionId = ref<string | null>(null)
  const isPaused = ref(false)
  const pausedNodeId = ref<string | null>(null)
  const pausedObservation = ref<any>(null)
  const pausedNodeTitle = ref<string | undefined>(undefined)
  const breakpoints = ref<string[]>([])
  const dialogVisible = ref(false)
  const runLoading = ref(false)
  const stepNextLoading = ref(false)

  function setBreakpoint(nodeId: string, checked: boolean) {
    if (checked && !breakpoints.value.includes(nodeId)) breakpoints.value = [...breakpoints.value, nodeId]
    if (!checked) breakpoints.value = breakpoints.value.filter((id) => id !== nodeId)
  }

  function openDialog() {
    dialogVisible.value = true
  }

  function closeDialog() {
    dialogVisible.value = false
  }

  function setDialogVisible(v: boolean) {
    dialogVisible.value = v
  }

  function reset() {
    sessionId.value = null
    isPaused.value = false
    pausedNodeId.value = null
    pausedObservation.value = null
    pausedNodeTitle.value = undefined
    runLoading.value = false
    stepNextLoading.value = false
  }

  function getSSEHandlers() {
    return {
      onDebugSession: (sid: string) => {
        sessionId.value = sid || null
      },
      onDebugPaused: (nodeId: string | null, observation: any) => {
        isPaused.value = true
        pausedNodeId.value = nodeId
        pausedObservation.value = observation
        pausedNodeTitle.value =
          observation && typeof observation === 'object' && observation.title != null
            ? observation.title
            : undefined
        runLoading.value = false
        nextTick(() => {})
      },
      onDebugNodeStarted: (nodeId: string, data: Record<string, any>) => {
        if (!breakpoints.value.includes(nodeId)) return
        isPaused.value = true
        pausedNodeId.value = nodeId
        pausedObservation.value = null
        pausedNodeTitle.value = data?.title ?? undefined
        runLoading.value = false
        nextTick(() => {})
      }
    }
  }

  /** 由父组件在点击「开始调试」时调用；composable 只负责关对话框、置 loading、调用 onStart */
  function startDebugRun() {
    closeDialog()
    runLoading.value = true
    sessionId.value = null
    isPaused.value = false
    pausedNodeId.value = null
    pausedObservation.value = null
    pausedNodeTitle.value = undefined
    appendLog('开始调试运行（断点: ' + (breakpoints.value.length ? breakpoints.value.join(', ') : '无') + '）...', 'info')
    onStart([...breakpoints.value])
  }

  async function resumeDebug() {
    const sid = sessionId.value
    if (!sid) {
      ElMessage.warning('无调试会话')
      return
    }
    try {
      await standardTrainingApi.resumeDebug({ sessionId: sid })
      isPaused.value = false
      pausedNodeId.value = null
      pausedObservation.value = null
      pausedNodeTitle.value = undefined
      appendLog('已继续执行', 'info')
    } catch (e: any) {
      ElMessage.error(e?.message || '继续失败')
    }
  }

  async function stepNextDebug() {
    const sid = sessionId.value
    if (!sid) {
      if (!canRun.value) {
        ElMessage.warning('无法运行，请先完成必填输入后再试')
        return
      }
      appendLog('未在调试中，将先以无断点方式开始调试并执行到第一个节点后暂停', 'info')
      breakpoints.value = []
      runLoading.value = true
      sessionId.value = null
      isPaused.value = false
      pausedNodeId.value = null
      pausedObservation.value = null
      pausedNodeTitle.value = undefined
      appendLog('开始调试运行（无断点，执行到第一节点后暂停）...', 'info')
      onStart([])
      return
    }
    stepNextLoading.value = true
    try {
      await standardTrainingApi.stepNextDebug({ sessionId: sid })
      isPaused.value = false
      pausedNodeId.value = null
      pausedObservation.value = null
      pausedNodeTitle.value = undefined
      appendLog('已执行下一个节点，执行完成后会再次暂停', 'info')
      ElMessage.success('已发送，下一节点执行完成后会再次暂停')
    } catch (e: any) {
      const msg = e?.message || e?.response?.data?.message || '执行下一节点失败'
      ElMessage.error(msg)
      appendLog(`执行下一节点失败: ${msg}`, 'error')
    } finally {
      stepNextLoading.value = false
    }
  }

  return {
    sessionId,
    isPaused,
    pausedNodeId,
    pausedObservation,
    pausedNodeTitle,
    breakpoints,
    dialogVisible,
    runLoading,
    stepNextLoading,
    openDialog,
    closeDialog,
    setDialogVisible,
    setBreakpoint,
    startDebugRun,
    resumeDebug,
    stepNextDebug,
    reset,
    getSSEHandlers
  }
}
