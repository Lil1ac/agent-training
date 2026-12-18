<!--
  我的执行统计（学生端）：执行概览、趋势、任务表现和失败归因。
  路由：/learning/my-statistics
-->
<template>
  <div class="my-stats">
    <div v-loading="loading" class="my-stats__body">
      <div class="my-stats__bar">
        <h2>运行概览</h2>
        <div class="my-stats__bar-fields">
          <el-select v-model="filterTaskId" placeholder="全部任务" clearable filterable aria-label="按任务筛选统计" class="bar-select" @change="loadData">
            <el-option v-for="t in tasks" :key="t.id" :label="t.name || t.id" :value="t.id" />
          </el-select>
        </div>
        <el-button :icon="Refresh" :loading="loading" @click="loadData">刷新</el-button>
      </div>
      <template v-if="!currentUserId">
        <el-empty description="请先登录后查看我的统计" :image-size="72" />
      </template>
      <el-empty v-else-if="loadFailed" description="暂时无法加载统计" :image-size="72">
        <el-button @click="loadData">重新加载</el-button>
      </el-empty>
      <template v-else>
        <dl class="kpi-row">
          <div><dt>今日运行</dt><dd>{{ dashboardStats?.todayCount ?? '—' }}</dd></div>
          <div><dt>累计运行</dt><dd>{{ dashboardStats?.totalCount ?? '—' }}</dd></div>
          <div><dt>运行成功率</dt><dd>{{ successRateText }}</dd></div>
          <div><dt>平均耗时</dt><dd>{{ avgDurationText }}</dd></div>
        </dl>

        <!-- 尚无记录时合并图表空态，避免首屏连续出现多个相同提示。 -->
        <el-empty v-if="!loading && dashboardStats?.totalCount === 0 && !recentTraces.length"
          :description="filterTaskId ? '该任务还没有运行记录' : '运行工作流后可在这里查看统计'" :image-size="72">
          <el-button v-if="filterTaskId" @click="showAllTasks">查看全部任务统计</el-button>
          <el-button v-else type="primary" @click="router.push({ name: 'learning-dashboard' })">前往题库</el-button>
        </el-empty>
        <div v-else class="stats-grid">
          <div class="stats-grid__main">
            <article class="chart-card">
              <div class="chart-card__head">
                <h3 class="chart-card__title">近 7 天运行次数</h3>
              </div>
              <div class="chart-card__body chart-card__body--tall">
                <v-chart v-if="dailyStats.length" class="chart" :option="lineOption" autoresize />
                <el-empty v-else description="暂无近期数据" :image-size="52" class="chart-empty" />
              </div>
            </article>

            <article class="chart-card">
              <div class="chart-card__head">
                <h3 class="chart-card__title">各任务运行成功率</h3>
                <span v-if="taskExploreList.length">
                  已练 {{ taskExploreList.length }} 项<template v-if="taskSuccessRateBarData.length < taskExploreList.length">，展示 {{ taskSuccessRateBarData.length }} 项</template>
                </span>
              </div>
              <div class="chart-card__body chart-card__body--tall">
                <v-chart v-if="taskSuccessRateBarData.length" class="chart" :option="taskSuccessRateBarOption" autoresize />
                <el-empty v-else description="暂无任务执行数据" :image-size="52" class="chart-empty" />
              </div>
            </article>

            <article class="chart-card">
              <div class="chart-card__head">
                <h3 class="chart-card__title">耗时与 Token</h3>
                <span v-if="traceListForCurve.length">最近 {{ traceListForCurve.length }} 次运行</span>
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
                  :role="item.lastTrace ? 'button' : undefined" :tabindex="item.lastTrace ? 0 : undefined"
                  @keydown.enter.prevent="item.lastTrace && goToTrace(item.lastTrace)"
                  @keydown.space.prevent="item.lastTrace && goToTrace(item.lastTrace)"
                  @click="item.lastTrace && goToTrace(item.lastTrace)"
                >
                  <span class="task-explore-item__name" :title="item.taskName">{{ item.taskName }}</span>
                  <span class="task-explore-item__count">共 {{ item.totalCount }} 次</span>
                  <span class="task-explore-item__status" :class="'task-explore-item__status--' + getStatusKey(item.lastStatus)">
                    {{ item.lastStatusLabel }}
                  </span>
                  <span v-if="item.lastErrorLabel" class="task-explore-item__error">{{ item.lastErrorLabel }}</span>
                </div>
                <el-empty v-if="taskExploreList.length === 0" description="暂无任务记录" :image-size="44" />
              </div>
            </article>
          </div>

          <!-- 结果与模式分别统计，避免将运行成功率理解为交卷通过率。 -->
          <aside class="stats-grid__side">
            <article class="chart-card">
              <div class="chart-card__head">
                <h3 class="chart-card__title">运行结果</h3>
              </div>
              <div class="chart-card__body chart-card__body--compact">
                <v-chart v-if="statusPieData.length" class="chart" :option="statusPieOption" autoresize />
                <el-empty v-else description="暂无执行记录" :image-size="48" class="chart-empty" />
              </div>
            </article>

            <article class="chart-card">
              <div class="chart-card__head">
                <h3 class="chart-card__title">运行模式</h3>
                <span v-if="modePieData.length">{{ dominantModeText }}</span>
              </div>
              <div class="chart-card__body chart-card__body--compact">
                <v-chart v-if="modePieData.length" class="chart" :option="modePieOption" autoresize />
                <el-empty v-else description="暂无数据" :image-size="44" class="chart-empty" />
              </div>
            </article>

            <article class="chart-card">
              <div class="chart-card__head">
                <h3 class="chart-card__title">失败原因</h3>
                <span v-if="failedTracesForErrorStats.length">最近 {{ failedTracesForErrorStats.length }} 次失败</span>
              </div>
              <div v-if="errorStats.length > 0" class="tag-list">
                <div v-for="(item, idx) in errorStats" :key="idx" class="tag-list__item">
                  <span class="tag-list__label">{{ item.label }}</span>
                  <span class="tag-list__count">{{ item.count }} 次</span>
                </div>
              </div>
              <el-empty v-else description="暂无失败记录" :image-size="44" class="chart-empty" />
            </article>
          </aside>
        </div>

        <!-- Recent Traces -->
        <div v-if="recentTraces.length > 0" class="recent-section">
          <h3 class="recent-section__title">最近运行</h3>
          <div class="recent-list">
            <div
              v-for="t in recentTraces"
              :key="t.id"
              class="recent-item"
              role="button" tabindex="0" @keydown.enter.prevent="goToTrace(t)" @keydown.space.prevent="goToTrace(t)"
              @click="goToTrace(t)"
            >
              <span class="task-explore-item__status" :class="'task-explore-item__status--' + getStatusKey(t.status)">
                {{ traceStatusLabel(t.status) }}
              </span>
              <span class="recent-item__run">#{{ runIdShort(t) }}</span>
              <span class="recent-item__task" :title="taskName(t.taskId)">{{ taskName(t.taskId) }}</span>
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
import { distributionOption, useChartPalette } from '@/composables/useChartPalette'
import { useRouter } from 'vue-router'
import { Refresh } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import executionTraceApi from '@/api/executionTraceApi'
import type { Task } from '@/api/types'
import type { DashboardStatsResponse } from '@/api/executionTraceApi'
import { formatDurationMs, traceStatusLabel } from '@/utils/executionTraceFormat'
import { getSummaryFromParsedLogs, getWorkflowErrorFromTrace } from '@/utils/executionTraceParse'
import { workflowErrorToChinese } from '@/utils/workflowErrorI18n'
import useAuth from '@/composables/useAuth'
import { use } from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'
import { BarChart, LineChart, PieChart } from 'echarts/charts'
import { TitleComponent, TooltipComponent, LegendComponent, GridComponent } from 'echarts/components'
import { LegacyGridContainLabel } from 'echarts/features'
import VChart from 'vue-echarts'
import type { ExecutionTrace } from '@/api/types'

