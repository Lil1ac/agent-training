<template>
  <div class="dashboard-bar">
    <div class="dashboard-bar__item">
      <span class="dashboard-bar__value">{{ stats?.todayCount ?? '-' }}</span>
      <span class="dashboard-bar__label">今日执行</span>
    </div>
    <div class="dashboard-bar__divider" />
    <div class="dashboard-bar__item">
      <span class="dashboard-bar__value dashboard-bar__value--accent">{{ successRateText }}</span>
      <span class="dashboard-bar__label">平均成功率</span>
    </div>
    <div class="dashboard-bar__divider" />
    <div class="dashboard-bar__item">
      <span class="dashboard-bar__value">{{ avgTokenTimeText }}</span>
      <span class="dashboard-bar__label">平均耗时</span>
    </div>
    <div class="dashboard-bar__divider" />
    <div class="dashboard-bar__item">
      <span class="dashboard-bar__value">{{ stats?.satisfiedCount ?? '-' }}</span>
      <span class="dashboard-bar__label">满意标记</span>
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
.dashboard-bar {
  display: flex;
  align-items: center;
  gap: 0;
}

.dashboard-bar__item {
  display: flex;
  flex-direction: column;
  gap: 1px;
  padding: 0 20px;
}

.dashboard-bar__item:first-child {
  padding-left: 4px;
}

.dashboard-bar__value {
  font-size: 16px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  color: var(--text-color);
  line-height: 1.2;
}

.dashboard-bar__value--accent {
  color: var(--el-color-primary);
}

.dashboard-bar__label {
  font-size: 11px;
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
    flex-wrap: wrap;
    gap: 8px 0;
  }

  .dashboard-bar__item {
    flex: 0 0 50%;
    padding: 4px 8px;
  }

  .dashboard-bar__divider {
    display: none;
  }
}
</style>
