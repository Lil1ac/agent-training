<!--
  我的执行统计（学生端）：KPI、执行趋势、按任务完成情况、状态分布饼图、能力雷达。
  路由：/learning/my-statistics
-->
<template>
  <div class="my-stats-container">
    <div class="stats-header glass-panel">
      <h2 class="page-title">我的统计</h2>
      <p class="page-desc">编排调优过程、成本意识、探索广度与质量认可。</p>
    </div>

    <div v-loading="loading" class="stats-body">
      <template v-if="!currentUserId">
        <el-empty description="请先登录后查看我的统计" :image-size="80" />
      </template>
      <template v-else>
        <!-- KPI 卡片 -->
        <div class="kpi-row">
          <div class="kpi-card">
            <div class="kpi-value">{{ dashboardStats?.todayCount ?? 0 }}</div>
            <div class="kpi-label">今日实验数</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-value">{{ dashboardStats?.totalCount ?? 0 }}</div>
            <div class="kpi-label">总实验数</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-value">{{ successRateText }}</div>
            <div class="kpi-label">平均成功率</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-value">{{ avgDurationText }}</div>
            <div class="kpi-label">平均耗时</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-value">{{ dashboardStats?.satisfiedCount ?? 0 }}</div>
            <div class="kpi-label">最佳 Prompt 标记</div>
          </div>
        </div>

        <!-- 满意与质量 -->
        <div class="quality-section">
          <h3 class="section-title">质量认可</h3>
          <div class="quality-cards">
            <div class="quality-card">
              <span class="quality-value">{{ dashboardStats?.satisfiedCount ?? 0 }}</span>
              <span class="quality-label">满意标记次数</span>
            </div>
            <div class="quality-card">
              <span class="quality-value">{{ satisfiedRatioText }}</span>
              <span class="quality-label">满意占比（占已完成）</span>
            </div>
          </div>
        </div>

        <!-- 图表区 -->
        <div class="charts-row">
          <div class="chart-card chart-card--wide">
            <h3 class="chart-title">我的调优曲线（耗时与单位任务 Token 成本）</h3>
            <div class="chart-wrapper">
              <v-chart v-if="tuningCurveData.length" class="echart" :option="tuningCurveOption" autoresize />
              <el-empty v-else description="完成几次编排运行后展示调优曲线" :image-size="60" class="chart-empty" />
            </div>
          </div>
        </div>
        <div class="charts-row">
          <div class="chart-card chart-card--wide">
            <h3 class="chart-title">我的执行趋势（近 7 天）</h3>
            <div class="chart-wrapper">
              <v-chart v-if="dailyStats.length" class="echart" :option="lineOption" autoresize />
              <el-empty v-else description="暂无近期数据" :image-size="60" class="chart-empty" />
            </div>
          </div>
        </div>
        <!-- 按任务成功率（编排复杂度-稳定性简化版） -->
        <div class="charts-row">
          <div class="chart-card chart-card--wide">
            <h3 class="chart-title">按任务成功率</h3>
            <p class="chart-desc">有限节点内高成功率体现编排水平</p>
            <div class="chart-wrapper">
              <v-chart v-if="taskSuccessRateBarData.length" class="echart" :option="taskSuccessRateBarOption" autoresize />
              <el-empty v-else description="暂无任务执行数据" :image-size="60" class="chart-empty" />
            </div>
          </div>
        </div>
        <div class="charts-row">
          <div class="chart-card">
            <h3 class="chart-title">各编排任务尝试情况</h3>
            <div class="explore-map">
              <div
                v-for="item in taskExploreList"
                :key="item.taskId"
                class="explore-item"
                :class="{ clickable: item.lastTrace }"
                @click="item.lastTrace && goToTrace(item.lastTrace)"
              >
                <span class="explore-name" :title="item.taskName">{{ item.taskName }}</span>
                <span class="explore-count">共 {{ item.totalCount }} 次</span>
                <span class="explore-last" :class="getStatusClass(item.lastStatus)">
                  {{ item.lastStatusLabel }}<template v-if="item.lastFeedbackLabel"> · {{ item.lastFeedbackLabel }}</template>
                  <template v-if="item.lastErrorLabel">
                    <span class="explore-error" :title="item.lastErrorLabel">{{ item.lastErrorLabel }}</span>
                  </template>
                </span>
              </div>
              <el-empty v-if="taskExploreList.length === 0" description="暂无编排任务记录" :image-size="50" />
            </div>
          </div>
          <div class="chart-card">
            <h3 class="chart-title">结果概览</h3>
            <div class="chart-wrapper">
              <v-chart v-if="statusPieData.length" class="echart" :option="statusPieOption" autoresize />
              <el-empty v-else description="暂无执行记录" :image-size="60" class="chart-empty" />
            </div>
          </div>
          <div class="chart-card">
            <h3 class="chart-title">模式偏好</h3>
            <div class="chart-wrapper">
              <v-chart v-if="modePieData.length" class="echart" :option="modePieOption" autoresize />
              <el-empty v-else description="暂无数据" :image-size="50" class="chart-empty" />
            </div>
          </div>
          <div class="chart-card">
            <h3 class="chart-title">失败原因统计</h3>
            <p class="chart-desc">按引擎返回的错误类型聚合（自动识别）</p>
            <div v-if="errorStats.length > 0" class="bad-case-list error-stats-list">
              <div v-for="(item, idx) in errorStats" :key="idx" class="bad-case-item">
                <span class="bad-case-label" :title="item.label">{{ item.label }}</span>
                <span class="bad-case-count">{{ item.count }} 次</span>
              </div>
            </div>
            <el-empty v-else description="暂无失败记录" :image-size="50" class="chart-empty" />
          </div>
          <div class="chart-card">
            <h3 class="chart-title">薄弱环节 · Bad Case 分布</h3>
            <p class="chart-desc">在执行记录中对失败/停止打标后汇聚</p>
            <div v-if="badCaseStats.length > 0" class="bad-case-list">
              <div v-for="item in badCaseStats" :key="item.tag" class="bad-case-item">
                <span class="bad-case-label">{{ badCaseTagLabel(item.tag) }}</span>
                <span class="bad-case-count">{{ item.count }} 次</span>
              </div>
            </div>
            <el-empty v-else description="暂无失败原因打标" :image-size="50" class="chart-empty" />
          </div>
        </div>
        <div class="charts-row">
          <div class="chart-card chart-card--full">
            <h3 class="chart-title">编排能力画像 · 五维雷达</h3>
            <div class="radar-wrapper">
              <v-chart v-if="radarOption.radar?.indicator?.length" class="echart" :option="radarOption" autoresize />
              <el-empty v-else description="完成编排运行后生成能力雷达" :image-size="80" />
            </div>
          </div>
        </div>

        <!-- 最近执行摘要 -->
        <div v-if="recentTraces.length > 0" class="recent-section">
          <h3 class="section-title">最近执行</h3>
          <div class="recent-list">
            <div
              v-for="t in recentTraces"
              :key="t.id"
              class="recent-item"
              :title="(t.status || '').toUpperCase() === 'FAILED' ? getTraceErrorLabel(t) : undefined"
              @click="goToTrace(t)"
            >
              <span class="recent-dot" :class="getStatusClass(t.status)" />
              <span class="recent-run">#{{ runIdShort(t) }}</span>
              <span class="recent-task">{{ taskName(t.taskId) }}</span>
              <span class="recent-meta">{{ formatDurationMs(t.durationMs) }} · {{ formatDate(t.createdAt) }}</span>
              <span v-if="(t.status || '').toUpperCase() === 'FAILED' && getTraceErrorLabel(t)" class="recent-error">{{ getTraceErrorLabel(t) }}</span>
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
import { BarChart, LineChart, PieChart, RadarChart } from 'echarts/charts'
import { TooltipComponent, LegendComponent, GridComponent } from 'echarts/components'
import VChart from 'vue-echarts'
import type { ExecutionTrace } from '@/api/types'

