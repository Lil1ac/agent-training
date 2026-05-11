<!--
  我的执行统计（学生端）：执行概览、趋势、任务表现和失败归因。
  路由：/learning/my-statistics
-->
<template>
  <div class="my-stats-container">
    <header class="stats-header">
      <div>
        <h2 class="page-title">我的统计</h2>
        <p class="page-desc">查看最近练习、任务表现和常见失败原因。</p>
      </div>
      <el-button :loading="loading" @click="loadData">刷新</el-button>
    </header>

    <div v-loading="loading" class="stats-body">
      <template v-if="!currentUserId">
        <el-empty description="请先登录后查看我的统计" :image-size="80" />
      </template>
      <template v-else>
        <section class="kpi-row" aria-label="统计概览">
          <article class="kpi-card">
            <span class="kpi-label">今日执行</span>
            <strong class="kpi-value">{{ dashboardStats?.todayCount ?? 0 }}</strong>
          </article>
          <article class="kpi-card">
            <span class="kpi-label">累计执行</span>
            <strong class="kpi-value">{{ dashboardStats?.totalCount ?? 0 }}</strong>
          </article>
          <article class="kpi-card">
            <span class="kpi-label">成功率</span>
            <strong class="kpi-value">{{ successRateText }}</strong>
          </article>
          <article class="kpi-card">
            <span class="kpi-label">平均耗时</span>
            <strong class="kpi-value">{{ avgDurationText }}</strong>
          </article>
          <article class="kpi-card">
            <span class="kpi-label">满意标记</span>
            <strong class="kpi-value">{{ dashboardStats?.satisfiedCount ?? 0 }}</strong>
          </article>
        </section>

        <section class="overview-strip">
          <article class="strip-card">
            <span class="strip-label">满意占比</span>
            <strong>{{ satisfiedRatioText }}</strong>
          </article>
          <article class="strip-card">
            <span class="strip-label">已练任务</span>
            <strong>{{ taskExploreList.length }}</strong>
          </article>
          <article class="strip-card">
            <span class="strip-label">主要模式</span>
            <strong>{{ dominantModeText }}</strong>
          </article>
        </section>

        <section class="stats-layout">
          <div class="stats-main">
            <article class="chart-card">
            <div class="card-head">
              <h3 class="chart-title">近 7 天执行</h3>
            </div>
            <div class="chart-wrapper">
              <v-chart v-if="dailyStats.length" class="echart" :option="lineOption" autoresize />
              <el-empty v-else description="暂无近期数据" :image-size="60" class="chart-empty" />
            </div>
          </article>

            <article class="chart-card">
            <div class="card-head">
              <h3 class="chart-title">任务成功率</h3>
            </div>
            <div class="chart-wrapper">
              <v-chart v-if="taskSuccessRateBarData.length" class="echart" :option="taskSuccessRateBarOption" autoresize />
              <el-empty v-else description="暂无任务执行数据" :image-size="60" class="chart-empty" />
            </div>
          </article>

            <article class="chart-card">
            <div class="card-head">
              <h3 class="chart-title">耗时与 Token</h3>
            </div>
            <div class="chart-wrapper">
              <v-chart v-if="tuningCurveData.length" class="echart" :option="tuningCurveOption" autoresize />
              <el-empty v-else description="暂无可展示数据" :image-size="60" class="chart-empty" />
            </div>
          </article>

            <article class="chart-card">
            <div class="card-head">
              <h3 class="chart-title">任务记录</h3>
            </div>
            <div class="explore-map">
              <div
                v-for="item in taskExploreList"
                :key="item.taskId"
                class="explore-item"
                :class="{ clickable: item.lastTrace }"
                @click="item.lastTrace && goToTrace(item.lastTrace)"
              >
                <span class="explore-name">{{ item.taskName }}</span>
                <span class="explore-count">共 {{ item.totalCount }} 次</span>
                <span class="explore-last" :class="getStatusClass(item.lastStatus)">
                  {{ item.lastStatusLabel }}<template v-if="item.lastFeedbackLabel"> · {{ item.lastFeedbackLabel }}</template>
                  <template v-if="item.lastErrorLabel">
                    <span class="explore-error">{{ item.lastErrorLabel }}</span>
                  </template>
                </span>
              </div>
              <el-empty v-if="taskExploreList.length === 0" description="暂无任务记录" :image-size="50" />
            </div>
          </article>
          </div>

          <aside class="stats-side">
            <article class="chart-card">
            <div class="card-head">
              <h3 class="chart-title">执行结果</h3>
            </div>
            <div class="chart-wrapper chart-wrapper--compact">
              <v-chart v-if="statusPieData.length" class="echart" :option="statusPieOption" autoresize />
              <el-empty v-else description="暂无执行记录" :image-size="60" class="chart-empty" />
            </div>
          </article>

            <article class="chart-card">
            <div class="card-head">
              <h3 class="chart-title">执行模式</h3>
            </div>
            <div class="chart-wrapper chart-wrapper--compact">
              <v-chart v-if="modePieData.length" class="echart" :option="modePieOption" autoresize />
              <el-empty v-else description="暂无数据" :image-size="50" class="chart-empty" />
            </div>
          </article>

            <article class="chart-card">
            <div class="card-head">
              <h3 class="chart-title">失败原因</h3>
            </div>
            <div v-if="errorStats.length > 0" class="bad-case-list error-stats-list">
              <div v-for="(item, idx) in errorStats" :key="idx" class="bad-case-item">
                <span class="bad-case-label">{{ item.label }}</span>
                <span class="bad-case-count">{{ item.count }} 次</span>
              </div>
            </div>
            <el-empty v-else description="暂无失败记录" :image-size="50" class="chart-empty" />
          </article>

            <article class="chart-card">
            <div class="card-head">
              <h3 class="chart-title">问题标记</h3>
            </div>
            <div v-if="badCaseStats.length > 0" class="bad-case-list">
              <div v-for="item in badCaseStats" :key="item.tag" class="bad-case-item">
                <span class="bad-case-label">{{ badCaseTagLabel(item.tag) }}</span>
                <span class="bad-case-count">{{ item.count }} 次</span>
              </div>
            </div>
            <el-empty v-else description="暂无问题标记" :image-size="50" class="chart-empty" />
          </article>
          </aside>
        </section>

        <section v-if="recentTraces.length > 0" class="recent-section">
          <div class="card-head">
            <h3 class="section-title">最近执行</h3>
          </div>
          <div class="recent-list">
            <div
              v-for="t in recentTraces"
              :key="t.id"
              class="recent-item"
              @click="goToTrace(t)"
            >
              <span class="recent-dot" :class="getStatusClass(t.status)" />
              <span class="recent-run">#{{ runIdShort(t) }}</span>
              <span class="recent-task">{{ taskName(t.taskId) }}</span>
              <span class="recent-meta">{{ formatDurationMs(t.durationMs) }} · {{ formatDate(t.createdAt) }}</span>
              <span v-if="(t.status || '').toUpperCase() === 'FAILED' && getTraceErrorLabel(t)" class="recent-error">{{ getTraceErrorLabel(t) }}</span>
            </div>
          </div>
        </section>
      </template>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, computed } from 'vue'
