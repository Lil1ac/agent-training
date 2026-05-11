<!--
  执行统计（教师端）：Agent 实训演练数据汇总。
  路由：/workspace/statistics
-->
<template>
  <div class="exec-stats">
    <header class="exec-stats__head">
      <div class="exec-stats__headline">
        <div>
          <h1 class="exec-stats__title">执行统计</h1>
          <p class="exec-stats__desc">按任务查看演练量、成功率、耗时和模式分布，快速定位需要关注的训练内容。</p>
        </div>
        <div class="exec-stats__actions">
          <span v-if="lastLoadedAt" class="exec-stats__updated">更新于 {{ lastLoadedAt }}</span>
          <el-button :loading="loading" @click="loadTasksAndStats">
            <el-icon><Refresh /></el-icon>
            刷新
          </el-button>
        </div>
      </div>

      <section class="filter-panel" aria-label="统计筛选">
        <el-input
          v-model="searchKeyword"
          placeholder="搜索任务名称、描述或标签"
          clearable
          class="filter-control filter-control--search"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>
        <el-select v-model="selectedTaskId" clearable filterable placeholder="全部任务" class="filter-control">
          <el-option v-for="task in tasks" :key="task.id" :label="task.name || task.id" :value="task.id" />
        </el-select>
        <el-select v-model="sortKey" class="filter-control filter-control--sort">
          <el-option label="按演练次数排序" value="total" />
          <el-option label="按成功率排序" value="successRate" />
          <el-option label="按平均耗时排序" value="avgDuration" />
          <el-option label="按任务名称排序" value="name" />
        </el-select>
      </section>
    </header>

    <div v-loading="loading" class="exec-stats__body">
      <template v-if="!loading && filteredTaskRows.length > 0">
        <section class="metrics" aria-label="核心指标">
          <article class="metric-card">
            <span class="metric-card__icon" aria-hidden="true"><el-icon><DataAnalysis /></el-icon></span>
            <div class="metric-card__main">
              <span class="metric-card__label">总演练次数</span>
              <strong class="metric-card__value">{{ aggregate.total.toLocaleString() }}</strong>
            </div>
            <span class="metric-card__hint">覆盖 {{ aggregate.activeTaskCount }} 个有数据任务</span>
          </article>
          <article class="metric-card metric-card--success">
            <span class="metric-card__icon" aria-hidden="true"><el-icon><CircleCheck /></el-icon></span>
            <div class="metric-card__main">
              <span class="metric-card__label">整体成功率</span>
              <strong class="metric-card__value">{{ aggregate.successRateText }}</strong>
            </div>
            <el-progress :percentage="aggregate.successRate" :show-text="false" class="metric-card__progress" />
          </article>
          <article class="metric-card">
            <span class="metric-card__icon" aria-hidden="true"><el-icon><Timer /></el-icon></span>
            <div class="metric-card__main">
              <span class="metric-card__label">平均耗时</span>
              <strong class="metric-card__value">{{ aggregate.avgDurationText }}</strong>
            </div>
            <span class="metric-card__hint">按任务执行量加权</span>
          </article>
          <article class="metric-card metric-card--risk">
            <span class="metric-card__icon" aria-hidden="true"><el-icon><Warning /></el-icon></span>
            <div class="metric-card__main">
              <span class="metric-card__label">待关注任务</span>
              <strong class="metric-card__value">{{ aggregate.attentionCount }}</strong>
            </div>
            <span class="metric-card__hint">有执行且成功率低于 60%</span>
          </article>
        </section>

        <section class="overview-grid" aria-label="图表概览">
          <article class="panel panel--wide">
            <div class="panel__head">
              <div>
                <h2 class="panel__title">近 14 天演练趋势</h2>
                <p class="panel__desc">用于判断班级练习节奏和任务发布后的参与变化。</p>
              </div>
            </div>
            <div class="chart-body chart-body--trend">
              <v-chart v-if="dailyStats.length" class="chart" :option="trendOption" autoresize />
              <el-empty v-else description="暂无趋势数据" :image-size="52" class="chart-empty" />
            </div>
          </article>

          <article class="panel">
            <div class="panel__head">
              <h2 class="panel__title">执行结果</h2>
            </div>
            <div class="chart-body">
              <v-chart class="chart" :option="resultPieOption" autoresize />
            </div>
          </article>

          <article class="panel">
            <div class="panel__head">
              <h2 class="panel__title">演练模式</h2>
            </div>
            <div class="chart-body">
              <v-chart v-if="modePieData.length" class="chart" :option="modePieOption" autoresize />
              <el-empty v-else description="暂无模式数据" :image-size="48" class="chart-empty" />
            </div>
          </article>

          <article class="panel panel--wide">
            <div class="panel__head">
              <div>
                <h2 class="panel__title">任务参与度排行</h2>
                <p class="panel__desc">展示当前筛选范围内执行量最高的任务。</p>
              </div>
            </div>
            <div class="chart-body chart-body--bar">
              <v-chart class="chart" :option="taskBarOption" autoresize />
            </div>
          </article>
        </section>

        <section class="insight-row" aria-label="关键洞察">
          <article class="insight-card">
            <span class="insight-card__label">最高参与</span>
            <strong class="insight-card__title">{{ topTask?.name || '暂无' }}</strong>
            <span class="insight-card__meta">{{ topTask ? `${topTask.total} 次演练` : '当前筛选范围无执行数据' }}</span>
          </article>
          <article class="insight-card">
            <span class="insight-card__label">需要排查</span>
            <strong class="insight-card__title">{{ attentionTask?.name || '暂无' }}</strong>
            <span class="insight-card__meta">{{ attentionTask ? `成功率 ${formatRate(attentionTask)}` : '暂无低成功率任务' }}</span>
          </article>
          <article class="insight-card">
            <span class="insight-card__label">模式占比</span>
            <strong class="insight-card__title">{{ dominantModeText }}</strong>
            <span class="insight-card__meta">标准演练 {{ statsByMode.standard }} 次，自由实验 {{ statsByMode.experiment }} 次</span>
          </article>
        </section>

        <section class="task-panel">
          <div class="panel__head task-panel__head">
            <div>
              <h2 class="panel__title">任务健康度</h2>
              <p class="panel__desc">共 {{ filteredTaskRows.length }} 个任务，按当前筛选和排序展示。</p>
            </div>
          </div>
          <el-table :data="filteredTaskRows" stripe class="task-table">
            <el-table-column label="任务" min-width="220">
              <template #default="{ row }">
                <div class="task-name">
                  <span class="task-name__title">{{ row.name }}</span>
                  <span v-if="row.description" class="task-name__desc">{{ row.description }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="难度" width="92">
              <template #default="{ row }">
                <span class="diff-pill" :class="difficultyPillClass(row.difficulty)">{{ difficultyLabel(row.difficulty) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="total" label="演练" width="92" align="right" sortable />
            <el-table-column label="成功率" min-width="150" align="right">
              <template #default="{ row }">
                <div class="rate-cell">
                  <span>{{ formatRate(row) }}</span>
                  <el-progress :percentage="row.successRate" :show-text="false" class="rate-cell__bar" />
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="succeeded" label="成功" width="82" align="right" sortable />
            <el-table-column prop="failed" label="失败" width="82" align="right" sortable>
              <template #default="{ row }">
                <span class="failed-text">{{ row.failed }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="stopped" label="停止" width="82" align="right" sortable />
            <el-table-column label="平均耗时" width="116" align="right">
              <template #default="{ row }">{{ formatDurationMs(row.avgDurationMs || 0) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="106">
              <template #default="{ row }">
                <el-tag :type="row.healthType" size="small" effect="light">{{ row.healthText }}</el-tag>
              </template>
            </el-table-column>
          </el-table>
        </section>
      </template>

      <el-empty
        v-else-if="!loading && filteredTaskRows.length === 0"
        description="暂无任务或未匹配到任务，发布任务后学生端的演练数据将在此统计"
        :image-size="76"
        class="exec-stats__empty"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, computed } from 'vue'
import { useRoute } from 'vue-router'
import { CircleCheck, DataAnalysis, Refresh, Search, Timer, Warning } from '@element-plus/icons-vue'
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

interface TaskRow extends TaskStats {
  id: string
  name: string
  description: string
  difficulty: string
  tags: string[]
  successRate: number
  finished: number
  healthText: string
  healthType: 'success' | 'warning' | 'danger' | 'info'
}

const route = useRoute()
const loading = ref(false)
const tasks = ref<Task[]>([])
const statsMap = ref<Map<string, TaskStats>>(new Map())
const searchKeyword = ref('')
const selectedTaskId = ref('')
const sortKey = ref<'total' | 'successRate' | 'avgDuration' | 'name'>('total')
const dailyStats = ref<Array<{ date: string; count: number; succeeded: number; failed: number; stopped: number }>>([])
const statsByMode = ref<{ standard: number; experiment: number }>({ standard: 0, experiment: 0 })
const lastLoadedAt = ref('')
const chartPalette = ref({
  primary: 'var(--el-color-primary)',
  success: 'var(--status-success-color)',
  danger: 'var(--status-fail-color)',
  muted: 'var(--panel-muted)',
  accent: 'var(--panel-accent)',
  warning: 'var(--el-color-warning)',
  text: 'var(--panel-text)',
  grid: 'var(--panel-border)',
  surface: 'var(--panel-surface)'
})

const taskRows = computed<TaskRow[]>(() => tasks.value.map(task => {
  const stats = statsMap.value.get(task.id) ?? { total: 0, succeeded: 0, failed: 0, stopped: 0 }
  const finished = stats.succeeded + stats.failed + stats.stopped
  const successRate = finished === 0 ? 0 : Number(((stats.succeeded / finished) * 100).toFixed(1))
  const health = getHealth(successRate, stats.total)
  return {
    id: task.id,
    name: task.name || task.id,
    description: task.description || '',
    difficulty: task.difficulty || '',
    tags: task.tags || [],
    total: stats.total,
    succeeded: stats.succeeded,
    failed: stats.failed,
    stopped: stats.stopped,
    avgDurationMs: stats.avgDurationMs,
    satisfiedCount: stats.satisfiedCount,
    finished,
    successRate,
    healthText: health.text,
    healthType: health.type
  }
}))

const filteredTaskRows = computed(() => {
  const keyword = searchKeyword.value.trim().toLowerCase()
  const rows = taskRows.value.filter(row => {
    const matchesTask = !selectedTaskId.value || row.id === selectedTaskId.value
    if (!matchesTask) return false
    if (!keyword) return true
    return [
      row.name,
      row.description,
      row.difficulty,
      ...row.tags
    ].some(item => item.toLowerCase().includes(keyword))
  })

  return [...rows].sort((a, b) => {
    if (sortKey.value === 'name') return a.name.localeCompare(b.name, 'zh-CN')
    if (sortKey.value === 'successRate') return b.successRate - a.successRate || b.total - a.total
    if (sortKey.value === 'avgDuration') return (b.avgDurationMs || 0) - (a.avgDurationMs || 0)
    return b.total - a.total || b.successRate - a.successRate
  })
})

const aggregate = computed(() => {
  let total = 0
  let succeeded = 0
  let failed = 0
  let stopped = 0
  let durSum = 0
  let durCnt = 0
  let activeTaskCount = 0
  let attentionCount = 0

  for (const row of filteredTaskRows.value) {
    total += row.total
    succeeded += row.succeeded
    failed += row.failed
    stopped += row.stopped
    if (row.total > 0) activeTaskCount += 1
    if (row.total > 0 && row.successRate < 60) attentionCount += 1
    if (row.avgDurationMs != null && row.total > 0) {
      durSum += row.avgDurationMs * row.total
      durCnt += row.total
    }
  }

  const finished = succeeded + failed + stopped
  const successRate = finished === 0 ? 0 : Number(((succeeded / finished) * 100).toFixed(1))
  return {
    total,
    succeeded,
    failed,
    stopped,
    finished,
    successRate,
    successRateText: finished === 0 ? '—' : `${successRate}%`,
    avgDurationText: durCnt === 0 ? '—' : formatDurationMs(durSum / durCnt),
    activeTaskCount,
    attentionCount
  }
})

const topTask = computed(() => filteredTaskRows.value.find(row => row.total > 0))
const attentionTask = computed(() => {
  return [...filteredTaskRows.value]
    .filter(row => row.total > 0 && row.successRate < 60)
    .sort((a, b) => a.successRate - b.successRate || b.total - a.total)[0]
})

const dominantModeText = computed(() => {
  const { standard, experiment } = statsByMode.value
  if (standard + experiment === 0) return '暂无数据'
  if (standard === experiment) return '两种模式持平'
  return standard > experiment ? '标准演练为主' : '自由实验为主'
})

const trendOption = computed(() => {
  const list = dailyStats.value
  const dates = list.map(item => item.date.slice(5))
  return {
    color: [chartPalette.value.primary, chartPalette.value.success, chartPalette.value.danger],
    tooltip: { trigger: 'axis' },
    legend: { top: 0, right: 0, itemWidth: 10, itemHeight: 10, textStyle: { color: chartPalette.value.muted } },
    grid: { left: 12, right: 16, bottom: 12, top: 38, containLabel: true },
    xAxis: {
      type: 'category',
      data: dates,
      boundaryGap: false,
      axisLine: { lineStyle: { color: chartPalette.value.grid } },
      axisTick: { show: false },
      axisLabel: { color: chartPalette.value.muted }
    },
    yAxis: {
      type: 'value',
      axisLabel: { color: chartPalette.value.muted },
      splitLine: { lineStyle: { color: chartPalette.value.grid } }
    },
    series: [
      {
        name: '演练次数',
        type: 'line',
        data: list.map(item => item.count),
        smooth: true,
        symbol: 'circle',
        symbolSize: 6,
        areaStyle: { opacity: 0.12 }
      },
      {
        name: '成功',
        type: 'line',
        data: list.map(item => item.succeeded),
        smooth: true,
        symbol: 'circle',
        symbolSize: 5
      },
      {
        name: '失败',
        type: 'line',
        data: list.map(item => item.failed),
        smooth: true,
        symbol: 'circle',
        symbolSize: 5
      }
    ]
  }
})

const resultPieOption = computed(() => {
  const { succeeded, failed, stopped } = aggregate.value
  const data = [
    { value: succeeded, name: '成功', itemStyle: { color: chartPalette.value.success } },
    { value: failed, name: '失败', itemStyle: { color: chartPalette.value.danger } },
    { value: stopped, name: '停止', itemStyle: { color: chartPalette.value.muted } }
  ].filter(item => item.value > 0)

  return {
    tooltip: { trigger: 'item' },
    legend: { bottom: 0, itemWidth: 10, itemHeight: 10, textStyle: { color: chartPalette.value.muted } },
    graphic: data.length === 0 ? [{
      type: 'text',
      left: 'center',
      top: 'middle',
      style: { text: '暂无数据', fontSize: 13, fill: chartPalette.value.muted }
    }] : undefined,
    series: [{
      name: '结果',
      type: 'pie',
      radius: ['52%', '74%'],
      center: ['50%', '44%'],
      label: { show: data.length > 0, formatter: '{b}\n{c}' },
      data
    }]
  }
})

const modePieData = computed(() => {
  const { standard, experiment } = statsByMode.value
  if (standard + experiment === 0) return []
  return [
    { value: standard, name: '标准演练', itemStyle: { color: chartPalette.value.primary } },
    { value: experiment, name: '自由实验', itemStyle: { color: chartPalette.value.accent } }
  ].filter(item => item.value > 0)
})

const modePieOption = computed(() => ({
  tooltip: { trigger: 'item' },
  legend: { bottom: 0, itemWidth: 10, itemHeight: 10, textStyle: { color: chartPalette.value.muted } },
  series: [{
    name: '模式',
    type: 'pie',
    radius: ['52%', '74%'],
    center: ['50%', '44%'],
    label: { formatter: '{b}\n{c}' },
    data: modePieData.value
  }]
}))

const taskBarOption = computed(() => {
  const rows = filteredTaskRows.value.filter(row => row.total > 0).slice(0, 10).reverse()
  const labels = rows.map(row => truncate(row.name, 14))
  return {
    color: [chartPalette.value.primary],
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    grid: { left: 12, right: 20, bottom: 8, top: 12, containLabel: true },
    xAxis: {
      type: 'value',
      axisLabel: { color: chartPalette.value.muted },
      splitLine: { lineStyle: { color: chartPalette.value.grid } }
    },
    yAxis: {
      type: 'category',
      data: labels,
      axisTick: { show: false },
      axisLine: { lineStyle: { color: chartPalette.value.grid } },
      axisLabel: { color: chartPalette.value.text }
    },
    series: [{
      name: '演练次数',
      type: 'bar',
      data: rows.map(row => row.total),
      barWidth: 14,
      itemStyle: { borderRadius: [0, 4, 4, 0] },
      label: { show: true, position: 'right', color: chartPalette.value.muted }
    }]
  }
})

function getHealth(successRate: number, total: number): { text: string; type: TaskRow['healthType'] } {
  if (total === 0) return { text: '暂无执行', type: 'info' }
  if (successRate >= 80) return { text: '表现良好', type: 'success' }
  if (successRate >= 60) return { text: '持续观察', type: 'warning' }
  return { text: '需要排查', type: 'danger' }
}

function difficultyLabel(difficulty: string) {
  const value = difficulty.toLowerCase()
  if (value === 'easy' || value === '简单') return '基础'
  if (value === 'medium' || value === '中等') return '进阶'
  if (value === 'hard' || value === '困难') return '高阶'
  return difficulty || '—'
}

function difficultyPillClass(difficulty: string) {
  const value = difficulty.toLowerCase()
  if (value === 'easy' || value === '简单') return 'diff-pill--easy'
  if (value === 'medium' || value === '中等') return 'diff-pill--medium'
  if (value === 'hard' || value === '困难') return 'diff-pill--hard'
  return ''
}

function formatRate(row: Pick<TaskRow, 'finished' | 'successRate'>) {
  return row.finished === 0 ? '—' : `${row.successRate}%`
}

function truncate(value: string, maxLength: number) {
  return value.length > maxLength ? `${value.slice(0, maxLength - 1)}…` : value
}

function syncPaletteFromCss() {
  const styles = getComputedStyle(document.documentElement)
  const read = (name: string) => styles.getPropertyValue(name).trim()
  chartPalette.value = {
    primary: read('--el-color-primary') || chartPalette.value.primary,
    success: read('--status-success-color') || chartPalette.value.success,
    danger: read('--status-fail-color') || chartPalette.value.danger,
    muted: read('--panel-muted') || chartPalette.value.muted,
    accent: read('--panel-accent') || chartPalette.value.accent,
    warning: read('--el-color-warning') || chartPalette.value.warning,
    text: read('--panel-text') || chartPalette.value.text,
    grid: read('--panel-border') || chartPalette.value.grid,
    surface: read('--panel-surface') || chartPalette.value.surface
  }
}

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
    if (route.query.taskId && tasks.value.some(task => task.id === route.query.taskId)) {
      selectedTaskId.value = String(route.query.taskId)
    }
    if (!tasks.value.length) {
      statsMap.value = new Map()
      await loadDailyStats()
      return
    }

    const taskIds = tasks.value.map(task => task.id)
    const batchStats = await executionTraceApi.getStatsBatch(taskIds)
    const map = new Map<string, TaskStats>()
    for (const task of tasks.value) {
      map.set(task.id, batchStats[task.id] ?? { total: 0, succeeded: 0, failed: 0, stopped: 0 })
    }
    statsMap.value = map
    await Promise.all([
      loadDailyStats(),
      (async () => {
        try {
          statsByMode.value = await executionTraceApi.getStatsByMode({}) ?? { standard: 0, experiment: 0 }
        } catch {
          statsByMode.value = { standard: 0, experiment: 0 }
        }
      })()
    ])
    lastLoadedAt.value = new Date().toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })
  } catch (error) {
    console.error('加载执行统计失败', error)
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  syncPaletteFromCss()
  loadTasksAndStats()
})
</script>

