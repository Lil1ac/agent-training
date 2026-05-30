<!--
  我的执行统计（学生端）：执行概览、趋势、任务表现和失败归因。
  路由：/learning/my-statistics
-->
<template>
  <div class="my-stats">
    <div v-loading="loading" class="my-stats__body">
      <div class="my-stats__bar">
        <div class="my-stats__bar-fields">
          <el-select v-model="filterTaskId" placeholder="全部任务" clearable filterable size="small" class="bar-select" @change="loadData">
            <el-option v-for="t in tasks" :key="t.id" :label="t.name || t.id" :value="t.id" />
          </el-select>
          <span class="my-stats__updated">共 {{ taskExploreList.length }} 个任务 · {{ dashboardStats?.totalCount ?? 0 }} 次执行</span>
        </div>
        <el-button :loading="loading" size="small" @click="loadData">
          <el-icon><Refresh /></el-icon>
          刷新
        </el-button>
      </div>
      <template v-if="!currentUserId">
        <el-empty description="请先登录后查看我的统计" :image-size="72" />
      </template>
      <template v-else>
        <!-- KPI Cards -->
        <div class="kpi-row">
          <article class="kpi-card">
            <div class="kpi-card__icon kpi-card__icon--today">
              <el-icon :size="16"><Clock /></el-icon>
            </div>
            <div class="kpi-card__info">
              <span class="kpi-card__value">{{ dashboardStats?.todayCount ?? 0 }}</span>
              <span class="kpi-card__label">今日执行</span>
            </div>
          </article>
          <article class="kpi-card">
            <div class="kpi-card__icon kpi-card__icon--total">
              <el-icon :size="16"><DataLine /></el-icon>
            </div>
            <div class="kpi-card__info">
              <span class="kpi-card__value">{{ dashboardStats?.totalCount ?? 0 }}</span>
              <span class="kpi-card__label">累计执行</span>
            </div>
          </article>
          <article class="kpi-card kpi-card--success">
            <div class="kpi-card__icon kpi-card__icon--success">
              <el-icon :size="16"><CircleCheck /></el-icon>
            </div>
            <div class="kpi-card__info">
              <span class="kpi-card__value">{{ successRateText }}</span>
              <span class="kpi-card__label">成功率</span>
            </div>
          </article>
          <article class="kpi-card">
            <div class="kpi-card__icon kpi-card__icon--time">
              <el-icon :size="16"><Timer /></el-icon>
            </div>
            <div class="kpi-card__info">
              <span class="kpi-card__value">{{ avgDurationText }}</span>
              <span class="kpi-card__label">平均耗时</span>
            </div>
          </article>
          <article class="kpi-card">
            <div class="kpi-card__icon kpi-card__icon--satisfied">
              <el-icon :size="16"><Star /></el-icon>
            </div>
            <div class="kpi-card__info">
              <span class="kpi-card__value">{{ dashboardStats?.satisfiedCount ?? 0 }}</span>
              <span class="kpi-card__label">满意标记</span>
            </div>
          </article>
        </div>

        <!-- Quick Summary Strip -->
        <div class="summary-strip">
          <div class="summary-strip__item">
            <span class="summary-strip__value">{{ satisfiedRatioText }}</span>
            <span class="summary-strip__label">满意占比</span>
          </div>
          <div class="summary-strip__item">
            <span class="summary-strip__value">{{ taskExploreList.length }}</span>
            <span class="summary-strip__label">已练任务</span>
          </div>
          <div class="summary-strip__item">
            <span class="summary-strip__value">{{ dominantModeText }}</span>
            <span class="summary-strip__label">主要模式</span>
          </div>
        </div>

        <!-- Charts Grid -->
        <div class="stats-grid">
          <div class="stats-grid__main">
            <article class="chart-card">
              <div class="chart-card__head">
                <h3 class="chart-card__title">近 7 天执行趋势</h3>
              </div>
              <div class="chart-card__body chart-card__body--tall">
                <v-chart v-if="dailyStats.length" class="chart" :option="lineOption" autoresize />
                <el-empty v-else description="暂无近期数据" :image-size="52" class="chart-empty" />
              </div>
            </article>

            <article class="chart-card">
              <div class="chart-card__head">
                <h3 class="chart-card__title">任务成功率</h3>
              </div>
              <div class="chart-card__body chart-card__body--tall">
                <v-chart v-if="taskSuccessRateBarData.length" class="chart" :option="taskSuccessRateBarOption" autoresize />
                <el-empty v-else description="暂无任务执行数据" :image-size="52" class="chart-empty" />
              </div>
            </article>

            <article class="chart-card">
              <div class="chart-card__head">
                <h3 class="chart-card__title">耗时与 Token</h3>
              </div>
              <div class="chart-card__body">
                <v-chart v-if="tuningCurveData.length" class="chart" :option="tuningCurveOption" autoresize />
                <el-empty v-else description="暂无可展示数据" :image-size="52" class="chart-empty" />
              </div>
            </article>

            <!-- Task Explore List -->
            <article class="chart-card">
              <div class="chart-card__head">
                <h3 class="chart-card__title">任务记录</h3>
              </div>
              <div class="task-explore-list">
                <div
                  v-for="item in taskExploreList"
                  :key="item.taskId"
                  class="task-explore-item"
                  :class="{ 'task-explore-item--clickable': item.lastTrace }"
                  @click="item.lastTrace && goToTrace(item.lastTrace)"
                >
                  <span class="task-explore-item__name">{{ item.taskName }}</span>
                  <span class="task-explore-item__count">共 {{ item.totalCount }} 次</span>
                  <span class="task-explore-item__status" :class="'task-explore-item__status--' + getStatusKey(item.lastStatus)">
                    {{ item.lastStatusLabel }}
                    <template v-if="item.lastFeedbackLabel"> · {{ item.lastFeedbackLabel }}</template>
                  </span>
                  <span v-if="item.lastErrorLabel" class="task-explore-item__error">{{ item.lastErrorLabel }}</span>
                </div>
                <el-empty v-if="taskExploreList.length === 0" description="暂无任务记录" :image-size="44" />
              </div>
            </article>
          </div>

          <!-- Sidebar -->
          <aside class="stats-grid__side">
            <article class="chart-card">
              <div class="chart-card__head">
                <h3 class="chart-card__title">执行结果</h3>
              </div>
              <div class="chart-card__body chart-card__body--compact">
                <v-chart v-if="statusPieData.length" class="chart" :option="statusPieOption" autoresize />
                <el-empty v-else description="暂无执行记录" :image-size="48" class="chart-empty" />
              </div>
            </article>

            <article class="chart-card">
              <div class="chart-card__head">
                <h3 class="chart-card__title">执行模式</h3>
              </div>
              <div class="chart-card__body chart-card__body--compact">
                <v-chart v-if="modePieData.length" class="chart" :option="modePieOption" autoresize />
                <el-empty v-else description="暂无数据" :image-size="44" class="chart-empty" />
              </div>
            </article>

            <article class="chart-card">
              <div class="chart-card__head">
                <h3 class="chart-card__title">失败原因</h3>
              </div>
              <div v-if="errorStats.length > 0" class="tag-list">
                <div v-for="(item, idx) in errorStats" :key="idx" class="tag-list__item">
                  <span class="tag-list__label">{{ item.label }}</span>
                  <span class="tag-list__count">{{ item.count }} 次</span>
                </div>
              </div>
              <el-empty v-else description="暂无失败记录" :image-size="44" class="chart-empty" />
            </article>

            <article class="chart-card">
              <div class="chart-card__head">
                <h3 class="chart-card__title">问题标记</h3>
              </div>
              <div v-if="badCaseStats.length > 0" class="tag-list">
                <div v-for="item in badCaseStats" :key="item.tag" class="tag-list__item">
                  <span class="tag-list__label">{{ badCaseTagLabel(item.tag) }}</span>
                  <span class="tag-list__count">{{ item.count }} 次</span>
                </div>
              </div>
              <el-empty v-else description="暂无问题标记" :image-size="44" class="chart-empty" />
            </article>
          </aside>
        </div>

        <!-- Recent Traces -->
        <div v-if="recentTraces.length > 0" class="recent-section">
          <h3 class="recent-section__title">最近执行</h3>
          <div class="recent-list">
            <div
              v-for="t in recentTraces"
              :key="t.id"
              class="recent-item"
              @click="goToTrace(t)"
            >
              <span class="recent-item__dot" :class="'recent-item__dot--' + getStatusKey(t.status)" />
              <span class="recent-item__run">#{{ runIdShort(t) }}</span>
              <span class="recent-item__task">{{ taskName(t.taskId) }}</span>
              <span class="recent-item__meta">{{ formatDurationMs(t.durationMs) }} · {{ formatDate(t.createdAt) }}</span>
              <span v-if="(t.status || '').toUpperCase() === 'FAILED' && getTraceErrorLabel(t)" class="recent-item__error">{{ getTraceErrorLabel(t) }}</span>
            </div>
          </div>
        </div>
      </template>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, computed } from 'vue'
