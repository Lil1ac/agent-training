<template>
  <section class="run-metrics" aria-labelledby="run-metrics-heading">
    <div class="run-metrics-header">
      <div>
        <h2 id="run-metrics-heading">工作流运行监控</h2>
        <p v-if="failed" role="status">暂时无法读取指标，请稍后重试。</p>
        <p v-else-if="updatedAt">自动刷新 · 最后更新 {{ updatedAt }}</p>
        <p v-else>正在读取指标…</p>
      </div>
      <el-button class="metrics-refresh" :icon="Refresh" :disabled="loading" @click="refresh">刷新</el-button>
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
    { label: '排队数', value: data?.queued ?? '—' },
    { label: '运行数', value: data?.running ?? '—' },
    { label: '待审计数', value: data?.auditPending ?? '—' },
    { label: '最久等待时间', value: data ? waitingLabel(data.oldestWaitMs) : '—' }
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
  padding: clamp(18px, 2.3vw, 28px);
  border-radius: 16px;
  color: var(--workbench-on-accent);
  background: var(--student-accent);
}
.run-metrics-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}
.run-metrics-header h2 { margin: 0; font-size: clamp(19px, 2vw, 24px); font-weight: 650; }
.run-metrics-header p { margin: 5px 0 0; font-size: 13px; line-height: 1.5; }
.metrics-refresh {
  --el-button-bg-color: transparent;
  --el-button-text-color: var(--workbench-on-accent);
  --el-button-border-color: color-mix(in srgb, currentColor 50%, transparent);
  --el-button-hover-bg-color: var(--workbench-on-accent);
  --el-button-hover-text-color: var(--student-accent);
  --el-button-hover-border-color: transparent;
}
.run-metrics-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 22px 18px;
  margin: 22px 0 0;
  padding-top: 20px;
  border-top: 1px solid color-mix(in srgb, currentColor 27%, transparent);
}
.run-metric { min-width: 0; }
.run-metric dt { font-size: 13px; }
.run-metric dd {
  margin: 5px 0 0;
  font-size: clamp(23px, 2.7vw, 34px);
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  line-height: 1.2;
  overflow-wrap: anywhere;
}
@media (max-width: 690px) {
  .run-metrics-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
</style>