<style scoped>
.exec-stats {
  --stats-text: var(--text-color);
  --stats-muted: var(--text-color-secondary);
  --stats-bg: var(--bg-color);
  --stats-surface: var(--card-bg);
  --stats-border: var(--card-border);
  --stats-shadow: var(--card-shadow);
  --stats-hover: var(--panel-hover);
  --stats-primary: var(--el-color-primary);
  --stats-primary-soft: var(--primary-light);
  --stats-danger: var(--status-fail-color);
  --stats-danger-soft: var(--status-fail-bg);
  --stats-success: var(--status-success-color);
  --stats-success-soft: var(--status-success-bg);
  --stats-warning: var(--el-color-warning);
  --stats-radius: 8px;
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--stats-bg);
}

.exec-stats__head {
  flex-shrink: 0;
  padding: 20px 0 16px;
}

.exec-stats__headline {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 16px;
}

.exec-stats__title {
  margin: 0;
  color: var(--stats-text);
  font-size: 22px;
  font-weight: 700;
  line-height: 1.25;
}

.exec-stats__desc {
  margin: 6px 0 0;
  color: var(--stats-muted);
  font-size: 13px;
  line-height: 1.6;
}

.exec-stats__actions {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}

.exec-stats__updated {
  color: var(--stats-muted);
  font-size: 12px;
  white-space: nowrap;
}