import { useRouter } from 'vue-router'
import { CircleCheck, Clock, DataLine, Refresh, Star, Timer } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import executionTraceApi from '@/api/executionTraceApi'
import type { Task } from '@/api/types'
import type { DashboardStatsResponse } from '@/api/executionTraceApi'
import { formatDurationMs } from '@/utils/executionTraceFormat'
import { getSummaryFromParsedLogs, getWorkflowErrorFromTrace } from '@/utils/executionTraceParse'
import { workflowErrorToChinese } from '@/utils/workflowErrorI18n'
import useAuth from '@/composables/useAuth'
import { use } from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'
import { BarChart, LineChart, PieChart } from 'echarts/charts'
import { TooltipComponent, LegendComponent, GridComponent } from 'echarts/components'
import { LegacyGridContainLabel } from 'echarts/features'
import VChart from 'vue-echarts'
import type { ExecutionTrace } from '@/api/types'

use([CanvasRenderer, BarChart, LineChart, PieChart, TooltipComponent, LegendComponent, GridComponent, LegacyGridContainLabel])

const { user } = useAuth()
const router = useRouter()
const loading = ref(false)
const filterTaskId = ref('')
const dashboardStats = ref<DashboardStatsResponse | null>(null)
const dailyStats = ref<Array<{ date: string; count: number }>>([])
const taskStatsByTask = ref<Map<string, { totalCount: number; successRate: number | null }>>(new Map())
const tasks = ref<Task[]>([])
const recentTraces = ref<ExecutionTrace[]>([])
const traceListForCurve = ref<ExecutionTrace[]>([])
const lastRunByTaskId = ref<Map<string, ExecutionTrace>>(new Map())
const statsByMode = ref<{ standard: number; experiment: number }>({ standard: 0, experiment: 0 })
const badCaseStats = ref<Array<{ tag: string; count: number }>>([])
const failedTracesForErrorStats = ref<ExecutionTrace[]>([])
const chartPalette = ref({
  primary: '#00B578',
  accent: '#0ea5e9',
  success: '#15803d',
  danger: '#b91c1c',
  muted: '#64748b',
  grid: '#e2e8f0'
})

