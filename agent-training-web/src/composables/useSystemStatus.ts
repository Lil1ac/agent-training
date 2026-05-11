import { ref, onScopeDispose } from 'vue'
import healthApi, { type SystemStatus } from '@/api/healthApi'

export function useSystemStatus() {
  const status = ref<SystemStatus | null>(null)
  const loading = ref(true)
  const error = ref<string | null>(null)

  let timer: ReturnType<typeof setInterval> | null = null

  async function refresh() {
    try {
      status.value = await healthApi.getStatus()
      error.value = null
    } catch (e: any) {
      error.value = e.message || '无法获取系统状态'
    } finally {
      loading.value = false
    }
  }

  function startPolling(intervalMs = 30_000) {
    refresh()
    timer = setInterval(refresh, intervalMs)
  }

  function stopPolling() {
    if (timer) {
      clearInterval(timer)
      timer = null
    }
  }

  onScopeDispose(stopPolling)

  return { status, loading, error, refresh, startPolling, stopPolling }
}
