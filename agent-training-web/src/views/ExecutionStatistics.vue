<!--
  执行统计（教师端）：Agent 实训演练数据汇总。
  路由：/workspace/statistics
-->
<template>
  <div class="exec-stats">
    <header class="exec-stats__head">
      <div class="exec-stats__title-row">
        <h1 class="exec-stats__title">执行统计</h1>
        <el-input
          v-model="searchKeyword"
          placeholder="按任务名称筛选"
          clearable
          class="exec-stats__search"
          @input="applyFilter"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>
      </div>
      <p class="exec-stats__desc">查看各任务演练次数、成功率与耗时，便于评估实训效果。</p>
    </header>

    <div v-loading="loading" class="exec-stats__body">
      <template v-if="!loading && filteredTasks.length > 0">
        <!-- 核心指标 -->
        <section class="metrics" aria-label="核心指标">
          <div class="metrics__item">
            <span class="metrics__value">{{ aggregateTotal }}</span>
            <span class="metrics__label">总演练次数</span>
          </div>
          <div class="metrics__item">
            <span class="metrics__value">{{ aggregateSuccessRateText }}</span>
            <span class="metrics__label">整体成功率</span>
          </div>
          <div class="metrics__item">
            <span class="metrics__value">{{ aggregateAvgDurationText }}</span>
            <span class="metrics__label">平均耗时</span>
          </div>
          <div class="metrics__item">
            <span class="metrics__value">{{ filteredTasks.length }}</span>
            <span class="metrics__label">任务数</span>
          </div>
        </section>

        <!-- 图表区 -->
        <section class="charts">
          <div class="charts__main">
            <div class="chart">
              <h3 class="chart__title">近 14 天演练量</h3>
              <div class="chart__body">
                <v-chart v-if="dailyStats.length" class="chart__echart" :option="trendOption" autoresize />
                <el-empty v-else description="暂无数据" :image-size="48" class="chart__empty" />
              </div>
            </div>
          </div>
          <div class="charts__sub">
            <div class="chart">
              <h3 class="chart__title">执行结果分布</h3>
              <div class="chart__body chart__body--short">
                <v-chart class="chart__echart" :option="resultPieOption" autoresize />
              </div>
            </div>
            <div class="chart">
              <h3 class="chart__title">演练模式</h3>
              <div class="chart__body chart__body--short">
                <v-chart v-if="modePieData.length" class="chart__echart" :option="modePieOption" autoresize />
                <el-empty v-else description="暂无数据" :image-size="40" class="chart__empty" />
              </div>
            </div>
          </div>
          <div class="charts__main">
            <div class="chart">
              <h3 class="chart__title">各任务演练次数</h3>
              <div class="chart__body">
                <v-chart class="chart__echart" :option="taskBarOption" autoresize />
              </div>
            </div>
          </div>
        </section>

        <!-- 任务明细表 -->
        <section class="task-table-wrap">
          <h3 class="task-table-wrap__title">任务明细</h3>
          <div class="task-table-scroll">
            <table class="task-table" role="table">
              <thead>
                <tr>
                  <th>任务名称</th>
                  <th>难度</th>
                  <th class="num">演练次数</th>
                  <th class="num">成功</th>
                  <th class="num">失败</th>
                  <th class="num">停止</th>
                  <th class="num">成功率</th>
                  <th class="num">平均耗时</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="task in filteredTasks" :key="task.id">
                  <td class="task-name-cell">
                    <span :title="task.name">{{ task.name || task.id }}</span>
                  </td>
                  <td>
                    <span class="difficulty">{{ difficultyLabel(task.difficulty ?? '') }}</span>
                  </td>
                  <td class="num">{{ statsMap.get(task.id)?.total ?? 0 }}</td>
                  <td class="num success">{{ statsMap.get(task.id)?.succeeded ?? 0 }}</td>
                  <td class="num failed">{{ statsMap.get(task.id)?.failed ?? 0 }}</td>
                  <td class="num">{{ statsMap.get(task.id)?.stopped ?? 0 }}</td>
                  <td class="num">{{ taskSuccessRateText(task.id) }}</td>
                  <td class="num">{{ formatDurationMs(statsMap.get(task.id)?.avgDurationMs ?? 0) }}</td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>
      </template>
      <el-empty
        v-else-if="!loading && filteredTasks.length === 0"
        description="暂无任务或未匹配到任务，发布任务后学生端的演练数据将在此统计"
        :image-size="72"
        class="exec-stats__empty"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, computed } from 'vue'