use([CanvasRenderer, BarChart, LineChart, PieChart, TitleComponent, TooltipComponent, LegendComponent, GridComponent, LegacyGridContainLabel])

const { user } = useAuth()
const router = useRouter()
const loading = ref(false)
const loadFailed = ref(false)
const filterTaskId = ref('')
const dashboardStats = ref<DashboardStatsResponse | null>(null)
const dailyStats = ref<Array<{ date: string; count: number }>>([])
const taskStatsByTask = ref<Map<string, { totalCount: number; successRate: number | null }>>(new Map())
const tasks = ref<Task[]>([])
const recentTraces = ref<ExecutionTrace[]>([])
const traceListForCurve = ref<ExecutionTrace[]>([])
const lastRunByTaskId = ref<Map<string, ExecutionTrace>>(new Map())
const statsByMode = ref<{ standard: number; experiment: number }>({ standard: 0, experiment: 0 })
const failedTracesForErrorStats = ref<ExecutionTrace[]>([])
const chartPalette = useChartPalette()

const currentUserId = computed(() => user.value?.id ?? '')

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

const dominantModeText = computed(() => {
  const { standard, experiment } = statsByMode.value
  if (standard + experiment === 0) return '暂无'
  if (standard === experiment) return '两种模式次数相同'
  return standard > experiment ? '标准演练更多' : '自由实验更多'
})

