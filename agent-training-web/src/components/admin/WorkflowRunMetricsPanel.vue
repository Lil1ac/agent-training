<template>
  <section class="run-metrics" aria-labelledby="run-metrics-heading">
    <div class="run-metrics-header">
      <div>
        <h2 id="run-metrics-heading">工作流运行监控</h2>
        <p v-if="failed" role="status">暂时无法读取指标，请稍后重试。</p>
        <p v-else-if="updatedAt" class="metrics-live">自动刷新 · 更新于 {{ updatedAt }}</p>
        <p v-else>正在读取指标…</p>
      </div>
      <el-button class="metrics-refresh" :icon="Refresh" :disabled="loading" @click="refresh">刷新</el-button>
    </div>
    <dl class="run-metrics-grid">
      <div v-for="metric in items" :key="metric.label" class="run-metric">
        <dt><el-icon aria-hidden="true"><component :is="metric.icon" /></el-icon>{{ metric.label }}</dt>
        <dd>{{ metric.value }}</dd>
      </div>
    </dl>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { Clock, DataLine, DocumentChecked, Refresh, Tickets } from '@element-plus/icons-vue'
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
    { label: '排队数', icon: Tickets, value: data?.queued ?? '—' },
    { label: '运行数', icon: DataLine, value: data?.running ?? '—' },
    { label: '待审计数', icon: DocumentChecked, value: data?.auditPending ?? '—' },
    { label: '最久等待时间', icon: Clock, value: data ? waitingLabel(data.oldestWaitMs) : '—' }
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
  --monitor-line: color-mix(in srgb, var(--brand-on-solid) 17%, transparent);
  --monitor-secondary: color-mix(in srgb, var(--brand-on-solid) 85%, transparent);
  position: relative;
  isolation: isolate;
  overflow: hidden;
  padding: clamp(18px, 2.3vw, 30px);
  border-radius: var(--portal-radius);
  color: var(--brand-on-solid);
  background: var(--monitor-gradient);
  box-shadow: var(--portal-shadow);
}
.run-metrics::before {
  content: '';
  position: absolute;
  z-index: -1;
  inset: 0;
  pointer-events: none;
  background-image: radial-gradient(var(--monitor-line) 1px, transparent 1.4px);
  background-size: 16px 16px;
  mask-image: linear-gradient(125deg, transparent 37%, currentColor);
}
.run-metrics-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}
.run-metrics-header h2 { margin: 0; font-size: clamp(19px, 2vw, 24px); font-weight: 650; }
.run-metrics-header p {
  margin: 7px 0 0;
  font-size: 13px;
  color: var(--monitor-secondary);
  font-variant-numeric: tabular-nums;
  line-height: 1.6;
}
.metrics-live::before {
  content: '';
  display: inline-block;
  vertical-align: 2px;
  width: 7px;
  height: 7px;
  margin: 0 8px 0 3px;
  border-radius: 50%;
  background: var(--brand-mint);
  box-shadow: 0 0 0 4px color-mix(in srgb, var(--brand-mint) 12%, transparent);
}
.metrics-refresh {
  --el-button-bg-color: color-mix(in srgb, var(--brand-on-solid) 8%, transparent);
  --el-button-text-color: var(--brand-on-solid);
  --el-button-border-color: var(--monitor-line);
  --el-button-hover-bg-color: var(--brand-on-solid);
  --el-button-hover-text-color: var(--brand-solid);
  --el-button-hover-border-color: transparent;
  --el-button-disabled-bg-color: transparent;
  --el-button-disabled-text-color: var(--monitor-secondary);
  --el-button-disabled-border-color: var(--monitor-line);
}
.run-metrics-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 22px 18px;
  margin: 22px 0 0;
  padding-top: 20px;
  border-top: 1px solid var(--monitor-line);
}
.run-metric { min-width: 0; }
.run-metric dt {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 13px;
  color: var(--monitor-secondary);
}
.run-metric dt .el-icon { font-size: 16px; }
.run-metric dd {
  margin: 8px 0 0;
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