const currentUserId = computed(() => user.value?.id ?? '')

const BAD_CASE_LABELS: Record<string, string> = {
  logic_hallucination: '逻辑幻觉',
  retrieval_fail: '检索失败',
  format_error: '格式错误',
  timeout: '超时',
  other: '其他'
}
function badCaseTagLabel(tag: string) {
  return BAD_CASE_LABELS[tag] ?? tag
}

const successRateText = computed(() => {
  const r = dashboardStats.value?.successRate
  if (r == null) return '—'
  return `${(r * 100).toFixed(1)}%`
})

const avgDurationText = computed(() => {
  const ms = dashboardStats.value?.avgDurationMs
  if (ms == null) return '—'
  return formatDurationMs(ms)
})

const satisfiedRatioText = computed(() => {
  const total = dashboardStats.value?.totalCount ?? 0
  const satisfied = dashboardStats.value?.satisfiedCount ?? 0
  if (total === 0) return '—'
  return `${((satisfied / total) * 100).toFixed(1)}%`
})

const dominantModeText = computed(() => {
  const { standard, experiment } = statsByMode.value
  if (standard + experiment === 0) return '暂无'
  if (standard === experiment) return '持平'
  return standard > experiment ? '标准演练' : '自由实验'
})

const tuningCurveData = computed(() => {
  const list = traceListForCurve.value
  return list
    .map((t, i) => {
      const ms = t.durationMs ?? 0
      const summary = getSummaryFromParsedLogs(t.parsedLogs)
      const tokens = (summary?.total_tokens as number) ?? 0
      return { index: i + 1, ms, tokens, date: t.createdAt ? t.createdAt.slice(0, 10) : '' }
    })
    .filter(x => x.ms > 0 || x.tokens > 0)
})

