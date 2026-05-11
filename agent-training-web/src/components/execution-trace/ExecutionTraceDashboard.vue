<template>
  <div class="trace-dashboard">
    <div class="dashboard-metric">
      <span class="metric-value">{{ stats?.todayCount ?? '-' }}</span>
      <span class="metric-label">今日执行</span>
    </div>
    <div class="dashboard-sep" />
    <div class="dashboard-metric">
      <span class="metric-value">{{ successRateText }}</span>
      <span class="metric-label">平均成功率</span>
    </div>
    <div class="dashboard-sep" />
    <div class="dashboard-metric">
      <span class="metric-value">{{ avgTokenTimeText }}</span>
      <span class="metric-label">平均耗时</span>
    </div>
    <div class="dashboard-sep" />
    <div class="dashboard-metric">
      <span class="metric-value">{{ stats?.satisfiedCount ?? '-' }}</span>
      <span class="metric-label">满意标记</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { DashboardStatsResponse } from '@/api/executionTraceApi'

const props = defineProps<{
  stats: DashboardStatsResponse | null
}>()

const successRateText = computed(() => {
  const r = props.stats?.successRate
  if (r == null) return '-'
  return `${(r * 100).toFixed(1)}%`
})

const avgTokenTimeText = computed(() => {
  const ms = props.stats?.avgDurationMs
  if (ms == null) return '-'
  if (ms < 1000) return `${Math.round(ms)} ms`
  return `${(ms / 1000).toFixed(2)} s`
})
</script>

<style scoped>
.trace-dashboard {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
}

.dashboard-metric {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  min-width: 0;
}

.metric-value {
  font-size: 16px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  color: var(--panel-text);
  line-height: 1.2;
}

.metric-label {
  font-size: 11px;
  color: var(--panel-muted);
  line-height: 1.25;
}

.dashboard-sep {
  display: none;
}

@media (max-width: 760px) {
  .trace-dashboard {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
