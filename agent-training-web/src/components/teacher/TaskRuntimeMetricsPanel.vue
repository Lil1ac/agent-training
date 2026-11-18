<template>
  <section class="task-runtime" aria-labelledby="task-runtime-heading">
    <h2 id="task-runtime-heading">实时运行</h2>
    <p v-if="state === 'denied'" class="task-runtime__status" role="status">无权查看该任务的实时运行。</p>
    <p v-else-if="state === 'unavailable'" class="task-runtime__status" role="status">暂时无法读取实时数据，正在重试。</p>
    <dl v-if="state !== 'denied'" class="task-runtime__metrics" :aria-busy="state === 'loading'">
      <div>
        <dt>排队人数</dt>
        <dd>{{ metrics?.waiting ?? '—' }}</dd>
      </div>
      <div>
        <dt>运行人数</dt>
        <dd>{{ metrics?.running ?? '—' }}</dd>
      </div>
      <div>
        <dt>最久等待时间</dt>
        <dd>{{ oldestWait }}</dd>
      </div>
    </dl>
  </section>
</template>

<script setup lang="ts">
import { isAxiosError } from 'axios'
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import labApi, { type TaskRuntimeMetrics } from '@/api/labApi'
import { formatDurationMs } from '@/utils/executionTraceFormat'

const props = defineProps<{ taskId: string }>()
const metrics = ref<TaskRuntimeMetrics | null>(null)
const state = ref<'loading' | 'ready' | 'unavailable' | 'denied'>('loading')
const oldestWait = computed(() => {
  if (!metrics.value) return '—'
  const wait = metrics.value.oldestWaitMs
  return wait == null ? '无等待' : formatDurationMs(wait)
})

let timer: number | undefined
let request: AbortController | undefined
let mounted = false

async function refresh() {
  if (!mounted || document.hidden || request || state.value === 'denied') return
  const controller = new AbortController()
  request = controller
  try {
    const next = await labApi.getTaskRuntimeMetrics(props.taskId, controller.signal)
    if (controller.signal.aborted) return
    metrics.value = next
    state.value = 'ready'
  } catch (error) {
    if (controller.signal.aborted) return
    metrics.value = null
    state.value = isAxiosError(error) && error.response?.status === 403 ? 'denied' : 'unavailable'
  } finally {
    request = undefined
    // 每次读取结束后再开始计时，慢请求不会叠加。组件按任务 ID 重建，旧请求会被取消。
    if (mounted && !document.hidden && state.value !== 'denied') {
      const delay = controller.signal.aborted ? 0 : state.value === 'unavailable' ? 5000 : 2000
      timer = window.setTimeout(refresh, delay)
    }
  }
}

function onVisibilityChange() {
  window.clearTimeout(timer)
  if (document.hidden) request?.abort()
  else void refresh()
}

onMounted(() => {
  mounted = true
  document.addEventListener('visibilitychange', onVisibilityChange)
  void refresh()
})

onBeforeUnmount(() => {
  mounted = false
  document.removeEventListener('visibilitychange', onVisibilityChange)
  window.clearTimeout(timer)
  request?.abort()
})
</script>

<style scoped>
.task-runtime {
  padding: 14px 18px;
  border: 1px solid var(--card-border);
  border-radius: 10px;
  background: var(--card-bg);
  box-shadow: var(--card-shadow);
}

.task-runtime h2 {
  margin: 0;
  color: var(--text-color);
  font-size: 15px;
  font-weight: 650;
}

.task-runtime__metrics {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  margin: 12px 0 0;
}

.task-runtime__metrics dt,
.task-runtime__status {
  color: var(--text-color-secondary);
  font-size: 13px;
}

.task-runtime__metrics dd {
  margin: 4px 0 0;
  color: var(--text-color);
  font-size: 19px;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
}

.task-runtime__status {
  margin: 8px 0 0;
}
</style>
