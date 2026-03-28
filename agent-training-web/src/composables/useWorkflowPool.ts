import { ref, computed, type Ref, onUnmounted } from 'vue'
import workflowPoolApi from '@/api/workflowPoolApi'
import { POOL_ERROR_CODE_SET } from '@/constants/poolErrorCodes'

export function isPoolUnavailableError(error: any): boolean {
  const raw = error?.code ?? error?.response?.data?.error?.code ?? error?.response?.data?.code
  const code = raw != null ? String(raw) : ''
  const msg = String(error?.message || '')
  return POOL_ERROR_CODE_SET.has(code) || /执行环境|app pool|workflow_pool/i.test(msg)
}

export function isWorkflowRunningError(error: any): boolean {
  const raw = error?.code ?? error?.response?.data?.error?.code ?? error?.response?.data?.code
  const code = raw != null ? String(raw) : ''
  const msg = String(error?.message || '')
  return code === 'workflow_running' || /已有正在运行|正在执行其他工作流/i.test(msg)
}

export interface UseWorkflowPoolOptions {
  isChatWorkflow: Ref<boolean>
  pollIntervalMs?: number
}

export function useWorkflowPool(options: UseWorkflowPoolOptions) {
  const { isChatWorkflow, pollIntervalMs = 10000 } = options

  const poolLoadLevel = ref<'normal' | 'busy' | 'critical'>('normal')
  let poolPollTimer: ReturnType<typeof setInterval> | null = null

  const poolLoadLabel = computed(() => {
    if (poolLoadLevel.value === 'critical') return '执行环境繁忙'
    if (poolLoadLevel.value === 'busy') return '执行环境较忙'
    return '执行环境正常'
  })

  const poolLoadBadgeClass = computed(() => {
    if (poolLoadLevel.value === 'critical') return 'is-critical'
    if (poolLoadLevel.value === 'busy') return 'is-busy'
    return 'is-normal'
  })

  async function refreshPoolLoad() {
    try {
      const appMode = isChatWorkflow.value ? 'advanced-chat' : 'workflow'
      const stats = await workflowPoolApi.getStats(appMode)
      const s = stats?.[0]
      if (!s) return
      const total = (s.idleCount || 0) + (s.busyCount || 0)
      if (total <= 0) {
        poolLoadLevel.value = 'normal'
        return
      }
      const idleRatio = s.idleCount / total
      poolLoadLevel.value = idleRatio < 0.2 ? 'critical' : idleRatio < 0.5 ? 'busy' : 'normal'
    } catch {
      // ignore
    }
  }

  function startPolling() {
    stopPolling()
    poolPollTimer = setInterval(() => { void refreshPoolLoad() }, pollIntervalMs)
  }

  function stopPolling() {
    if (poolPollTimer) {
      clearInterval(poolPollTimer)
      poolPollTimer = null
    }
  }

  onUnmounted(stopPolling)

  return {
    poolLoadLevel,
    poolLoadLabel,
    poolLoadBadgeClass,
    refreshPoolLoad,
    startPolling,
    stopPolling
  }
}
