/**
 * 工作流 App 池组合逻辑：处理池不可用、排队等待、重试提示和轮询清理。
 * 供标准演练/自由实验运行前后复用，不直接提交工作流执行。
 */
import { ref, computed, type Ref, onUnmounted } from 'vue'
import workflowPoolApi from '@/api/workflowPoolApi'
import { POOL_ERROR_CODES, POOL_ERROR_CODE_SET } from '@/constants/poolErrorCodes'

export function isPoolUnavailableError(error: any): boolean {
  const raw = error?.code ?? error?.response?.data?.error?.code ?? error?.response?.data?.code
  const code = raw != null ? String(raw) : ''
  const msg = String(error?.message || '')
  return POOL_ERROR_CODE_SET.has(code) || /执行环境|app pool|workflow_pool/i.test(msg)
}

export function isPoolQueuedError(error: any): boolean {
  const raw = error?.code ?? error?.response?.data?.error?.code ?? error?.response?.data?.code
  return String(raw ?? '') === POOL_ERROR_CODES.APP_POOL_QUEUED
}

export function isWorkflowRunningError(error: any): boolean {
  const raw = error?.code ?? error?.response?.data?.error?.code ?? error?.response?.data?.code
  const code = raw != null ? String(raw) : ''
  const msg = String(error?.message || '')
  return code === 'workflow_running' || /已有正在运行|正在执行其他工作流/i.test(msg)
}

export function waitForPoolSlot(userId: string, timeoutMs = 70_000): Promise<void> {
  return new Promise((resolve, reject) => {
    const source = workflowPoolApi.subscribeQueue(userId)
    let settled = false
    let timer: number

    const finish = (complete: () => void) => {
      if (settled) return
      settled = true
      window.clearTimeout(timer)
      source.close()
      complete()
    }
    timer = window.setTimeout(() => {
      finish(() => reject(new Error('等待执行环境超时，请稍后重试')))
    }, timeoutMs)

    const onSlotAvailable = (event: MessageEvent) => {
      try {
        const payload = JSON.parse(event.data)
        if (payload?.type && payload.type !== 'slot_available') return
      } catch {
        // 后端当前返回 JSON；保留非 JSON 兼容，收到 slot_available 事件即视为可重试。
      }
      finish(resolve)
    }

    source.addEventListener('slot_available', onSlotAvailable)
    source.addEventListener('message', (event) => {
      try {
        const payload = JSON.parse(event.data)
        if (payload?.type === 'slot_available') onSlotAvailable(event)
      } catch {
        // ignore ready/non-json messages
      }
    })
    source.onerror = () => finish(() => reject(new Error('排队通知连接断开，请稍后重试')))
  })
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
