<!--
  实训活跃度热力图：按日展示执行次数，GitHub 风格。
  数据：dailyStats[] { date: 'yyyy-MM-dd', count, ... }
-->
<template>
  <div class="contribution-heatmap" role="img" :aria-label="ariaLabel">
    <div class="heatmap-legend">
      <span class="legend-label">少</span>
      <span class="legend-cell level-0" />
      <span class="legend-cell level-1" />
      <span class="legend-cell level-2" />
      <span class="legend-cell level-3" />
      <span class="legend-cell level-4" />
      <span class="legend-label">多</span>
    </div>
    <div class="heatmap-grid" aria-hidden="true">
      <div
        v-for="(cell, idx) in gridCells"
        :key="idx"
        class="heatmap-cell"
        :class="`level-${cell.level}`"
        :title="`${cell.date}：${cell.count} 次`"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'

export interface DayStat {
  date: string
  count: number
  succeeded?: number
  failed?: number
  stopped?: number
}

const props = withDefaults(
  defineProps<{
    dailyStats?: DayStat[]
    /** 展示最近多少周，默认 12 */
    weeks?: number
  }>(),
  { dailyStats: () => [], weeks: 12 }
)

const DAYS_PER_WEEK = 7
const MAX_LEVEL = 4

const countByDate = computed(() => {
  const map = new Map<string, number>()
  for (const d of props.dailyStats || []) {
    const key = d.date && String(d.date).slice(0, 10)
    if (key) map.set(key, (map.get(key) ?? 0) + (d.count ?? 0))
  }
  return map
})

function formatLocalDate(date: Date): string {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, '0')
  const d = String(date.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

const maxCount = computed(() => {
  let max = 0
  countByDate.value.forEach(c => {
    if (c > max) max = c
  })
  return max || 1
})

function levelForCount(count: number): number {
  if (count <= 0) return 0
  if (maxCount.value <= 0) return 0
  const ratio = count / maxCount.value
  if (ratio <= 0.25) return 1
  if (ratio <= 0.5) return 2
  if (ratio <= 0.75) return 3
  return 4
}

/** 扁平化网格：从左到右为周（旧→新），每列从上到下为周日～周六，共 weeks*7 个格子 */
const gridCells = computed(() => {
  const weeks = props.weeks
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  const cells: Array<{ date: string; count: number; level: number }> = []
  for (let w = 0; w < weeks; w++) {
    for (let dow = 0; dow < DAYS_PER_WEEK; dow++) {
      const dayOffset = (weeks - 1 - w) * 7 + (6 - dow)
      const date = new Date(today)
      date.setDate(date.getDate() - dayOffset)
      const dateStr = formatLocalDate(date)
      const count = countByDate.value.get(dateStr) ?? 0
      cells.push({ date: dateStr, count, level: levelForCount(count) })
    }
  }
  return cells
})

const ariaLabel = computed(() => {
  const total = props.dailyStats?.reduce((s, d) => s + (d.count ?? 0), 0) ?? 0
  return `最近 ${props.weeks} 周实训活跃度，共 ${total} 次执行`
})
</script>

<style scoped>
.contribution-heatmap {
  --heatmap-empty: var(--heatmap-empty, #e8ecf0);
  --heatmap-level-1: var(--heatmap-level-1, #b8e6d5);
  --heatmap-level-2: var(--heatmap-level-2, #6dd4b4);
  --heatmap-level-3: var(--heatmap-level-3, #2eb88a);
  --heatmap-level-4: var(--heatmap-level-4, #00B578);
  font-size: 12px;
  color: var(--text-color-secondary, #5c6b7a);
  min-width: 225px;
  min-height: 120px;
}

.heatmap-legend {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-bottom: 8px;
  justify-content: flex-end;
}

.legend-label {
  font-size: 11px;
}

.legend-cell {
  width: 12px;
  height: 12px;
  border-radius: 2px;
  flex-shrink: 0;
}

.legend-cell.level-0 { background: var(--heatmap-empty); }
.legend-cell.level-1 { background: var(--heatmap-level-1); }
.legend-cell.level-2 { background: var(--heatmap-level-2); }
.legend-cell.level-3 { background: var(--heatmap-level-3); }
.legend-cell.level-4 { background: var(--heatmap-level-4); }

/* 固定网格：12 列 x 7 行，格子尺寸固定，保证始终可见 */
.heatmap-grid {
  display: grid;
  grid-template-columns: repeat(12, 14px);
  grid-template-rows: repeat(7, 14px);
  gap: 3px;
  width: min-content;
  min-width: calc(12 * 14px + 11 * 3px);
  min-height: calc(7 * 14px + 6 * 3px);
}

.heatmap-cell {
  width: 14px;
  height: 14px;
  border-radius: 2px;
  background: var(--heatmap-empty);
  flex-shrink: 0;
}

.heatmap-cell.level-0 { background: var(--heatmap-empty); }
.heatmap-cell.level-1 { background: var(--heatmap-level-1); }
.heatmap-cell.level-2 { background: var(--heatmap-level-2); }
.heatmap-cell.level-3 { background: var(--heatmap-level-3); }
.heatmap-cell.level-4 { background: var(--heatmap-level-4); }
</style>