const tuningCurveOption = computed(() => {
  const list = tuningCurveData.value
  if (list.length === 0) return {}
  return {
    tooltip: { trigger: 'axis' },
    legend: { data: ['耗时(ms)', 'Token'], bottom: 0 },
    grid: { left: '3%', right: '4%', bottom: '15%', top: '8%', containLabel: true },
    xAxis: { type: 'category', data: list.map(x => `#${x.index}`), boundaryGap: false },
    yAxis: [{ type: 'value', name: '耗时(ms)' }, { type: 'value', name: 'Token' }],
    series: [
      { name: '耗时(ms)', type: 'line', data: list.map(x => x.ms), smooth: true, itemStyle: { color: chartPalette.value.primary } },
      { name: 'Token', type: 'line', yAxisIndex: 1, data: list.map(x => x.tokens), smooth: true, itemStyle: { color: chartPalette.value.accent } }
    ]
  }
})

const taskExploreList = computed(() => {
  const byTask = lastRunByTaskId.value
  const stats = taskStatsByTask.value
  return tasks.value
    .filter(t => (stats.get(t.id)?.totalCount ?? 0) > 0)
    .map(t => {
      const last = byTask.get(t.id)
      const totalCount = stats.get(t.id)?.totalCount ?? 0
      const status = last?.status ?? ''
      const feedback = last?.feedback ?? null
      let lastStatusLabel = '—'
      if ((status || '').toUpperCase() === 'SUCCEEDED') lastStatusLabel = '成功'
      else if ((status || '').toUpperCase() === 'FAILED') lastStatusLabel = '失败'
      else if ((status || '').toUpperCase() === 'STOPPED') lastStatusLabel = '停止'
      const lastFeedbackLabel = feedback === 'satisfied' ? '满意' : feedback === 'unsatisfied' ? '不满意' : ''
      const workflowError = last ? getWorkflowErrorFromTrace(last) : null
      const lastErrorLabel = lastStatusLabel === '失败' && workflowError != null ? workflowErrorToChinese(workflowError) : ''
      const successRate = stats.get(t.id)?.successRate ?? null
      return {
        taskId: t.id,
        taskName: t.name || t.id,
        totalCount,
        successRate,
        lastTrace: last,
        lastStatus: status,
        lastStatusLabel,
        lastFeedbackLabel,
        lastErrorLabel
      }
    })
    .sort((a, b) => b.totalCount - a.totalCount)
})

