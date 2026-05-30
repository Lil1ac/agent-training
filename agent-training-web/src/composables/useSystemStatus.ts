/**
 * 全局系统状态轮询组合逻辑：定时读取健康状态并在作用域销毁时停止轮询。
 * 供设置菜单等全局入口展示后端运行状态。
 */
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
