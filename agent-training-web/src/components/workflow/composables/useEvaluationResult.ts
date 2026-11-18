import { onBeforeUnmount, ref, shallowRef, watch, type Ref } from 'vue'
import type { EvaluationResult, EvaluationStatus } from '@/api/labApi'

export const evaluationStatusLabels: Record<EvaluationStatus, string> = {
  DISABLED: '未启用判题',
  NOT_SUBMITTED: '待提交',
  PENDING: '等待判题',
  RUNNING: '判题中',
  PASSED: '评测通过',
  FAILED: '评测未通过',
  REVIEW_REQUIRED: '待复核'
}

export function evaluationTagType(status: EvaluationStatus) {
  if (status === 'PASSED') return 'success'
  if (status === 'FAILED') return 'danger'
  if (status === 'REVIEW_REQUIRED') return 'warning'
  return 'info'
}

export function useEvaluationResult<T extends EvaluationResult>(
  key: Readonly<Ref<string>>,
  load: (id: string, signal: AbortSignal) => Promise<T>
) {
  const result = shallowRef<T | null>(null)
  const loading = ref(false)
  const loadFailed = ref(false)
  let active: AbortController | undefined
  let timer: ReturnType<typeof setTimeout> | undefined

  function cancel() {
    active?.abort()
    clearTimeout(timer)
  }

  async function refresh() {
    cancel()
    const id = key.value
    if (!id) return
    const request = new AbortController()
    active = request
    loading.value = true
    loadFailed.value = false
    const pollUntil = Date.now() + 90_000
    const poll = async () => {
      try {
        const data = await load(id, request.signal)
        if (request.signal.aborted || key.value !== id) return
        result.value = data
        // 状态查询按次串行，关页或切换交卷时终止旧轮询。
        if ((data.status === 'PENDING' || data.status === 'RUNNING') && Date.now() < pollUntil) {
          timer = setTimeout(() => void poll(), 1800)
        }
      } catch {
        if (!request.signal.aborted) loadFailed.value = true
      } finally {
        if (!request.signal.aborted) loading.value = false
      }
    }
    await poll()
  }

  watch(key, () => {
    cancel()
    result.value = null
    loading.value = false
    loadFailed.value = false
    void refresh()
  }, { immediate: true })
  onBeforeUnmount(cancel)

  return { result, loading, loadFailed, refresh }
}