const statusPieData = computed(() => {
  const s = dashboardStats.value
  const succeeded = s?.succeededCount ?? 0
  const failed = s?.failedCount ?? 0
  const stopped = s?.stoppedCount ?? 0
  if (succeeded + failed + stopped === 0) return []
  return [
    { value: succeeded, name: '成功', itemStyle: { color: chartPalette.value.success } },
    { value: failed, name: '失败', itemStyle: { color: chartPalette.value.danger } },
    { value: stopped, name: '停止', itemStyle: { color: chartPalette.value.muted } }
  ].filter(d => d.value > 0)
})

const lineOption = computed(() => {
  const list = dailyStats.value
  const dates = list.map(d => d.date.slice(5))
  const counts = list.map(d => d.count)
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: '3%', right: '4%', bottom: '5%', top: '8%', containLabel: true },
    xAxis: { type: 'category', data: dates, boundaryGap: false },
    yAxis: { type: 'value' },
    series: [{ name: '执行次数', type: 'line', data: counts, smooth: true, itemStyle: { color: chartPalette.value.primary }, areaStyle: { opacity: 0.14 } }]
  }
})

const statusPieOption = computed(() => {
  return {
    tooltip: { trigger: 'item' },
    legend: { orient: 'vertical', right: 10, top: 'center' },
    series: [
      {
        name: '状态',
        type: 'pie',
        radius: ['45%', '70%'],
        center: ['40%', '50%'],
        data: statusPieData.value
      }
    ]
  }
})

const modePieData = computed(() => {
  const s = statsByMode.value.standard
  const e = statsByMode.value.experiment
  if (s + e === 0) return []
  return [
    { value: s, name: '标准演练', itemStyle: { color: chartPalette.value.primary } },
    { value: e, name: '自由实验', itemStyle: { color: chartPalette.value.accent } }
  ].filter(d => d.value > 0)
})

const modePieOption = computed(() => ({
  tooltip: { trigger: 'item' },
  series: [{ name: '模式', type: 'pie', radius: ['45%', '70%'], center: ['50%', '50%'], data: modePieData.value }]
}))

const taskSuccessRateBarData = computed(() => {
  return taskExploreList.value
    .filter((t) => t.successRate != null)
    .map((t) => ({ name: t.taskName, value: Math.round((t.successRate ?? 0) * 100) }))
    .slice(0, 12)
})

const taskSuccessRateBarOption = computed(() => {
  const data = taskSuccessRateBarData.value
  if (data.length === 0) return {}
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: '15%', right: '10%', bottom: '5%', top: '5%', containLabel: true },
    xAxis: { type: 'value', max: 100, axisLabel: { formatter: '{value}%' } },
    yAxis: { type: 'category', data: data.map((d) => d.name).reverse(), axisLabel: { overflow: 'truncate', width: 140 } },
    series: [{ type: 'bar', data: data.map((d) => d.value).reverse(), itemStyle: { color: chartPalette.value.primary }, barMaxWidth: 28 }]
  }
})

const errorStats = computed(() => {
  const list = failedTracesForErrorStats.value
  const map = new Map<string, number>()
  for (const t of list) {
    const err = getWorkflowErrorFromTrace(t)
    const label = workflowErrorToChinese(err ?? null)
    map.set(label, (map.get(label) ?? 0) + 1)
  }
  return Array.from(map.entries())
    .map(([label, count]) => ({ label, count }))
    .sort((a, b) => b.count - a.count)
})

function getTraceErrorLabel(t: ExecutionTrace): string {
  return workflowErrorToChinese(getWorkflowErrorFromTrace(t) ?? null)
}

function getStatusKey(status: string) {
  const s = (status || '').toUpperCase()
  if (s === 'SUCCEEDED') return 'success'
  if (s === 'FAILED') return 'failed'
  return 'default'
}

function taskName(taskId: string) {
  return tasks.value.find(t => t.id === taskId)?.name ?? taskId.slice(0, 8)
}

function runIdShort(t: ExecutionTrace) {
  const id = t.runId ?? (t as unknown as { executionId?: string }).executionId ?? t.id ?? ''
  return String(id).slice(0, 8) || 'N/A'
}