const tuningCurveData = computed(() => {
  const list = traceListForCurve.value
  return list
    .map((t, i) => {
      const ms = t.durationMs ?? 0
      const summary = getSummaryFromParsedLogs(t.parsedLogs)
      const tokens = t.totalTokens ?? (summary?.total_tokens as number) ?? 0
      return { index: i + 1, ms, tokens, date: t.createdAt ? t.createdAt.slice(0, 10) : '' }
    })
    .filter(x => x.ms > 0 || x.tokens > 0)
})

const tuningCurveOption = computed(() => {
  const list = tuningCurveData.value
  if (list.length === 0) return {}
  return {
    animation: chartPalette.value.animation,
    tooltip: { ...chartPalette.value.tooltip, trigger: 'axis' },
    legend: { data: ['耗时(ms)', 'Token'], bottom: 0, textStyle: { color: chartPalette.value.muted } },
    grid: { left: 6, right: 24, bottom: '15%', top: '8%', containLabel: true },
    xAxis: { ...chartPalette.value.categoryAxis, type: 'category', data: list.map(x => `#${x.index}`), boundaryGap: false },
    yAxis: [{ ...chartPalette.value.valueAxis, type: 'value', name: '耗时(ms)' }, { ...chartPalette.value.valueAxis, type: 'value', name: 'Token' }],
    series: [
      { name: '耗时(ms)', type: 'line', data: list.map(x => x.ms), smooth: false, itemStyle: { color: chartPalette.value.primary } },
      { name: 'Token', type: 'line', yAxisIndex: 1, data: list.map(x => x.tokens), smooth: false, itemStyle: { color: chartPalette.value.accent } }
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
      const lastStatusLabel = traceStatusLabel(status)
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
    animation: chartPalette.value.animation,
    tooltip: { ...chartPalette.value.tooltip, trigger: 'axis' },
    grid: { left: 6, right: 24, bottom: '5%', top: '8%', containLabel: true },
    xAxis: { ...chartPalette.value.categoryAxis, type: 'category', data: dates, boundaryGap: false },
    yAxis: { ...chartPalette.value.valueAxis, type: 'value', minInterval: 1 },
    series: [{ name: '执行次数', type: 'line', data: counts, smooth: false, itemStyle: { color: chartPalette.value.primary }, areaStyle: { opacity: 0.08 } }]
  }
})

const statusPieOption = computed(() => distributionOption('状态', statusPieData.value, chartPalette.value))

const modePieData = computed(() => {
  const s = statsByMode.value.standard
  const e = statsByMode.value.experiment
  if (s + e === 0) return []
  return [
    { value: s, name: '标准演练', itemStyle: { color: chartPalette.value.primary } },
    { value: e, name: '自由实验', itemStyle: { color: chartPalette.value.accent } }
  ].filter(d => d.value > 0)
})

const modePieOption = computed(() => distributionOption('模式', modePieData.value, chartPalette.value))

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
    animation: chartPalette.value.animation,
    tooltip: { ...chartPalette.value.tooltip, trigger: 'axis' },
    grid: { left: 0, right: 20, bottom: 6, top: 6, containLabel: true },
    xAxis: { ...chartPalette.value.valueAxis, type: 'value', max: 100, axisLabel: { color: chartPalette.value.muted, formatter: '{value}%', hideOverlap: true } },
    yAxis: { ...chartPalette.value.categoryAxis, type: 'category', data: data.map((d) => d.name).reverse(), axisLabel: { color: chartPalette.value.muted, overflow: 'truncate', width: 104 } },
    series: [{ type: 'bar', data: data.map((d) => d.value).reverse(), itemStyle: { color: chartPalette.value.primary, borderRadius: [0, 5, 5, 0] }, barMaxWidth: 20 }]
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

function showAllTasks() {
  filterTaskId.value = ''
  void loadData()
}

async function loadData() {
  if (!currentUserId.value) return
  loading.value = true
  loadFailed.value = false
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
    loadFailed.value = true
    console.error('加载我的统计失败', e)
  } finally {
    loading.value = false
  }
}

