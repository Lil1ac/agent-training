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
              aria-label="搜索任务名称、描述或标签"
              placeholder="任务名称、描述或标签"
              clearable
            >
              <template #prefix>
                <el-icon><Search /></el-icon>
              </template>
            </el-input>
          </div>
          <div class="filter-field">
            <label class="filter-field__label">任务</label>
            <el-select v-model="selectedTaskId" aria-label="按任务筛选" clearable filterable placeholder="全部任务">
              <el-option v-for="task in tasks" :key="task.id" :label="task.name || task.id" :value="task.id" />
            </el-select>
          </div>
          <div class="filter-field">
            <label class="filter-field__label">排序</label>
            <el-select v-model="sortKey" aria-label="任务排序">
              <el-option label="按演练次数" value="total" />
              <el-option label="按成功率" value="successRate" />
              <el-option label="按平均耗时" value="avgDuration" />
              <el-option label="按任务名称" value="name" />
            </el-select>
          </div>
          <div class="filter-field filter-field--actions">
            <div class="filter-actions">
              <span v-if="lastLoadedAt" class="exec-stats__updated">更新于 {{ lastLoadedAt }}</span>
              <el-button :loading="loading" @click="loadTasksAndStats">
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
        <TeacherMetricStrip label="演练指标" :items="[
          { label: '总演练次数', value: aggregate.total.toLocaleString(), note: '涉及 ' + aggregate.activeTaskCount + ' 个任务' },
          { label: '整体成功率', value: aggregate.successRateText },
          { label: '平均耗时', value: aggregate.avgDurationText, note: '按任务执行量加权' },
          { label: '待关注任务', value: aggregate.attentionCount, note: '成功率低于 60%' }
        ]" />

        <!-- Charts Grid -->
        <div class="charts-grid">
          <article class="panel panel--trend">
            <div class="panel__head">
              <h3 class="panel__title">近 14 天演练趋势</h3>
              <span class="panel__scope">全部任务</span>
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
              <span class="panel__scope">全部任务</span>
            </div>
            <div class="panel__chart">
              <v-chart v-if="modePieData.length" class="chart" :option="modePieOption" autoresize />
              <el-empty v-else description="暂无模式数据" :image-size="48" class="panel__empty" />
            </div>
          </article>

          <article class="panel panel--bar">
            <div class="panel__head">
              <h3 class="panel__title">演练次数排行</h3>
              <span v-if="aggregate.activeTaskCount > 10" class="panel__scope">前 10 个任务</span>
            </div>
            <div class="panel__chart">
              <v-chart v-if="aggregate.activeTaskCount" class="chart" :option="taskBarOption" autoresize />
              <el-empty v-else description="暂无演练记录" :image-size="48" class="panel__empty" />
            </div>
          </article>
        </div>

        <!-- Task Health Table -->
        <div class="task-panel">
          <div class="task-panel__head">
            <div>
              <h3 class="task-panel__title">任务明细</h3>
              <p class="task-panel__desc">共 {{ filteredTaskRows.length }} 个任务</p>
            </div>
          </div>
          <ResponsiveTable :data="filteredTaskRows" class="task-table">
            <el-table-column label="任务" min-width="205" show-overflow-tooltip>
              <template #default="{ row }">
                <div class="task-name-cell">
                  <span class="task-name-cell__title">{{ row.name }}</span>
                  <span v-if="row.summary" class="task-name-cell__desc">{{ row.summary }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="难度" width="92">
              <template #default="{ row }">
                {{ difficultyLabel(row.difficulty) }}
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
                <span :class="{ 'failed-text': row.failed > 0 }">{{ row.failed }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="stopped" label="停止" width="82" align="right" sortable />
            <el-table-column label="平均耗时" width="116" align="right">
              <template #default="{ row }">{{ row.avgDurationMs == null ? '—' : formatDurationMs(row.avgDurationMs) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="110">
              <template #default="{ row }">
                <span class="health-badge" :class="'health-badge--' + row.healthType">{{ row.healthText }}</span>
              </template>
            </el-table-column>
          </ResponsiveTable>
        </div>
      </template>

      <el-empty
        v-else-if="!loading && filteredTaskRows.length === 0"
        :description="tasks.length ? '未找到匹配的任务' : '暂无可统计的任务'"
        :image-size="76"
        class="exec-stats__empty"
      >
        <el-button v-if="tasks.length" @click="searchKeyword = ''; selectedTaskId = ''">清空筛选</el-button>
      </el-empty>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, computed } from 'vue'
import { distributionOption, useChartPalette } from '@/composables/useChartPalette'
import { useRoute } from 'vue-router'
import ResponsiveTable from '@/components/common/ResponsiveTable.vue'
import { Refresh, Search } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import executionTraceApi from '@/api/executionTraceApi'
import type { Task } from '@/api/types'
import TeacherMetricStrip from '@/components/teacher/TeacherMetricStrip.vue'
import TaskRuntimeMetricsPanel from '@/components/teacher/TaskRuntimeMetricsPanel.vue'
import { formatDurationMs } from '@/utils/executionTraceFormat'
import { splitMarkdownByHeadings } from '@/utils/markdown'
import { use } from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'
import { BarChart, LineChart, PieChart as EchartsPieChart } from 'echarts/charts'
import { TitleComponent, TooltipComponent, LegendComponent, GridComponent } from 'echarts/components'
import { LegacyGridContainLabel } from 'echarts/features'
import VChart from 'vue-echarts'

use([CanvasRenderer, BarChart, LineChart, EchartsPieChart, TitleComponent, TooltipComponent, LegendComponent, GridComponent, LegacyGridContainLabel])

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
  summary?: string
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
const chartPalette = useChartPalette()

const taskRows = computed<TaskRow[]>(() => tasks.value.map(task => {
  const stats = statsMap.value.get(task.id) ?? { total: 0, succeeded: 0, failed: 0, stopped: 0 }
  const finished = stats.succeeded + stats.failed + stats.stopped
  const successRate = finished === 0 ? 0 : Number(((stats.succeeded / finished) * 100).toFixed(1))
  const health = getHealth(successRate, stats.total)
  return {
    id: task.id,
    name: task.name || task.id,
    description: task.description || '',
    // 表格只展示首段正文，搜索仍然匹配完整任务描述。
    summary: splitMarkdownByHeadings(task.description || '').find(section => section.content)?.content.split('\n')[0],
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

const trendOption = computed(() => {
  const list = dailyStats.value
  const dates = list.map(item => item.date.slice(5))
  return {
    color: [chartPalette.value.text, chartPalette.value.success, chartPalette.value.danger],
    animation: chartPalette.value.animation,
    tooltip: { ...chartPalette.value.tooltip, trigger: 'axis' },
    legend: { top: 0, right: 0, itemWidth: 10, itemHeight: 10, textStyle: { color: chartPalette.value.muted } },
    grid: { left: 12, right: 22, bottom: 12, top: 38, containLabel: true },
    xAxis: {
      type: 'category',
      data: dates,
      boundaryGap: false,
      axisLine: { lineStyle: { color: chartPalette.value.grid } },
      axisTick: { show: false },
      axisLabel: { color: chartPalette.value.muted, hideOverlap: true, showMaxLabel: true }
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
        smooth: 0.18,
        symbol: 'circle',
        symbolSize: 6,
        lineStyle: { type: 'dashed' }
      },
      {
        name: '成功',
        type: 'line',
        data: list.map(item => item.succeeded),
        smooth: 0.18,
        symbol: 'circle',
        symbolSize: 5
      },
      {
        name: '失败',
        type: 'line',
        data: list.map(item => item.failed),
        smooth: 0.18,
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

  return distributionOption('结果', data, chartPalette.value)
})

const modePieData = computed(() => {
  const { standard, experiment } = statsByMode.value
  if (standard + experiment === 0) return []
  return [
    { value: standard, name: '标准演练', itemStyle: { color: chartPalette.value.primary } },
    { value: experiment, name: '自由实验', itemStyle: { color: chartPalette.value.accent } }
  ].filter(item => item.value > 0)
})

const modePieOption = computed(() => distributionOption('模式', modePieData.value, chartPalette.value))

const taskBarOption = computed(() => {
  // 表格可以按成功率等排序，图表始终按演练次数取前十。
  const rows = filteredTaskRows.value.filter(row => row.total > 0)
    .sort((a, b) => b.total - a.total).slice(0, 10).reverse()
  const labels = rows.map(row => truncate(row.name, 14))
  return {
    color: [chartPalette.value.primary],
    animation: chartPalette.value.animation,
    tooltip: { ...chartPalette.value.tooltip, trigger: 'axis', axisPointer: { type: 'shadow' } },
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
      axisLabel: { color: chartPalette.value.text, overflow: 'truncate', width: 126 }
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

function formatRate(row: Pick<TaskRow, 'finished' | 'successRate'>) {
  return row.finished === 0 ? '—' : `${row.successRate}%`
}

function truncate(value: string, maxLength: number) {
  return value.length > maxLength ? `${value.slice(0, maxLength - 1)}…` : value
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
    if (!lastLoadedAt.value && route.query.taskId && tasks.value.some(task => task.id === route.query.taskId)) {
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

onMounted(loadTasksAndStats)
</script>

<style scoped>
.exec-stats {
  --es-text: var(--student-text);
  --es-muted: var(--student-muted);
  --es-surface: var(--student-surface);
  --es-border: var(--student-border);
  --es-shadow: var(--portal-shadow);
  --es-hover: var(--student-hover);
  --es-danger: var(--status-fail-color);
  --es-danger-soft: var(--status-fail-bg);
  --es-success: var(--status-success-color);
  --es-success-soft: var(--status-success-bg);
  --es-warning: var(--el-color-warning);
  --es-warning-soft: color-mix(in srgb, var(--student-warning) 10%, var(--student-surface));
  --es-radius: var(--portal-radius);
  min-height: 100%;
  display: flex;
  flex-direction: column;
  gap: var(--portal-gap);
  box-sizing: border-box;
  padding: var(--portal-gutter);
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
  padding: 16px 20px;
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
  display: flex;
  flex-direction: column;
  gap: var(--portal-gap);
  padding-bottom: 20px;
}

.exec-stats__empty {
  padding: 56px 0;
}

.charts-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--portal-gap);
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
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 4px 12px;
  margin-bottom: 12px;
}
.panel__scope { font-size: 12px; color: var(--es-muted); }

.panel__title {
  margin: 0;
  color: var(--es-text);
  font-size: 16px;
  font-weight: 650;
  line-height: 1.35;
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

@media (min-width: 1280px) {
  /* 统计范围相同的趋势、模式分布排在一起。 */
  .charts-grid { grid-template-columns: minmax(0, 1.7fr) minmax(320px, 1fr); gap: var(--portal-gap); }
  .panel--trend, .panel--bar { grid-column: 1; }
  .charts-grid .panel:nth-child(3) { grid-row: 1; grid-column: 2; }
  .charts-grid .panel:nth-child(2) { grid-row: 2; grid-column: 2; }
  .panel__chart { height: 280px; }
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
  border-bottom: 1px solid var(--es-border);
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
  border-radius: 5px;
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

  .filter-panel__fields { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}

@media (max-width: 768px) {
  .charts-grid { grid-template-columns: minmax(0, 1fr); }
  .filter-actions { flex-wrap: wrap; }
  .filter-field:first-child, .filter-field--actions { grid-column: 1 / -1; }
  .filter-actions { justify-content: space-between; }
}
</style>