import { useRouter } from 'vue-router'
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
import VChart from 'vue-echarts'
import type { ExecutionTrace } from '@/api/types'

use([CanvasRenderer, BarChart, LineChart, PieChart, TooltipComponent, LegendComponent, GridComponent])

const { user } = useAuth()
const router = useRouter()
const loading = ref(false)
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
    legend: { data: ['耗时(ms)', 'Token（单位任务成本）'], bottom: 0 },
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

/** 失败原因统计：按 workflow_error 转中文后的标签聚合 */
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

function taskName(taskId: string) {
  return tasks.value.find(t => t.id === taskId)?.name ?? taskId.slice(0, 8)
}

function runIdShort(t: ExecutionTrace) {
  const id = t.runId ?? (t as unknown as { executionId?: string }).executionId ?? t.id ?? ''
  return String(id).slice(0, 8) || 'N/A'
}

function getStatusClass(status: string) {
  const s = (status || '').toUpperCase()
  if (s === 'SUCCEEDED') return 'status-success'
  if (s === 'FAILED') return 'status-failed'
  return 'status-default'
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
    const [tasksRes, stats, daily, traceRes] = await Promise.all([
      taskApi.getAllTasks(),
      executionTraceApi.getDashboardStats({ userId: currentUserId.value }),
      executionTraceApi.getDashboardStatsDaily({ userId: currentUserId.value, days: 7 }),
      executionTraceApi.getExecutionTraceList({ userId: currentUserId.value, page: 1, size: 30 })
    ])
    tasks.value = tasksRes ?? []
    dashboardStats.value = stats
    dailyStats.value = daily ?? []
    const list = traceRes?.list ?? []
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
        const taskIdList = tasks.value.map(t => t.id)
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
      const modeRes = await executionTraceApi.getStatsByMode({ userId: currentUserId.value })
      statsByMode.value = modeRes ?? { standard: 0, experiment: 0 }
    } catch {
      statsByMode.value = { standard: 0, experiment: 0 }
    }
    try {
      const badCaseRes = await executionTraceApi.getBadCaseStats({ userId: currentUserId.value })
      badCaseStats.value = badCaseRes ?? []
    } catch {
      badCaseStats.value = []
    }
    try {
      const failedRes = await executionTraceApi.getExecutionTraceList({
        userId: currentUserId.value,
        status: 'FAILED',
        page: 1,
        size: 200
      })
      failedTracesForErrorStats.value = failedRes?.list ?? []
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
.my-stats-container {
  height: 100%;
  box-sizing: border-box;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--bg-color);
}