use([CanvasRenderer, BarChart, LineChart, PieChart, RadarChart, TooltipComponent, LegendComponent, GridComponent])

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
      { name: '耗时(ms)', type: 'line', data: list.map(x => x.ms), smooth: true, itemStyle: { color: '#0d5c54' } },
      { name: 'Token（单位任务成本）', type: 'line', yAxisIndex: 1, data: list.map(x => x.tokens), smooth: true, itemStyle: { color: '#b45309' } }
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
    { value: succeeded, name: '成功', itemStyle: { color: '#0d5c54' } },
    { value: failed, name: '失败', itemStyle: { color: '#b91c1c' } },
    { value: stopped, name: '停止', itemStyle: { color: '#a8a29e' } }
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
    series: [{ name: '执行次数', type: 'line', data: counts, smooth: true, itemStyle: { color: '#0d5c54' }, areaStyle: { color: 'rgba(13, 92, 84, 0.2)' } }]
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
    { value: s, name: '标准演练', itemStyle: { color: '#0d5c54' } },
    { value: e, name: '自由实验', itemStyle: { color: '#b45309' } }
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
    series: [{ type: 'bar', data: data.map((d) => d.value).reverse(), itemStyle: { color: '#0d5c54' }, barMaxWidth: 28 }]
  }
})