import { Search } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import executionTraceApi from '@/api/executionTraceApi'
import type { Task } from '@/api/types'
import { formatDurationMs } from '@/utils/executionTraceFormat'
import { use } from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'
import { BarChart, LineChart, PieChart } from 'echarts/charts'
import { TooltipComponent, LegendComponent, GridComponent, GraphicComponent } from 'echarts/components'
import VChart from 'vue-echarts'

use([CanvasRenderer, BarChart, LineChart, PieChart, TooltipComponent, LegendComponent, GridComponent, GraphicComponent])

interface TaskStats {
  total: number
  succeeded: number
  failed: number
  stopped: number
  avgDurationMs?: number
  satisfiedCount?: number
}

const loading = ref(false)
const tasks = ref<Task[]>([])
const statsMap = ref<Map<string, TaskStats>>(new Map())
const searchKeyword = ref('')
const filteredTasks = ref<Task[]>([])
const dailyStats = ref<Array<{ date: string; count: number; succeeded: number; failed: number; stopped: number }>>([])
const statsByMode = ref<{ standard: number; experiment: number }>({ standard: 0, experiment: 0 })

function difficultyLabel(d: string) {
  const s = (d || '').toString().toLowerCase()
  if (s === 'easy') return '基础'
  if (s === 'medium') return '进阶'
  if (s === 'hard') return '高阶'
  return d || '—'
}

function applyFilter() {
  const kw = (searchKeyword.value || '').trim().toLowerCase()
  if (!kw) {
    filteredTasks.value = [...tasks.value]
    return
  }
  filteredTasks.value = tasks.value.filter(t => (t.name || '').toLowerCase().includes(kw))
}

const aggregateTotal = computed(() => {
  let n = 0
  filteredTasks.value.forEach(t => {
    const s = statsMap.value.get(t.id)
    if (s) n += s.total
  })
  return n
})

const aggregateSuccessRateText = computed(() => {
  let succeeded = 0
  let finished = 0
  filteredTasks.value.forEach(t => {
    const s = statsMap.value.get(t.id)
    if (s) {
      succeeded += s.succeeded
      finished += s.succeeded + s.failed + s.stopped
    }
  })
  if (finished === 0) return '—'
  return `${((succeeded / finished) * 100).toFixed(1)}%`
})

const aggregateAvgDurationText = computed(() => {
  let sum = 0
  let cnt = 0
  filteredTasks.value.forEach(t => {
    const s = statsMap.value.get(t.id)
    if (s?.avgDurationMs != null) {
      sum += s.avgDurationMs * (s.total || 0)
      cnt += s.total || 0
    }
  })
  if (cnt === 0) return '—'
  return formatDurationMs(sum / cnt)
})

function taskSuccessRateText(taskId: string) {
  const s = statsMap.value.get(taskId)
  if (!s) return '—'
  const finished = s.succeeded + s.failed + s.stopped
  if (finished === 0) return '—'
  return `${((s.succeeded / finished) * 100).toFixed(1)}%`
}

// 近 14 天演练量
const trendOption = computed(() => {
  const list = dailyStats.value
  const dates = list.map(d => d.date.slice(5))
  const counts = list.map(d => d.count)
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: 40, right: 24, bottom: 28, top: 16, containLabel: true },
    xAxis: { type: 'category', data: dates, boundaryGap: false },
    yAxis: { type: 'value' },
    series: [{
      name: '演练次数',
      type: 'line',
      data: counts,
      smooth: true,
      symbol: 'circle',
      symbolSize: 6,
      itemStyle: { color: '#00b578' },
      areaStyle: { color: 'rgba(0, 181, 120, 0.12)' }
    }]
  }
})

