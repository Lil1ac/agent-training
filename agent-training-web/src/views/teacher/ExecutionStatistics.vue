<!--
  执行统计（教师端）：Agent 实训演练数据汇总。
  路由：/workspace/statistics
-->
<template>
  <div class="exec-stats">
    <!-- Header -->
    <header class="exec-stats__head">
      <div class="filter-panel">
        <div class="filter-panel__fields">
          <div class="filter-field">
            <label class="filter-field__label">搜索</label>
            <el-input
              v-model="searchKeyword"
              placeholder="搜索任务名称、描述或标签"
              clearable
            >
              <template #prefix>
                <el-icon><Search /></el-icon>
              </template>
            </el-input>
          </div>
          <div class="filter-field">
            <label class="filter-field__label">任务</label>
            <el-select v-model="selectedTaskId" clearable filterable placeholder="全部任务">
              <el-option v-for="task in tasks" :key="task.id" :label="task.name || task.id" :value="task.id" />
            </el-select>
          </div>
          <div class="filter-field">
            <label class="filter-field__label">排序</label>
            <el-select v-model="sortKey">
              <el-option label="按演练次数" value="total" />
              <el-option label="按成功率" value="successRate" />
              <el-option label="按平均耗时" value="avgDuration" />
              <el-option label="按任务名称" value="name" />
            </el-select>
          </div>
          <div class="filter-field filter-field--actions">
            <label class="filter-field__label">&nbsp;</label>
            <div class="filter-actions">
              <span v-if="lastLoadedAt" class="exec-stats__updated">更新于 {{ lastLoadedAt }}</span>
              <el-button :loading="loading" size="small" @click="loadTasksAndStats">
                <el-icon><Refresh /></el-icon>
                刷新
              </el-button>
            </div>
          </div>
        </div>
      </div>
    </header>

    <TaskRuntimeMetricsPanel v-if="selectedTaskId" :key="selectedTaskId" :task-id="selectedTaskId" />

    <div v-loading="loading" class="exec-stats__body">
      <template v-if="!loading && filteredTaskRows.length > 0">
        <!-- Metrics -->
        <div class="metrics-row">
          <article class="metric-card">
            <div class="metric-card__icon metric-card__icon--primary">
              <el-icon :size="18"><DataAnalysis /></el-icon>
            </div>
            <div class="metric-card__info">
              <span class="metric-card__value">{{ aggregate.total.toLocaleString() }}</span>
              <span class="metric-card__label">总演练次数</span>
            </div>
            <span class="metric-card__hint">覆盖 {{ aggregate.activeTaskCount }} 个有数据任务</span>
          </article>
          <article class="metric-card metric-card--success">
            <div class="metric-card__icon metric-card__icon--success">
              <el-icon :size="18"><CircleCheck /></el-icon>
            </div>
            <div class="metric-card__info">
              <span class="metric-card__value">{{ aggregate.successRateText }}</span>
              <span class="metric-card__label">整体成功率</span>
            </div>
            <el-progress :percentage="aggregate.successRate" :show-text="false" :stroke-width="3" class="metric-card__bar" />
          </article>
          <article class="metric-card">
            <div class="metric-card__icon metric-card__icon--time">
              <el-icon :size="18"><Timer /></el-icon>
            </div>
            <div class="metric-card__info">
              <span class="metric-card__value">{{ aggregate.avgDurationText }}</span>
              <span class="metric-card__label">平均耗时</span>
            </div>
            <span class="metric-card__hint">按任务执行量加权</span>
          </article>
          <article class="metric-card metric-card--warning">
            <div class="metric-card__icon metric-card__icon--warning">
              <el-icon :size="18"><Warning /></el-icon>
            </div>
            <div class="metric-card__info">
              <span class="metric-card__value">{{ aggregate.attentionCount }}</span>
              <span class="metric-card__label">待关注任务</span>
            </div>
            <span class="metric-card__hint">成功率低于 60%</span>
          </article>
        </div>

        <!-- Charts Grid -->
        <div class="charts-grid">
          <article class="panel panel--trend">
            <div class="panel__head">
              <h3 class="panel__title">近 14 天演练趋势</h3>
              <p class="panel__desc">判断班级练习节奏和任务发布后的参与变化</p>
            </div>
            <div class="panel__chart">
              <v-chart v-if="dailyStats.length" class="chart" :option="trendOption" autoresize />
              <el-empty v-else description="暂无趋势数据" :image-size="52" class="panel__empty" />
            </div>
          </article>

          <article class="panel">
            <div class="panel__head">
              <h3 class="panel__title">执行结果分布</h3>
            </div>
            <div class="panel__chart">
              <v-chart class="chart" :option="resultPieOption" autoresize />
            </div>
          </article>

          <article class="panel">
            <div class="panel__head">
              <h3 class="panel__title">演练模式分布</h3>
            </div>
            <div class="panel__chart">
              <v-chart v-if="modePieData.length" class="chart" :option="modePieOption" autoresize />
              <el-empty v-else description="暂无模式数据" :image-size="48" class="panel__empty" />
            </div>
          </article>

          <article class="panel panel--bar">
            <div class="panel__head">
              <h3 class="panel__title">任务参与度排行</h3>
              <p class="panel__desc">当前筛选范围内执行量最高的任务</p>
            </div>
            <div class="panel__chart">
              <v-chart class="chart" :option="taskBarOption" autoresize />
            </div>
          </article>
        </div>

        <!-- Insights -->
        <div class="insight-row">
          <article class="insight-card">
            <span class="insight-card__icon">
              <el-icon :size="16"><Top /></el-icon>
            </span>
            <div class="insight-card__body">
              <span class="insight-card__label">最高参与</span>
              <span class="insight-card__title">{{ topTask?.name || '暂无' }}</span>
              <span class="insight-card__meta">{{ topTask ? `${topTask.total} 次演练` : '当前筛选范围无执行数据' }}</span>
            </div>
          </article>
          <article class="insight-card insight-card--danger">
            <span class="insight-card__icon">
              <el-icon :size="16"><WarningFilled /></el-icon>
            </span>
            <div class="insight-card__body">
              <span class="insight-card__label">需要排查</span>
              <span class="insight-card__title">{{ attentionTask?.name || '暂无' }}</span>
              <span class="insight-card__meta">{{ attentionTask ? `成功率 ${formatRate(attentionTask)}` : '暂无低成功率任务' }}</span>
            </div>
          </article>
          <article class="insight-card">
            <span class="insight-card__icon">
              <el-icon :size="16"><PieChart /></el-icon>
            </span>
            <div class="insight-card__body">
              <span class="insight-card__label">模式占比</span>
              <span class="insight-card__title">{{ dominantModeText }}</span>
              <span class="insight-card__meta">标准 {{ statsByMode.standard }} 次，自由 {{ statsByMode.experiment }} 次</span>
            </div>
          </article>
        </div>

        <!-- Task Health Table -->
        <div class="task-panel">
          <div class="task-panel__head">
            <div>
              <h3 class="task-panel__title">任务健康度</h3>
              <p class="task-panel__desc">共 {{ filteredTaskRows.length }} 个任务</p>
            </div>
          </div>
          <el-table :data="filteredTaskRows" stripe class="task-table">
            <el-table-column label="任务" min-width="220">
              <template #default="{ row }">
                <div class="task-name-cell">
                  <span class="task-name-cell__title">{{ row.name }}</span>
                  <span v-if="row.description" class="task-name-cell__desc">{{ row.description }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="难度" width="92">
              <template #default="{ row }">
                <span class="diff-badge" :class="difficultyBadgeClass(row.difficulty)">{{ difficultyLabel(row.difficulty) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="total" label="演练" width="92" align="right" sortable />
            <el-table-column label="成功率" min-width="150" align="right">
              <template #default="{ row }">
                <div class="rate-cell">
                  <span class="rate-cell__text">{{ formatRate(row) }}</span>
                  <el-progress :percentage="row.successRate" :show-text="false" :stroke-width="6" class="rate-cell__bar" />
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
            <el-table-column label="状态" width="110">
              <template #default="{ row }">
                <span class="health-badge" :class="'health-badge--' + row.healthType">{{ row.healthText }}</span>
              </template>
            </el-table-column>
          </el-table>
        </div>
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
import { CircleCheck, DataAnalysis, PieChart, Refresh, Search, Timer, Top, Warning, WarningFilled } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import executionTraceApi from '@/api/executionTraceApi'
import type { Task } from '@/api/types'
import TaskRuntimeMetricsPanel from '@/components/teacher/TaskRuntimeMetricsPanel.vue'
import { formatDurationMs } from '@/utils/executionTraceFormat'
import { use } from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'
import { BarChart, LineChart, PieChart as EchartsPieChart } from 'echarts/charts'
import { TooltipComponent, LegendComponent, GridComponent, GraphicComponent } from 'echarts/components'
import { LegacyGridContainLabel } from 'echarts/features'
import VChart from 'vue-echarts'

use([CanvasRenderer, BarChart, LineChart, EchartsPieChart, TooltipComponent, LegendComponent, GridComponent, GraphicComponent, LegacyGridContainLabel])

interface TaskStats {
  total: number
  succeeded: number
  failed: number
  stopped: number
  avgDurationMs?: number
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

function difficultyBadgeClass(difficulty: string) {
  const value = difficulty.toLowerCase()
  if (value === 'easy' || value === '简单') return 'diff-badge--easy'
  if (value === 'medium' || value === '中等') return 'diff-badge--medium'
  if (value === 'hard' || value === '困难') return 'diff-badge--hard'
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
  --es-text: var(--text-color);
  --es-muted: var(--text-color-secondary);
  --es-surface: var(--card-bg);
  --es-border: var(--card-border);
  --es-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
  --es-hover: var(--panel-hover);
  --es-primary: var(--el-color-primary);
  --es-primary-soft: var(--primary-light);
  --es-danger: var(--status-fail-color);
  --es-danger-soft: var(--status-fail-bg);
  --es-success: var(--status-success-color);
  --es-success-soft: var(--status-success-bg);
  --es-warning: var(--el-color-warning);
  --es-warning-soft: rgba(255, 153, 0, 0.1);
  --es-radius: 10px;
  --es-radius-sm: 8px;
  height: 100%;
  display: flex;
  flex-direction: column;
  min-height: 0;
  gap: 14px;
}

/* ═══ Header ═══ */

.exec-stats__head {
  flex-shrink: 0;
}

.exec-stats__updated {
  color: var(--es-muted);
  font-size: 12px;
  white-space: nowrap;
}

/* Filter panel */

.filter-panel {
  background: var(--es-surface);
  border: 1px solid var(--es-border);
  border-radius: var(--es-radius);
  box-shadow: var(--es-shadow);
  padding: 14px 18px;
}

.filter-panel__fields {
  display: grid;
  grid-template-columns: minmax(200px, 1.3fr) minmax(150px, 0.8fr) minmax(150px, 0.7fr) auto;
  gap: 12px;
  align-items: end;
}

.filter-field {
  display: flex;
  flex-direction: column;
  gap: 5px;
  min-width: 0;
}

.filter-field__label {
  font-size: 12px;
  font-weight: 600;
  color: var(--es-muted);
}

.filter-field :deep(.el-select),
.filter-field :deep(.el-input) {
  width: 100%;
}

.filter-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  white-space: nowrap;
}

/* ═══ Body ═══ */

.exec-stats__body {
  flex: 1;
  min-height: 0;
  overflow: auto;
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding-bottom: 20px;
}

.exec-stats__empty {
  padding: 56px 0;
}

/* ═══ Metrics Row ═══ */

.metrics-row {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.metric-card {
  position: relative;
  display: grid;
  grid-template-columns: 44px minmax(0, 1fr);
  gap: 12px;
  align-items: center;
  padding: 16px 18px;
  background: var(--es-surface);
  border: 1px solid var(--es-border);
  border-radius: var(--es-radius);
  box-shadow: var(--es-shadow);
  overflow: hidden;
}

.metric-card--success {
  border-left: 3px solid var(--es-success);
}

.metric-card--warning {
  border-left: 3px solid var(--es-warning);
}

.metric-card__icon {
  width: 44px;
  height: 44px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.metric-card__icon--primary {
  background: var(--es-primary-soft);
  color: var(--es-primary);
}

.metric-card__icon--success {
  background: var(--es-success-soft);
  color: var(--es-success);
}

.metric-card__icon--time {
  background: var(--panel-accent-light);
  color: var(--panel-accent);
}

.metric-card__icon--warning {
  background: var(--es-warning-soft);
  color: var(--es-warning);
}

.metric-card__info {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.metric-card__value {
  color: var(--es-text);
  font-size: 24px;
  font-weight: 750;
  line-height: 1.05;
  font-variant-numeric: tabular-nums;
}

.metric-card__label {
  color: var(--es-muted);
  font-size: 12px;
  line-height: 1.4;
}

.metric-card__hint {
  grid-column: 2;
  color: var(--es-muted);
  font-size: 11px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.metric-card__bar {
  position: absolute;
  bottom: 0;
  left: 0;
  right: 0;
}

.metric-card__bar :deep(.el-progress-bar__outer) {
  border-radius: 0;
  background: transparent;
}

.metric-card__bar :deep(.el-progress-bar__inner) {
  border-radius: 0;
}

/* ═══ Charts Grid ═══ */

.charts-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.3fr) minmax(260px, 0.7fr);
  gap: 12px;
}

.panel {
  background: var(--es-surface);
  border: 1px solid var(--es-border);
  border-radius: var(--es-radius);
  box-shadow: var(--es-shadow);
  padding: 16px 18px;
  min-width: 0;
}

.panel--trend,
.panel--bar {
  grid-column: 1 / -1;
}

.panel__head {
  margin-bottom: 12px;
}

.panel__title {
  margin: 0;
  color: var(--es-text);
  font-size: 15px;
  font-weight: 650;
  line-height: 1.35;
}

.panel__desc {
  margin: 4px 0 0;
  color: var(--es-muted);
  font-size: 12px;
  line-height: 1.5;
}

.panel__chart {
  height: 240px;
  min-width: 0;
}

.panel--trend .panel__chart,
.panel--bar .panel__chart {
  height: 280px;
}

.chart {
  width: 100%;
  height: 100%;
}

.panel__empty {
  padding: 28px 0;
}

/* ═══ Insight Row ═══ */

.insight-row {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.insight-card {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 16px 18px;
  background: var(--es-surface);
  border: 1px solid var(--es-border);
  border-radius: var(--es-radius);
  box-shadow: var(--es-shadow);
  min-width: 0;
}

.insight-card--danger {
  border-left: 3px solid var(--es-danger);
}

.insight-card__icon {
  width: 36px;
  height: 36px;
  border-radius: 8px;
  background: var(--es-primary-soft);
  color: var(--es-primary);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.insight-card--danger .insight-card__icon {
  background: var(--es-danger-soft);
  color: var(--es-danger);
}

.insight-card__body {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.insight-card__label {
  color: var(--es-muted);
  font-size: 12px;
}

.insight-card__title {
  color: var(--es-text);
  font-size: 16px;
  font-weight: 650;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.insight-card__meta {
  color: var(--es-muted);
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ═══ Task Panel ═══ */

.task-panel {
  background: var(--es-surface);
  border: 1px solid var(--es-border);
  border-radius: var(--es-radius);
  box-shadow: var(--es-shadow);
  padding: 16px 18px;
}

.task-panel__head {
  margin-bottom: 14px;
}

.task-panel__title {
  margin: 0;
  color: var(--es-text);
  font-size: 15px;
  font-weight: 650;
}

.task-panel__desc {
  margin: 4px 0 0;
  color: var(--es-muted);
  font-size: 12px;
}

.task-table {
  width: 100%;
}

.task-table :deep(.el-table__header th) {
  background: var(--panel-bg);
  color: var(--es-muted);
  font-weight: 650;
  font-size: 12px;
  border-bottom: 2px solid var(--es-border);
}

.task-table :deep(.el-table__row:hover > td.el-table__cell) {
  background: var(--es-hover);
}

.task-name-cell {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.task-name-cell__title {
  color: var(--es-text);
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.task-name-cell__desc {
  color: var(--es-muted);
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.diff-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 44px;
  height: 24px;
  padding: 0 9px;
  border-radius: 999px;
  color: var(--es-muted);
  background: var(--panel-bg);
  font-size: 12px;
  line-height: 1;
}

.diff-badge--easy {
  color: var(--es-success);
  background: var(--es-success-soft);
}

.diff-badge--medium {
  color: var(--es-warning);
  background: var(--es-warning-soft);
}

.diff-badge--hard {
  color: var(--es-danger);
  background: var(--es-danger-soft);
}

.rate-cell {
  display: grid;
  grid-template-columns: 48px minmax(60px, 1fr);
  align-items: center;
  justify-content: end;
  gap: 8px;
  font-variant-numeric: tabular-nums;
}

.rate-cell__text {
  font-weight: 600;
  color: var(--es-text);
}

.rate-cell__bar {
  min-width: 60px;
}

.failed-text {
  color: var(--es-danger);
  font-weight: 650;
}

.health-badge {
  display: inline-flex;
  align-items: center;
  padding: 2px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
}

.health-badge--success {
  color: var(--es-success);
  background: var(--es-success-soft);
}

.health-badge--warning {
  color: var(--es-warning);
  background: var(--es-warning-soft);
}

.health-badge--danger {
  color: var(--es-danger);
  background: var(--es-danger-soft);
}

.health-badge--info {
  color: var(--status-default-color);
  background: var(--status-default-bg);
}

/* ═══ Responsive ═══ */

@media (max-width: 1180px) {
  .metrics-row {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .charts-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .filter-panel__fields,
  .metrics-row,
  .insight-row {
    grid-template-columns: 1fr;
  }
}
</style>