const radarOption = computed(() => {
  const stats = dashboardStats.value
  const totalCount = stats?.totalCount ?? 0
  const successRate = stats?.successRate ?? 0
  const avgTokens = stats?.avgTokens ?? 0
  const satisfiedCount = stats?.satisfiedCount ?? 0
  const satisfiedRatio = totalCount > 0 ? satisfiedCount / totalCount : 0
  const tokenScore = avgTokens <= 0 ? 50 : Math.min(100, Math.max(0, 150 - (avgTokens / 500)))
  const taskCount = taskExploreList.value.length
  const toolScore = Math.min(100, taskCount * 25)
  const indicators = [
    { name: '稳定性', max: 100 },
    { name: '逻辑严密性', max: 100 },
    { name: '资源掌控力', max: 100 },
    { name: '反馈响应力', max: 100 },
    { name: '工具熟练度', max: 100 }
  ]
  const values = [
    Math.round((successRate ?? 0) * 100),
    totalCount > 0 ? Math.round(50 + successRate * 50) : 0,
    Math.round(tokenScore),
    Math.round(satisfiedRatio * 100),
    toolScore
  ]
  return {
    backgroundColor: 'transparent',
    tooltip: {},
    radar: {
      indicator: indicators,
      splitArea: { areaStyle: { color: ['rgba(13, 92, 84, 0.06)', 'rgba(13, 92, 84, 0.02)'] } },
      axisLine: { lineStyle: { color: '#e8e4dd' } },
      splitLine: { lineStyle: { color: '#e8e4dd' } }
    },
    series: [
      {
        type: 'radar',
        data: [{ value: values, name: '能力', areaStyle: { color: 'rgba(13, 92, 84, 0.22)' }, lineStyle: { color: '#0d5c54' }, itemStyle: { color: '#0d5c54' } }]
      }
    ]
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
    await Promise.all(
      tasks.value.map(async task => {
        try {
          const s = await executionTraceApi.getDashboardStats({ userId: currentUserId.value, taskId: task.id })
          taskStats.set(task.id, { totalCount: s?.totalCount ?? 0, successRate: s?.successRate ?? null })
        } catch {
          taskStats.set(task.id, { totalCount: 0, successRate: null })
        }
      })
    )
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

onMounted(() => loadData())
</script>

<style scoped>
.my-stats-container {
  height: 100%;
  box-sizing: border-box;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--panel-bg, #f5f2ed);
}

.glass-panel {
  background: var(--panel-surface, #fdfcfa);
  border-radius: 12px;
  border: 1px solid var(--panel-border, #e8e4dd);
  padding: 18px 20px;
  margin-bottom: 20px;
  box-shadow: 0 2px 12px rgba(28, 25, 23, 0.04);
}

.stats-header .page-title {
  margin: 0 0 6px;
  font-family: var(--student-font-title, 'Instrument Serif', Georgia, serif);
  font-size: 1.125rem;
  font-weight: 400;
  color: var(--panel-text, #1c1917);
}

.stats-header .page-desc {
  margin: 0 0 0;
  font-size: 0.8125rem;
  color: var(--panel-muted, #57534e);
}

.stats-body {
  flex: 1;
  min-height: 200px;
  overflow: auto;
}

.kpi-row {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 16px;
  margin-bottom: 20px;
}

.kpi-card {
  background: var(--panel-surface, #fdfcfa);
  border-radius: 12px;
  padding: 18px;
  border: 1px solid var(--panel-border, #e8e4dd);
  box-shadow: 0 2px 12px rgba(28, 25, 23, 0.04);
}

.kpi-value {
  font-size: 22px;
  font-weight: 700;
  color: var(--panel-text, #1c1917);
  font-family: 'JetBrains Mono', ui-monospace, monospace;
}

.kpi-label {
  font-size: 12px;
  color: var(--panel-muted, #57534e);
  margin-top: 4px;
}

.charts-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
  margin-bottom: 20px;
}

.chart-card {
  background: var(--panel-surface, #fdfcfa);
  border-radius: 12px;
  padding: 20px;
  border: 1px solid var(--panel-border, #e8e4dd);
  box-shadow: 0 2px 12px rgba(28, 25, 23, 0.04);
}

.chart-card--wide {
  grid-column: 1 / -1;
}

.chart-card--full {
  grid-column: 1 / -1;
}

.chart-title {
  margin: 0 0 6px;
  font-family: var(--student-font-title, 'Instrument Serif', Georgia, serif);
  font-size: 0.9375rem;
  font-weight: 400;
  color: var(--panel-text, #1c1917);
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
  margin: 0 0 12px;
  font-family: var(--student-font-title, 'Instrument Serif', Georgia, serif);
  font-size: 0.9375rem;
  font-weight: 400;
  color: var(--panel-text, #1c1917);
}

.recent-section {
  margin-top: 8px;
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
  background: var(--panel-surface, #fdfcfa);
  border-radius: 10px;
  border: 1px solid var(--panel-border, #e8e4dd);
  cursor: pointer;
  font-size: 13px;
}

.recent-item:hover {
  background: var(--panel-hover, #ebe7e0);
}

.recent-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.recent-dot.status-success {
  background: var(--student-accent, #0d5c54);
}

.recent-dot.status-failed {
  background: #b91c1c;
}

.recent-dot.status-default {
  background: var(--panel-muted, #a8a29e);
}

.recent-run {
  font-family: 'JetBrains Mono', ui-monospace, monospace;
  color: var(--panel-muted, #57534e);
  min-width: 72px;
}

.recent-task {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--panel-text, #1c1917);
}

.recent-meta {
  color: var(--panel-muted, #57534e);
  font-size: 12px;
}

.recent-error {
  width: 100%;
  font-size: 11px;
  color: #b91c1c;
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
  border: 1px solid var(--panel-border, #e8e4dd);
  font-size: 13px;
}

.explore-item.clickable {
  cursor: pointer;
}

.explore-item.clickable:hover {
  background: var(--panel-hover, #ebe7e0);
}

.explore-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 500;
  color: var(--panel-text, #1c1917);
}

.explore-count {
  color: var(--panel-muted, #57534e);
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
  color: #b91c1c;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.explore-last.status-success { color: var(--student-accent, #0d5c54); }
.explore-last.status-failed { color: #b91c1c; }
.explore-last.status-default { color: var(--panel-muted, #a8a29e); }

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
  background: var(--panel-surface, #fdfcfa);
  border-radius: 8px;
  border: 1px solid var(--panel-border, #e8e4dd);
  font-size: 13px;
}

.bad-case-label {
  flex: 1;
  min-width: 0;
  color: var(--panel-text, #1c1917);
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.bad-case-count {
  flex-shrink: 0;
  color: var(--panel-muted, #57534e);
  font-family: 'JetBrains Mono', ui-monospace, monospace;
}

@media (max-width: 900px) {
  .kpi-row {
    grid-template-columns: repeat(2, 1fr);
  }
  .charts-row {
    grid-template-columns: 1fr;
  }
}
</style>