// 执行结果分布（成功/失败/停止）
const resultPieOption = computed(() => {
  let succeeded = 0, failed = 0, stopped = 0
  filteredTasks.value.forEach(t => {
    const s = statsMap.value.get(t.id)
    if (s) {
      succeeded += s.succeeded
      failed += s.failed
      stopped += s.stopped
    }
  })
  const data = [
    { value: succeeded, name: '成功', itemStyle: { color: '#00b578' } },
    { value: failed, name: '失败', itemStyle: { color: '#d93025' } },
    { value: stopped, name: '停止', itemStyle: { color: '#8c8c8c' } }
  ].filter(d => d.value > 0)
  return {
    tooltip: { trigger: 'item' },
    legend: { orient: 'horizontal', bottom: 0 },
    graphic: data.length === 0 ? [{ type: 'text', left: 'center', top: 'middle', style: { text: '暂无数据', fontSize: 13, fill: '#8c8c8c' } }] : undefined,
    series: [{
      name: '结果',
      type: 'pie',
      radius: ['40%', '68%'],
      center: ['50%', '45%'],
      label: { show: data.length > 0, formatter: '{b}: {c}' },
      data
    }]
  }
})

const modePieData = computed(() => {
  const s = statsByMode.value.standard
  const e = statsByMode.value.experiment
  if (s + e === 0) return []
  return [
    { value: s, name: '标准演练', itemStyle: { color: '#00b578' } },
    { value: e, name: '自由实验', itemStyle: { color: '#1890ff' } }
  ].filter(d => d.value > 0)
})

const modePieOption = computed(() => ({
  tooltip: { trigger: 'item' },
  legend: { orient: 'horizontal', bottom: 0 },
  series: [{ name: '模式', type: 'pie', radius: ['40%', '68%'], center: ['50%', '45%'], data: modePieData.value }]
}))

// 各任务演练次数
const taskBarOption = computed(() => {
  const list = filteredTasks.value
  const names = list.map(t => (t.name || t.id).length > 12 ? (t.name || t.id).slice(0, 11) + '…' : (t.name || t.id))
  const counts = list.map(t => statsMap.value.get(t.id)?.total ?? 0)
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: 48, right: 24, bottom: 24, top: 16, containLabel: true },
    xAxis: { type: 'category', data: names, axisLabel: { rotate: 28 } },
    yAxis: { type: 'value' },
    series: [{ type: 'bar', data: counts, itemStyle: { color: '#00b578' } }]
  }
})

async function loadDailyStats() {
  try {
    const to = new Date()
    const from = new Date(to)
    from.setDate(from.getDate() - 13)
    const fromStr = from.toISOString().slice(0, 10)
    const toStr = to.toISOString().slice(0, 10)
    const res = await executionTraceApi.getStatsDaily({ from: fromStr, to: toStr })
    dailyStats.value = res ?? []
  } catch {
    dailyStats.value = []
  }
}

async function loadTasksAndStats() {
  loading.value = true
  try {
    const list = await taskApi.getAllTasks()
    tasks.value = list || []
    filteredTasks.value = [...tasks.value]
    statsMap.value = new Map()
    if (!tasks.value.length) {
      await loadDailyStats()
      return
    }
    await Promise.all(
      tasks.value.map(async task => {
        try {
          const stats = await executionTraceApi.getStats(task.id)
          statsMap.value.set(task.id, { ...stats })
        } catch {
          statsMap.value.set(task.id, { total: 0, succeeded: 0, failed: 0, stopped: 0 })
        }
      })
    )
    statsMap.value = new Map(statsMap.value)
    await loadDailyStats()
    try {
      const modeRes = await executionTraceApi.getStatsByMode({})
      statsByMode.value = modeRes ?? { standard: 0, experiment: 0 }
    } catch {
      statsByMode.value = { standard: 0, experiment: 0 }
    }
  } catch (e) {
    console.error('加载执行统计失败', e)
  } finally {
    loading.value = false
  }
}

onMounted(loadTasksAndStats)
</script>