.filter-panel {
  display: grid;
  grid-template-columns: minmax(260px, 1.4fr) minmax(180px, 0.8fr) minmax(180px, 0.7fr);
  gap: 12px;
  padding: 12px;
  background: var(--stats-surface);
  border: 1px solid var(--stats-border);
  border-radius: var(--stats-radius);
  box-shadow: var(--stats-shadow);
}

.filter-control {
  width: 100%;
}

.exec-stats__body {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding-bottom: 24px;
}

.exec-stats__empty {
  padding: 56px 0;
}

.metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 16px;
}

.metric-card {
  min-width: 0;
  display: grid;
  grid-template-columns: 40px minmax(0, 1fr);
  gap: 12px;
  align-items: center;
  padding: 16px;
  background: var(--stats-surface);
  border: 1px solid var(--stats-border);
  border-radius: var(--stats-radius);
  box-shadow: var(--stats-shadow);
}

.metric-card__icon {
  width: 40px;
  height: 40px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--stats-primary);
  background: var(--stats-primary-soft);
  border-radius: var(--stats-radius);
  font-size: 20px;
}

.metric-card--success .metric-card__icon {
  color: var(--stats-success);
  background: var(--stats-success-soft);
}

.metric-card--risk .metric-card__icon {
  color: var(--stats-danger);
  background: var(--stats-danger-soft);
}

