<template>
  <div class="dashboard-bar">
    <div class="dashboard-bar__item">
      <span class="dashboard-bar__value">{{ stats?.todayCount ?? '—' }}</span>
      <span class="dashboard-bar__label">今日运行</span>
    </div>
    <div class="dashboard-bar__divider" />
    <div class="dashboard-bar__item">
      <span class="dashboard-bar__value dashboard-bar__value--accent">{{ successRateText }}</span>
      <span class="dashboard-bar__label">运行成功率</span>
    </div>
    <div class="dashboard-bar__divider" />
    <div class="dashboard-bar__item">
      <span class="dashboard-bar__value">{{ avgDurationText }}</span>
      <span class="dashboard-bar__label">平均耗时</span>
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
  if (r == null) return '—'
  return `${(r * 100).toFixed(1)}%`
})

const avgDurationText = computed(() => {
  const ms = props.stats?.avgDurationMs
  if (ms == null) return '—'
  if (ms < 1000) return `${Math.round(ms)} ms`
  return `${(ms / 1000).toFixed(2)} s`
})
</script>

<style scoped>
.dashboard-bar {
  display: flex;
  align-items: center;
  gap: 0;
  flex-wrap: wrap;
}

.dashboard-bar__item {
  display: flex;
  flex-direction: column-reverse;
  gap: 4px;
  padding: 0 20px;
}

.dashboard-bar__item:first-child {
  padding-left: 0;
}

.dashboard-bar__value {
  font-size: 20px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  color: var(--text-color);
  line-height: 1.2;
}

.dashboard-bar__value--accent {
  color: var(--student-accent);
}

.dashboard-bar__label {
  font-size: 12px;
  color: var(--text-color-secondary);
  line-height: 1.3;
}

.dashboard-bar__divider {
  width: 1px;
  height: 32px;
  background: var(--card-border);
  flex-shrink: 0;
}

@media (max-width: 600px) {
  .dashboard-bar {
    justify-content: space-between;
    gap: 8px;
  }
  .dashboard-bar__item { padding: 0; }
  .dashboard-bar__value { font-size: 17px; white-space: nowrap; }
  .dashboard-bar__divider { display: none; }
}
</style>