<style scoped>
.exec-stats {
  --st-primary: #00b578;
  --st-text: #1a1d21;
  --st-muted: #5c6370;
  --st-border: #e3e6e9;
  --st-bg: #fff;
  --st-bg-page: #f2f4f6;
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--st-bg-page);
  font-family: 'Fira Sans', -apple-system, BlinkMacSystemFont, sans-serif;
}

.exec-stats__head {
  flex-shrink: 0;
  padding: 20px 0 16px;
  border-bottom: 1px solid var(--st-border);
  margin-bottom: 20px;
}

.exec-stats__title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 6px;
}

.exec-stats__title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--st-text);
  letter-spacing: -0.02em;
}

.exec-stats__search {
  width: 220px;
}

.exec-stats__search :deep(.el-input__wrapper) {
  border-radius: 6px;
  border: 1px solid var(--st-border);
  box-shadow: none;
}

.exec-stats__search :deep(.el-input__wrapper.is-focus) {
  border-color: var(--st-primary);
  box-shadow: 0 0 0 2px rgba(0, 181, 120, 0.15);
}

.exec-stats__desc {
  margin: 0;
  font-size: 13px;
  color: var(--st-muted);
  line-height: 1.45;
}

.exec-stats__body {
  flex: 1;
  min-height: 0;
  overflow: auto;
}

.exec-stats__empty {
  padding: 48px 0;
}

/* 核心指标 */
.metrics {
  display: flex;
  gap: 24px;
  margin-bottom: 24px;
  padding: 16px 20px;
  background: var(--st-bg);
  border: 1px solid var(--st-border);
  border-radius: 8px;
}

.metrics__item {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.metrics__value {
  font-size: 22px;
  font-weight: 700;
  color: var(--st-text);
  font-variant-numeric: tabular-nums;
  letter-spacing: -0.02em;
}

.metrics__label {
  font-size: 12px;
  color: var(--st-muted);
}

/* 图表 */
.charts {
  display: flex;
  flex-direction: column;
  gap: 20px;
  margin-bottom: 24px;
}

.charts__main {
  background: var(--st-bg);
  border: 1px solid var(--st-border);
  border-radius: 8px;
  padding: 16px 20px;
}

.charts__sub {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
}

.chart {
  background: var(--st-bg);
  border: 1px solid var(--st-border);
  border-radius: 8px;
  padding: 16px 20px;
}

.chart__title {
  margin: 0 0 12px;
  font-size: 14px;
  font-weight: 600;
  color: var(--st-text);
  padding-left: 0;
  border-left: none;
}

.chart__body {
  height: 240px;
}

.chart__body--short {
  height: 200px;
}

.chart__echart {
  width: 100%;
  height: 100%;
}

.chart__empty {
  padding: 16px 0;
}

/* 任务明细表 */
.task-table-wrap {
  background: var(--st-bg);
  border: 1px solid var(--st-border);
  border-radius: 8px;
  padding: 16px 20px;
  margin-bottom: 24px;
}

.task-table-wrap__title {
  margin: 0 0 12px;
  font-size: 14px;
  font-weight: 600;
  color: var(--st-text);
}

.task-table-scroll {
  overflow-x: auto;
}

.task-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.task-table th,
.task-table td {
  padding: 10px 12px;
  text-align: left;
  border-bottom: 1px solid var(--st-border);
}

.task-table th {
  font-weight: 600;
  color: var(--st-muted);
  background: var(--st-bg-page);
}

.task-table th.num,
.task-table td.num {
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.task-table tbody tr:hover {
  background: var(--st-bg-page);
}

.task-name-cell span {
  display: inline-block;
  max-width: 240px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.difficulty {
  color: var(--st-muted);
}

.task-table .success {
  color: var(--st-primary);
  font-weight: 600;
}

.task-table .failed {
  color: #d93025;
  font-weight: 600;
}

@media (max-width: 768px) {
  .metrics {
    flex-wrap: wrap;
    gap: 16px;
  }
  .charts__sub {
    grid-template-columns: 1fr;
  }
}
</style>