.metric-card__main {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.metric-card__label,
.metric-card__hint {
  color: var(--stats-muted);
  font-size: 12px;
  line-height: 1.4;
}

.metric-card__hint {
  grid-column: 2;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.metric-card__value {
  color: var(--stats-text);
  font-size: 24px;
  font-weight: 750;
  line-height: 1.05;
  font-variant-numeric: tabular-nums;
}

.metric-card__progress {
  grid-column: 2;
  width: 100%;
}

.overview-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.25fr) minmax(280px, 0.75fr);
  gap: 16px;
  margin-bottom: 16px;
}

.panel,
.task-panel,
.insight-card {
  background: var(--stats-surface);
  border: 1px solid var(--stats-border);
  border-radius: var(--stats-radius);
  box-shadow: var(--stats-shadow);
}

.panel {
  padding: 16px;
}

.panel--wide {
  min-width: 0;
}

.panel__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.panel__title {
  margin: 0;
  color: var(--stats-text);
  font-size: 15px;
  font-weight: 650;
  line-height: 1.35;
}

.panel__desc {
  margin: 4px 0 0;
  color: var(--stats-muted);
  font-size: 12px;
  line-height: 1.5;
}

.chart-body {
  height: 224px;
  min-width: 0;
}

.chart-body--trend,
.chart-body--bar {
  height: 260px;
}