function formatDate(createdAt: string | undefined) {
  if (!createdAt) return '—'
  const d = new Date(createdAt)
  return `${d.getMonth() + 1}/${d.getDate()} ${d.getHours().toString().padStart(2, '0')}:${d.getMinutes().toString().padStart(2, '0')}`
}

function goToTrace(t: ExecutionTrace) {
  router.push({ name: 'learning-execution-trace', query: { traceId: t.id } })
}

function syncPaletteFromCss() {
  const styles = getComputedStyle(document.documentElement)
  const read = (name: string) => styles.getPropertyValue(name).trim()
  chartPalette.value = {
    primary: read('--el-color-primary') || chartPalette.value.primary,
    accent: read('--panel-accent') || chartPalette.value.accent,
    success: read('--status-success-color') || chartPalette.value.success,
    danger: read('--status-fail-color') || chartPalette.value.danger,
    muted: read('--panel-muted') || chartPalette.value.muted,
    grid: read('--panel-border') || chartPalette.value.grid
  }
}

async function loadData() {
  if (!currentUserId.value) return
  loading.value = true
  try {
    const taskFilter = filterTaskId.value || undefined
    const [tasksRes, stats, daily, traceRes] = await Promise.all([
      taskApi.getAllTasks(),
      executionTraceApi.getDashboardStats({ userId: currentUserId.value, ...(taskFilter ? { taskId: taskFilter } : {}) }),
      executionTraceApi.getDashboardStatsDaily({ userId: currentUserId.value, days: 7, ...(taskFilter ? { taskId: taskFilter } : {}) }),
      executionTraceApi.getExecutionTraceList({ userId: currentUserId.value, page: 1, size: 30, ...(taskFilter ? { taskId: taskFilter } : {}) })
    ])
    tasks.value = tasksRes ?? []
    dashboardStats.value = stats
    dailyStats.value = daily ?? []
    const list = traceRes?.items ?? []
    recentTraces.value = list.slice(0, 8)
    traceListForCurve.value = [...list].reverse()
    const lastByTask = new Map<string, ExecutionTrace>()
    for (const t of list) {
      if (!lastByTask.has(t.taskId)) lastByTask.set(t.taskId, t)
    }
    lastRunByTaskId.value = lastByTask

    const taskStats = new Map<string, { totalCount: number; successRate: number | null }>()
    if (tasks.value.length > 0) {
      try {
        const taskIdList = taskFilter ? [taskFilter] : tasks.value.map(t => t.id)
        const batchResult = await executionTraceApi.getDashboardStatsBatch({
          userId: currentUserId.value,
          taskIds: taskIdList
        })
        for (const task of tasks.value) {
          const s = batchResult[task.id]
          if (s) {
            taskStats.set(task.id, { totalCount: s.totalCount ?? 0, successRate: s.successRate ?? null })
          } else {
            taskStats.set(task.id, { totalCount: 0, successRate: null })
          }
        }
      } catch {
        for (const task of tasks.value) {
          taskStats.set(task.id, { totalCount: 0, successRate: null })
        }
      }
    }
    taskStatsByTask.value = taskStats
    try {
      const modeRes = await executionTraceApi.getStatsByMode({ userId: currentUserId.value, ...(taskFilter ? { taskId: taskFilter } : {}) })
      statsByMode.value = modeRes ?? { standard: 0, experiment: 0 }
    } catch {
      statsByMode.value = { standard: 0, experiment: 0 }
    }
    try {
      const badCaseRes = await executionTraceApi.getBadCaseStats({ userId: currentUserId.value, ...(taskFilter ? { taskId: taskFilter } : {}) })
      badCaseStats.value = badCaseRes ?? []
    } catch {
      badCaseStats.value = []
    }
    try {
      const failedRes = await executionTraceApi.getExecutionTraceList({
        userId: currentUserId.value,
        status: 'FAILED',
        page: 1,
        size: 200,
        ...(taskFilter ? { taskId: taskFilter } : {})
      })
      failedTracesForErrorStats.value = failedRes?.items ?? []
    } catch {
      failedTracesForErrorStats.value = []
    }
  } catch (e) {
    console.error('加载我的统计失败', e)
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  syncPaletteFromCss()
  loadData()
})
</script>

