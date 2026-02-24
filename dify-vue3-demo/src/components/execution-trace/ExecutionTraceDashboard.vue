<template>
  <div class="trace-dashboard">
    <div class="dashboard-metric">
      <span class="metric-value">{{ stats?.todayCount ?? '-' }}</span>
      <span class="metric-label">今日实验数</span>
    </div>
    <div class="dashboard-sep" />
    <div class="dashboard-metric">
      <span class="metric-value">{{ successRateText }}</span>
      <span class="metric-label">平均成功率</span>
    </div>
    <div class="dashboard-sep" />
    <div class="dashboard-metric">
      <span class="metric-value">{{ avgTokenTimeText }}</span>
      <span class="metric-label">平均 Token 耗时</span>
    </div>
    <div class="dashboard-sep" />
    <div class="dashboard-metric">
      <span class="metric-value">{{ stats?.satisfiedCount ?? '-' }}</span>
      <span class="metric-label">最佳 Prompt 标记数</span>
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
  display: flex;
  align-items: center;
  gap: 0;
  flex-wrap: wrap;
}

.dashboard-metric {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
}

.metric-value {
  font-size: 18px;
  font-weight: 700;
  font-family: 'JetBrains Mono', ui-monospace, monospace;
  color: #0f172a;
}

.metric-label {
  font-size: 12px;
  color: #64748b;
}

.dashboard-sep {
  width: 1px;
  height: 28px;
  background: #e2e8f0;
  margin: 0 20px;
}
</style>