.chart {
  width: 100%;
  height: 100%;
}

.chart-empty {
  padding: 28px 0;
}

.insight-row {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 16px;
}

.insight-card {
  min-width: 0;
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.insight-card__label {
  color: var(--stats-muted);
  font-size: 12px;
}

.insight-card__title {
  color: var(--stats-text);
  font-size: 16px;
  font-weight: 650;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.insight-card__meta {
  color: var(--stats-muted);
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.task-panel {
  padding: 16px;
  margin-bottom: 24px;
}

.task-panel__head {
  margin-bottom: 14px;
}

.task-table {
  width: 100%;
}

.task-table :deep(.el-table__header th) {
  background: var(--panel-bg);
  color: var(--stats-muted);
  font-weight: 650;
}

.task-table :deep(.el-table__row:hover > td.el-table__cell) {
  background: var(--stats-hover);
}

.task-name {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.task-name__title {
  color: var(--stats-text);
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.task-name__desc {
  color: var(--stats-muted);
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.diff-pill {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 44px;
  height: 24px;
  padding: 0 9px;
  border-radius: 999px;
  color: var(--stats-muted);
  background: var(--panel-bg);
  font-size: 12px;
  line-height: 1;
}

.diff-pill--easy {
  color: var(--stats-success);
  background: var(--stats-success-soft);
}

.diff-pill--medium {
  color: var(--stats-warning);
  background: var(--status-running-bg);
}

.diff-pill--hard {
  color: var(--stats-danger);
  background: var(--stats-danger-soft);
}

.rate-cell {
  display: grid;
  grid-template-columns: 48px minmax(70px, 1fr);
  align-items: center;
  justify-content: end;
  gap: 8px;
  font-variant-numeric: tabular-nums;
}

.rate-cell__bar {
  min-width: 70px;
}

.failed-text {
  color: var(--stats-danger);
  font-weight: 650;
}

@media (max-width: 1180px) {
  .metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .overview-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .exec-stats__headline,
  .exec-stats__actions {
    flex-direction: column;
    align-items: stretch;
  }

  .filter-panel,
  .metrics,
  .insight-row {
    grid-template-columns: 1fr;
  }

  .metric-card__hint,
  .metric-card__progress {
    grid-column: 1 / -1;
  }
}
</style>