<style scoped>
.my-stats {
  --ms-text: var(--text-color);
  --ms-muted: var(--text-color-secondary);
  --ms-surface: var(--card-bg);
  --ms-border: var(--card-border);
  --ms-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
  --ms-hover: var(--panel-hover);
  --ms-primary: var(--el-color-primary);
  --ms-primary-soft: var(--primary-light);
  --ms-danger: var(--status-fail-color);
  --ms-danger-soft: var(--status-fail-bg);
  --ms-success: var(--status-success-color);
  --ms-success-soft: var(--status-success-bg);
  --ms-radius: 10px;
  --ms-radius-sm: 8px;
  height: 100%;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  min-height: 0;
  gap: 14px;
}

/* Toolbar */

.my-stats__bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 14px;
  margin-bottom: 12px;
  background: var(--ms-surface);
  border: 1px solid var(--ms-border);
  border-radius: var(--ms-radius-sm);
  box-shadow: var(--ms-shadow);
}

.my-stats__bar-fields {
  display: flex;
  align-items: center;
  gap: 14px;
}

.bar-select {
  width: 180px;
}

.my-stats__updated {
  font-size: 12px;
  color: var(--ms-muted);
  white-space: nowrap;
}

.my-stats__body {
  flex: 1;
  min-height: 0;
  overflow: auto;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

/* ═══ KPI Cards ═══ */

.kpi-row {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 12px;
}

.kpi-card {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px 18px;
  background: var(--ms-surface);
  border: 1px solid var(--ms-border);
  border-radius: var(--ms-radius);
  box-shadow: var(--ms-shadow);
  transition: box-shadow 0.2s;
}

.kpi-card:hover {
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.06);
}

.kpi-card--success {
  border-left: 3px solid var(--ms-success);
}

.kpi-card__icon {
  width: 40px;
  height: 40px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.kpi-card__icon--today { background: var(--ms-primary-soft); color: var(--ms-primary); }
.kpi-card__icon--total { background: var(--panel-accent-light); color: var(--panel-accent); }
.kpi-card__icon--success { background: var(--ms-success-soft); color: var(--ms-success); }
.kpi-card__icon--time { background: rgba(14, 165, 233, 0.1); color: #0ea5e9; }
.kpi-card__icon--satisfied { background: rgba(245, 158, 11, 0.12); color: #f59e0b; }

.kpi-card__info {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.kpi-card__value {
  font-size: 22px;
  font-weight: 700;
  color: var(--ms-text);
  font-variant-numeric: tabular-nums;
  line-height: 1.1;
}

.kpi-card__label {
  font-size: 12px;
  color: var(--ms-muted);
}

/* ═══ Summary Strip ═══ */

.summary-strip {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.summary-strip__item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 14px 18px;
  background: var(--ms-surface);
  border: 1px solid var(--ms-border);
  border-radius: var(--ms-radius-sm);
  box-shadow: var(--ms-shadow);
}

.summary-strip__value {
  font-size: 18px;
  font-weight: 700;
  color: var(--ms-text);
  font-variant-numeric: tabular-nums;
}

.summary-strip__label {
  font-size: 12px;
  color: var(--ms-muted);
}

/* ═══ Stats Grid ═══ */

.stats-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.35fr) minmax(280px, 0.65fr);
  gap: 12px;
  align-items: start;
}

.stats-grid__main {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  min-width: 0;
}

.stats-grid__main > .chart-card:nth-child(3),
.stats-grid__main > .chart-card:nth-child(4) {
  grid-column: 1 / -1;
}

.stats-grid__side {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-width: 0;
}

/* ═══ Chart Card ═══ */

.chart-card {
  background: var(--ms-surface);
  border: 1px solid var(--ms-border);
  border-radius: var(--ms-radius);
  box-shadow: var(--ms-shadow);
  padding: 16px 18px;
}

.chart-card__head {
  margin-bottom: 12px;
}

.chart-card__title {
  margin: 0;
  font-size: 14px;
  font-weight: 650;
  color: var(--ms-text);
}

.chart-card__body {
  height: 260px;
}

.chart-card__body--tall {
  height: 300px;
}

.chart-card__body--compact {
  height: 200px;
}

.chart {
  width: 100%;
  height: 100%;
}

.chart-empty {
  padding: 16px 0;
}

/* ═══ Task Explore List ═══ */

.task-explore-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 260px;
  overflow: auto;
}

.task-explore-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border-radius: var(--ms-radius-sm);
  border: 1px solid var(--ms-border);
  font-size: 13px;
  transition: background-color 0.15s;
}

