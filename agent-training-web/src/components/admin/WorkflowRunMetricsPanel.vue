<template>
  <section class="run-metrics" aria-labelledby="run-metrics-heading">
    <div class="run-metrics-header">
      <div>
        <h2 id="run-metrics-heading">工作流运行情况</h2>
        <p v-if="failed" role="status">暂时无法读取指标，请稍后重试。</p>
        <p v-else-if="updatedAt" class="metrics-live">自动刷新 · {{ updatedAt }}</p>
        <p v-else>正在读取指标…</p>
      </div>
      <el-button :icon="Refresh" :disabled="loading" @click="refresh">刷新</el-button>
    </div>
    <dl class="run-metrics-grid">
      <div v-for="metric in items" :key="metric.label" class="run-metric">
        <dt>{{ metric.label }}</dt>
        <dd>{{ metric.value }}</dd>
      </div>
    </dl>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import adminApi, { type WorkflowRunMetrics } from '@/api/adminApi'

const metrics = ref<WorkflowRunMetrics | null>(null)
const updatedAt = ref('')
const failed = ref(false)
const loading = ref(false)
let timer: number | undefined
let request: AbortController | undefined
let mounted = false

function waitingLabel(value: number | null) {
  if (value === null) return '无等待'
  if (value < 1000) return `${value} 毫秒`
  if (value < 60_000) return `${(value / 1000).toFixed(1)} 秒`
  return `${Math.floor(value / 60_000)} 分 ${Math.floor((value % 60_000) / 1000)} 秒`
}

const items = computed(() => {
  const data = metrics.value
  return [
    { label: '排队中', value: data?.queued ?? '—' },
    { label: '运行中', value: data?.running ?? '—' },
    { label: '待审计', value: data?.auditPending ?? '—' },
    { label: '最长等待', value: data ? waitingLabel(data.oldestWaitMs) : '—' }
  ]
})

async function refresh() {
  window.clearTimeout(timer)
  if (!mounted || document.hidden || request) return
  const controller = new AbortController()
  request = controller
  loading.value = true
  try {
    const next = await adminApi.workflowRunMetrics(controller.signal)
    if (controller.signal.aborted) return
    metrics.value = next
    updatedAt.value = new Date().toLocaleTimeString('zh-CN', { hour12: false })
    failed.value = false
  } catch {
    if (controller.signal.aborted) return
    metrics.value = null
    updatedAt.value = ''
    failed.value = true
  } finally {
    request = undefined
    loading.value = false
    // 本次请求结束后再安排下一次，网络慢时也不会堆叠请求。
    if (mounted && !document.hidden) timer = window.setTimeout(refresh, failed.value ? 5000 : 1000)
  }
}

function onVisibilityChange() {
  if (document.hidden) {
    window.clearTimeout(timer)
    request?.abort()
  } else {
    void refresh()
  }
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
.run-metrics {
  padding: 18px clamp(16px, 2vw, 24px);
  border: 1px solid var(--student-border);
  border-radius: var(--portal-radius);
  background: var(--student-surface);
  box-shadow: var(--portal-shadow);
  font-variant-numeric: tabular-nums;
}
.run-metrics-header, .run-metrics-header > div {
  display: flex;
  align-items: center;
  gap: 6px 16px;
}
.run-metrics-header { justify-content: space-between; }
.run-metrics-header > div { flex-wrap: wrap; }
.run-metrics-header h2 { margin: 0; font-size: 17px; }
.run-metrics-header p { margin: 0; color: var(--student-muted); font-size: 13px; }
.run-metrics-header [role="status"] { color: var(--status-fail-color); }
.metrics-live::before {
  content: '';
  display: inline-block;
  vertical-align: 2px;
  width: 6px;
  height: 6px;
  margin-right: 7px;
  border-radius: 50%;
  background: var(--status-success-color);
}
.run-metrics-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  row-gap: 18px;
  margin: 16px 0 2px;
  padding-top: 18px;
  border-top: 1px solid var(--portal-line);
}
.run-metric + .run-metric {
  padding-left: clamp(14px, 2vw, 24px);
  border-left: 1px solid var(--student-border);
}
.run-metric dt { font-size: 13px; color: var(--student-muted); }
.run-metric dd {
  margin: 6px 0 0;
  font: 600 clamp(21px, 2vw, 28px)/1.25 var(--font-display);
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}
@media (max-width: 690px) {
  .run-metrics-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .run-metric:nth-child(odd) { border: none; padding-left: 0; }
}
</style>