.stats-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  background: var(--card-bg);
  border-radius: 8px;
  border: 1px solid var(--card-border);
  padding: 18px 20px;
  margin-bottom: 20px;
  box-shadow: var(--card-shadow);
}

.stats-header .page-title {
  margin: 0 0 6px;
  font-size: 22px;
  font-weight: 700;
  color: var(--text-color);
}

.stats-header .page-desc {
  margin: 0 0 0;
  font-size: 13px;
  color: var(--text-color-secondary);
  line-height: 1.6;
}

.stats-body {
  flex: 1;
  min-height: 200px;
  overflow: auto;
}

.kpi-row {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 14px;
  margin-bottom: 20px;
}

.kpi-card {
  background: var(--card-bg);
  border-radius: 8px;
  padding: 16px;
  border: 1px solid var(--card-border);
  box-shadow: var(--card-shadow);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.kpi-value {
  font-size: 22px;
  font-weight: 700;
  color: var(--text-color);
  font-variant-numeric: tabular-nums;
  line-height: 1.1;
}

.kpi-label {
  font-size: 12px;
  color: var(--text-color-secondary);
}

.overview-strip {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 20px;
}

.strip-card {
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 8px;
  box-shadow: var(--card-shadow);
  padding: 14px 16px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.strip-card strong {
  color: var(--text-color);
  font-size: 16px;
  font-variant-numeric: tabular-nums;
}

.strip-label {
  color: var(--text-color-secondary);
  font-size: 12px;
}

.stats-layout {
  display: grid;
  grid-template-columns: minmax(0, 1.35fr) minmax(300px, 0.65fr);
  gap: 16px;
  margin-bottom: 20px;
  align-items: start;
}

.stats-main {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
  min-width: 0;
}

.stats-main .chart-card:nth-child(3),
.stats-main .chart-card:nth-child(4) {
  grid-column: 1 / -1;
}

.stats-side {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-width: 0;
}

.chart-card {
  background: var(--card-bg);
  border-radius: 8px;
  padding: 16px;
  border: 1px solid var(--card-border);
  box-shadow: var(--card-shadow);
}

.chart-title {
  margin: 0;
  font-size: 15px;
  font-weight: 650;
  color: var(--text-color);
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.chart-desc {
  margin: 0 0 12px;
  font-size: 12px;
  color: var(--panel-muted, #57534e);
}

.chart-wrapper,
.radar-wrapper {
  height: 260px;
}

.chart-wrapper--compact {
  height: 210px;
}

.radar-wrapper {
  min-height: 280px;
}

.echart {
  width: 100%;
  height: 100%;
}

.chart-empty {
  padding: 20px 0;
}

.section-title {
  margin: 0;
  font-size: 15px;
  font-weight: 650;
  color: var(--text-color);
}

.recent-section {
  margin-top: 8px;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 8px;
  box-shadow: var(--card-shadow);
  padding: 16px;
}

.recent-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.recent-item {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  background: var(--panel-bg);
  border-radius: 8px;
  border: 1px solid var(--card-border);
  cursor: pointer;
  font-size: 13px;
}

.recent-item:hover {
  background: var(--panel-hover);
}

.recent-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.recent-dot.status-success {
  background: var(--status-success-color);
}

.recent-dot.status-failed {
  background: var(--status-fail-color);
}

.recent-dot.status-default {
  background: var(--status-default-color);
}

.recent-run {
  font-family: 'JetBrains Mono', ui-monospace, monospace;
  color: var(--text-color-secondary);
  min-width: 72px;
}

.recent-task {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--text-color);
}

.recent-meta {
  color: var(--text-color-secondary);
  font-size: 12px;
}

.recent-error {
  width: 100%;
  font-size: 11px;
  color: var(--status-fail-color);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  margin-top: 2px;
}

.quality-section {
  margin-bottom: 20px;
}

.quality-cards {
  display: flex;
  gap: 16px;
  flex-wrap: wrap;
}

.quality-card {
  background: var(--panel-surface, #fdfcfa);
  border-radius: 12px;
  padding: 16px 20px;
  border: 1px solid var(--panel-border, #e8e4dd);
  min-width: 160px;
}

.quality-value {
  display: block;
  font-size: 20px;
  font-weight: 700;
  color: var(--panel-text, #1c1917);
}

.quality-label {
  font-size: 12px;
  color: var(--panel-muted, #57534e);
  margin-top: 4px;
}

.explore-map {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 260px;
  overflow: auto;
}

.explore-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px solid var(--card-border);
  font-size: 13px;
}

.explore-item.clickable {
  cursor: pointer;
}

.explore-item.clickable:hover {
  background: var(--panel-hover);
}

.explore-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 500;
  color: var(--text-color);
}

.explore-count {
  color: var(--text-color-secondary);
  font-size: 12px;
}

.explore-last {
  font-size: 12px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
}

.explore-error {
  font-size: 11px;
  color: var(--status-fail-color);
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.explore-last.status-success { color: var(--status-success-color); }
.explore-last.status-failed { color: var(--status-fail-color); }
.explore-last.status-default { color: var(--status-default-color); }

.bad-case-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.error-stats-list {
  max-height: 280px;
  overflow-y: auto;
}

.bad-case-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 8px 12px;
  background: var(--panel-bg);
  border-radius: 8px;
  border: 1px solid var(--card-border);
  font-size: 13px;
}

.bad-case-label {
  flex: 1;
  min-width: 0;
  color: var(--text-color);
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.bad-case-count {
  flex-shrink: 0;
  color: var(--text-color-secondary);
  font-family: 'JetBrains Mono', ui-monospace, monospace;
}

@media (max-width: 900px) {
  .kpi-row {
    grid-template-columns: repeat(2, 1fr);
  }
  .stats-layout,
  .stats-main,
  .overview-strip {
    grid-template-columns: 1fr;
  }
}
</style>