.task-explore-item--clickable {
  cursor: pointer;
}

.task-explore-item--clickable:hover {
  background: var(--ms-hover);
}

.task-explore-item__name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 600;
  color: var(--ms-text);
}

.task-explore-item__count {
  color: var(--ms-muted);
  font-size: 12px;
  flex-shrink: 0;
}

.task-explore-item__status {
  font-size: 12px;
  flex-shrink: 0;
}

.task-explore-item__status--success { color: var(--ms-success); }
.task-explore-item__status--failed { color: var(--ms-danger); }
.task-explore-item__status--default { color: var(--ms-muted); }

.task-explore-item__error {
  width: 100%;
  font-size: 11px;
  color: var(--ms-danger);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ═══ Tag List ═══ */

.tag-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.tag-list__item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 8px 12px;
  background: var(--panel-bg);
  border-radius: var(--ms-radius-sm);
  border: 1px solid var(--ms-border);
  font-size: 13px;
}

.tag-list__label {
  flex: 1;
  min-width: 0;
  color: var(--ms-text);
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tag-list__count {
  flex-shrink: 0;
  color: var(--ms-muted);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}

/* ═══ Recent Section ═══ */

.recent-section {
  background: var(--ms-surface);
  border: 1px solid var(--ms-border);
  border-radius: var(--ms-radius);
  box-shadow: var(--ms-shadow);
  padding: 16px 18px;
}

.recent-section__title {
  margin: 0 0 12px;
  font-size: 15px;
  font-weight: 650;
  color: var(--ms-text);
}

.recent-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.recent-item {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  background: var(--panel-bg);
  border-radius: var(--ms-radius-sm);
  border: 1px solid var(--ms-border);
  cursor: pointer;
  font-size: 13px;
  transition: background-color 0.15s;
}

.recent-item:hover {
  background: var(--ms-hover);
}

.recent-item__dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.recent-item__dot--success { background: var(--ms-success); }
.recent-item__dot--failed { background: var(--ms-danger); }
.recent-item__dot--default { background: var(--status-default-color); }

.recent-item__run {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  color: var(--ms-muted);
  font-size: 12px;
  min-width: 72px;
}

.recent-item__task {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--ms-text);
  font-weight: 500;
}

.recent-item__meta {
  color: var(--ms-muted);
  font-size: 12px;
}

.recent-item__error {
  width: 100%;
  font-size: 11px;
  color: var(--ms-danger);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ═══ Responsive ═══ */

@media (max-width: 1000px) {
  .kpi-row {
    grid-template-columns: repeat(3, 1fr);
  }

  .stats-grid {
    grid-template-columns: 1fr;
  }

  .summary-strip {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 680px) {
  .kpi-row {
    grid-template-columns: repeat(2, 1fr);
  }

  .stats-grid__main {
    grid-template-columns: 1fr;
  }

  .stats-grid__main > .chart-card {
    grid-column: 1 / -1;
  }
}
</style>
