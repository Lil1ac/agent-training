<!--
  GitHub 风格实训活跃度热力图：按日展示执行次数。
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
    <div class="heatmap-grid">
      <div
        v-for="(week, wi) in gridWeeks"
        :key="wi"
        class="heatmap-week"
      >
        <div
          v-for="(day, di) in week"
          :key="di"
          class="heatmap-cell"
          :class="`level-${day.level}`"
          :title="`${day.date}：${day.count} 次`"
        />
      </div>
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
  const day = String(date.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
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

/** 每列为一周（从旧到新），每行为星期几 0=Sun..6=Sat；使用本地日期与后端 yyyy-MM-dd 对齐 */
const gridWeeks = computed(() => {
  const weeks = props.weeks
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  const grid: Array<Array<{ date: string; count: number; level: number }>> = []
  for (let w = 0; w < weeks; w++) {
    const week: Array<{ date: string; count: number; level: number }> = []
    for (let dow = 0; dow < DAYS_PER_WEEK; dow++) {
      const dayOffset = (weeks - 1 - w) * 7 + (6 - dow)
      const date = new Date(today)
      date.setDate(date.getDate() - dayOffset)
      const dateStr = formatLocalDate(date)
      const count = countByDate.value.get(dateStr) ?? 0
      week.push({ date: dateStr, count, level: levelForCount(count) })
    }
    grid.push(week)
  }
  return grid
})

const ariaLabel = computed(() => {
  const total = props.dailyStats?.reduce((s, d) => s + (d.count ?? 0), 0) ?? 0
  return `最近 ${props.weeks} 周实训活跃度，共 ${total} 次执行`
})
</script>

<style scoped>
.contribution-heatmap {
  font-size: 12px;
  color: var(--text-color-secondary, #5c6b7a);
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
}

.heatmap-grid {
  display: flex;
  gap: 3px;
  flex-wrap: nowrap;
}

.heatmap-week {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.heatmap-cell {
  width: 12px;
  height: 12px;
  border-radius: 2px;
  background: var(--heatmap-empty, #ebedf0);
}

.heatmap-cell.level-0 {
  background: var(--heatmap-empty, #ebedf0);
}

.heatmap-cell.level-1 {
  background: #9be9a8;
}

.heatmap-cell.level-2 {
  background: #40c463;
}

.heatmap-cell.level-3 {
  background: #30a14e;
}

.heatmap-cell.level-4 {
  background: #216e39;
}
</style>