onMounted(loadData)
</script>

<style scoped>
.my-stats {
  --ms-text: var(--student-text);
  --ms-muted: var(--student-muted);
  --ms-surface: var(--student-surface);
  --ms-border: var(--student-border);
  --ms-shadow: var(--portal-shadow);
  --ms-hover: var(--panel-hover);
  --ms-danger: var(--status-fail-color);
  --ms-success: var(--status-success-color);
  --ms-radius: var(--portal-radius);
  max-width: 1360px;
  margin-inline: auto;
}

/* Toolbar */

.my-stats__bar {
  display: flex; align-items: center; gap: 12px; flex-wrap: wrap;
}
.my-stats__bar h2 {
  margin: 0 auto 0 0; font-size: 18px; color: var(--ms-text); line-height: 1.4;
}
.bar-select { width: clamp(185px, 22vw, 300px); }
.my-stats__body { display: flex; flex-direction: column; gap: 16px; padding-bottom: 24px; }
.kpi-row {
  display: grid;
  grid-template-columns: repeat(4, minmax(0,1fr));
  border: 1px solid var(--ms-border);
  border-radius: var(--ms-radius);
  background: var(--ms-surface);
  padding: 18px 0;
  margin: 0;
}
.kpi-row > div { padding-inline: clamp(14px, 2vw, 24px); }
.kpi-row > div + div { border-left: 1px solid var(--ms-border); }
.kpi-row dt, .chart-card__head span { font-size: 13px; color: var(--ms-muted); }
.kpi-row dd {
  margin: 4px 0 0;
  font-size: clamp(21px, 1.85vw, 27px);
  line-height: 1.25;
  font-variant-numeric: tabular-nums;
  font-weight: 650;
  color: var(--ms-text);
  overflow-wrap: anywhere;
}
.stats-grid { display: grid; grid-template-columns: minmax(0,1.65fr) minmax(260px,1fr); gap: 16px; align-items: start; }
.stats-grid__main { display: grid; grid-template-columns: minmax(0,1fr); gap: 16px; min-width: 0; }

.stats-grid__side {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-width: 0;
}

/* 图表 */

.chart-card {
  background: var(--ms-surface);
  border: 1px solid var(--ms-border);
  border-radius: var(--ms-radius);
  box-shadow: var(--ms-shadow);
  padding: 16px 18px;
}

.chart-card__head {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: baseline;
  gap: 6px;
  margin-bottom: 12px;
}

.chart-card__title {
  margin: 0;
  font-size: 16px;
  font-weight: 650;
  color: var(--ms-text);
}

.chart-card__body {
  height: 260px;
}

.chart-card__body--tall, .chart-card__body--compact { height: 228px; }
.chart-card__body:has(.chart-empty) { height: auto; }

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
  max-height: 260px;
  overscroll-behavior: contain;
  overflow: auto;
}

.task-explore-item {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 12px 4px;
  font-size: 13px;
  transition: background-color 0.15s;
}

.task-explore-item--clickable {
  cursor: pointer;
}

.task-explore-item + .task-explore-item, .recent-item + .recent-item, .tag-list__item + .tag-list__item {
  border-top: 1px solid var(--portal-line);
}
@media (hover: hover) {
  .task-explore-item--clickable:hover, .recent-item:hover { background: var(--ms-hover); }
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
  font-size: 12px;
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
  padding: 10px 0;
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
  font-family: var(--font-mono);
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
  padding: 12px 4px;
  cursor: pointer;
  font-size: 13px;
  transition: background-color 0.15s;
}

.recent-item .task-explore-item__status { min-width: 3em; }

.recent-item__run {
  font-family: var(--font-mono);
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
  font-size: 12px;
  color: var(--ms-danger);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ═══ Responsive ═══ */

@media (max-width: 960px) {
  .stats-grid { grid-template-columns: minmax(0, 1fr); }
}
@media (max-width: 620px) {
  .my-stats__bar h2 { flex-basis: 100%; }
  .my-stats__bar-fields { flex: 1; }
  .bar-select { width: 100%; }
  .kpi-row { grid-template-columns: repeat(2,minmax(0,1fr)); gap: 14px 0; padding: 14px 0; }
  .kpi-row > div:nth-child(3) { border-left: 0; }
  .recent-item { gap: 6px 10px; }
  .recent-item__task { min-width: 90px; }
  .recent-item__meta { width: 100%; padding-left: 46px; }
  .chart-card { padding: 14px; }
  .chart-card__body--tall { height: 205px; }
}
</style>
