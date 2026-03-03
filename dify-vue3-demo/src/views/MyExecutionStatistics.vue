<!--
  我的执行统计（学生端）：KPI、执行趋势、按任务完成情况、状态分布饼图、能力雷达。
  路由：/my-statistics
-->
<template>
  <div class="my-stats-container">
    <div class="stats-header glass-panel">
      <h2 class="page-title">我的统计</h2>
      <p class="page-desc">调优过程、成本意识、探索广度与质量认可。</p>
    </div>

    <div v-loading="loading" class="stats-body">
      <template v-if="!currentUserId">
        <el-empty description="请先登录后查看我的统计" :image-size="80" />
      </template>
      <template v-else>
        <!-- 轻量成就 -->
        <div v-if="achievements.length > 0" class="achievements-section">
          <h3 class="section-title">我的成就</h3>
          <div class="achievements-grid">
            <div v-for="a in achievements" :key="a.id" class="achievement-badge" :class="{ unlocked: a.unlocked }">
              <span class="badge-icon">{{ a.icon }}</span>
              <span class="badge-name">{{ a.name }}</span>
              <span class="badge-desc">{{ a.desc }}</span>
            </div>
          </div>
        </div>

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
            <h3 class="chart-title">我的调优曲线（最近执行：耗时）</h3>
            <div class="chart-wrapper">
              <v-chart v-if="tuningCurveData.length" class="echart" :option="tuningCurveOption" autoresize />
              <el-empty v-else description="执行几次实验后展示调优曲线" :image-size="60" class="chart-empty" />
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
        <div class="charts-row">
          <div class="chart-card">
            <h3 class="chart-title">任务探索地图</h3>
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
                </span>
              </div>
              <el-empty v-if="taskExploreList.length === 0" description="暂无探索记录" :image-size="50" />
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
        </div>
        <div class="charts-row">
          <div class="chart-card chart-card--full">
            <h3 class="chart-title">能力评估 · 五维雷达</h3>
            <div class="radar-wrapper">
              <v-chart v-if="radarOption.radar?.indicator?.length" class="echart" :option="radarOption" autoresize />
              <el-empty v-else description="完成实验后生成能力雷达" :image-size="80" />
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
              @click="goToTrace(t)"
            >
              <span class="recent-dot" :class="getStatusClass(t.status)" />
              <span class="recent-run">#{{ runIdShort(t) }}</span>
              <span class="recent-task">{{ taskName(t.taskId) }}</span>
              <span class="recent-meta">{{ formatDurationMs(t.durationMs) }} · {{ formatDate(t.createdAt) }}</span>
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
import { getSummaryFromParsedLogs } from '@/utils/executionTraceParse'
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
    legend: { data: ['耗时(ms)', 'Token 数'], bottom: 0 },
    grid: { left: '3%', right: '4%', bottom: '15%', top: '8%', containLabel: true },
    xAxis: { type: 'category', data: list.map(x => `#${x.index}`), boundaryGap: false },
    yAxis: [{ type: 'value', name: '耗时(ms)' }, { type: 'value', name: 'Token' }],
    series: [
      { name: '耗时(ms)', type: 'line', data: list.map(x => x.ms), smooth: true, itemStyle: { color: '#0ea5e9' } },
      { name: 'Token 数', type: 'line', yAxisIndex: 1, data: list.map(x => x.tokens), smooth: true, itemStyle: { color: '#00B578' } }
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
      return {
        taskId: t.id,
        taskName: t.name || t.id,
        totalCount,
        lastTrace: last,
        lastStatus: status,
        lastStatusLabel,
        lastFeedbackLabel
      }
    })
    .sort((a, b) => b.totalCount - a.totalCount)
})

const achievements = computed(() => {
  const list = traceListForCurve.value
  const stats = dashboardStats.value
  const avgTokens = stats?.avgTokens ?? 0
  const taskCount = taskExploreList.value.length
  const hasSuccess = list.some(t => (t.status || '').toUpperCase() === 'SUCCEEDED')
  const last3 = list.slice(0, 3)
  const consecutiveSatisfied = last3.length >= 3 && last3.every(t => t.feedback === 'satisfied')
  const latest = list[0]
  const latestTokens = latest ? (getSummaryFromParsedLogs(latest.parsedLogs)?.total_tokens as number) ?? 0 : 0
  const tokenSaver = avgTokens > 0 && latestTokens > 0 && latestTokens < avgTokens
  const hasComparison = list.some(t => !!(t as ExecutionTrace & { comparisonGroupId?: string }).comparisonGroupId)
  return [
    { id: 'first_success', name: '首次成功', desc: '完成至少一次成功运行', icon: '✓', unlocked: hasSuccess },
    { id: 'consecutive', name: '连续满意', desc: '最近 3 次均标记满意', icon: '★', unlocked: consecutiveSatisfied },
    { id: 'token_saver', name: '省 Token', desc: '最近一次低于平均 Token', icon: '◇', unlocked: tokenSaver },
    { id: 'explorer', name: `探索 ${taskCount} 个任务`, desc: '在多任务中尝试', icon: '◆', unlocked: taskCount >= 2 },
    { id: 'comparison', name: '参与对比', desc: '参与过 A/B 对比实验', icon: '◐', unlocked: hasComparison }
  ]
})

const statusPieData = computed(() => {
  const s = dashboardStats.value
  const succeeded = s?.succeededCount ?? 0
  const failed = s?.failedCount ?? 0
  const stopped = s?.stoppedCount ?? 0
  if (succeeded + failed + stopped === 0) return []
  return [
    { value: succeeded, name: '成功', itemStyle: { color: '#00B578' } },
    { value: failed, name: '失败', itemStyle: { color: '#ff4d4f' } },
    { value: stopped, name: '停止', itemStyle: { color: '#94a3b8' } }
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
    series: [{ name: '执行次数', type: 'line', data: counts, smooth: true, itemStyle: { color: '#00B578' }, areaStyle: { color: 'rgba(0, 181, 120, 0.2)' } }]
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
    { value: s, name: '标准演练', itemStyle: { color: '#00B578' } },
    { value: e, name: '自由实验', itemStyle: { color: '#0ea5e9' } }
  ].filter(d => d.value > 0)
})

const modePieOption = computed(() => ({
  tooltip: { trigger: 'item' },
  series: [{ name: '模式', type: 'pie', radius: ['45%', '70%'], center: ['50%', '50%'], data: modePieData.value }]
}))

const radarOption = computed(() => {
  const stats = dashboardStats.value
  const totalCount = stats?.totalCount ?? 0
  const successRate = stats?.successRate ?? 0
  const avgTokens = stats?.avgTokens ?? 0
  const satisfiedCount = stats?.satisfiedCount ?? 0
  const satisfiedRatio = totalCount > 0 ? satisfiedCount / totalCount : 0
  const tokenScore = avgTokens <= 0 ? 50 : Math.min(100, Math.max(0, 150 - (avgTokens / 500)))
  const indicators = [
    { name: 'Prompt 编写', max: 100 },
    { name: '逻辑拆解', max: 100 },
    { name: '成本控制', max: 100 },
    { name: '异常处理', max: 100 },
    { name: '输出质量', max: 100 }
  ]
  const values = [
    Math.round(30 + satisfiedRatio * 70),
    totalCount > 0 ? 50 : 0,
    Math.round(tokenScore),
    Math.round((successRate ?? 0) * 100),
    Math.round(satisfiedRatio * 100)
  ]
  return {
    backgroundColor: 'transparent',
    tooltip: {},
    radar: {
      indicator: indicators,
      splitArea: { areaStyle: { color: ['rgba(0, 181, 120, 0.06)', 'rgba(0, 181, 120, 0.02)'] } },
      axisLine: { lineStyle: { color: '#e8ecf0' } },
      splitLine: { lineStyle: { color: '#e8ecf0' } }
    },
    series: [
      {
        type: 'radar',
        data: [{ value: values, name: '能力', areaStyle: { color: 'rgba(0, 181, 120, 0.25)' }, lineStyle: { color: '#00B578' }, itemStyle: { color: '#00B578' } }]
      }
    ]
  }
})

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
  router.push({ name: 'execution-trace', query: { traceId: t.id } })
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
  padding: 18px;
  height: 100%;
  box-sizing: border-box;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background-color: #f8fafc;
}

.glass-panel {
  background: rgba(255, 255, 255, 0.85);
  backdrop-filter: blur(12px);
  border-radius: 14px;
  border: 1px solid rgba(255, 255, 255, 0.6);
  padding: 18px 20px;
  margin-bottom: 20px;
}

.stats-header .page-title {
  margin: 0 0 6px;
  font-size: 18px;
  font-weight: 700;
  color: #0f172a;
}

.stats-header .page-desc {
  margin: 0 0 0;
  font-size: 13px;
  color: #475569;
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
  background: var(--card-bg, #fff);
  border-radius: 12px;
  padding: 18px;
  border: 1px solid var(--card-border, #e8ecf0);
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.04);
}

.kpi-value {
  font-size: 22px;
  font-weight: 700;
  color: #0f172a;
  font-family: 'JetBrains Mono', ui-monospace, monospace;
}

.kpi-label {
  font-size: 12px;
  color: #64748b;
  margin-top: 4px;
}

.charts-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
  margin-bottom: 20px;
}

.chart-card {
  background: var(--card-bg, #fff);
  border-radius: 14px;
  padding: 20px;
  border: 1px solid var(--card-border, #e8ecf0);
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.04);
}

.chart-card--wide {
  grid-column: 1 / -1;
}

.chart-card--full {
  grid-column: 1 / -1;
}

.chart-title {
  margin: 0 0 12px;
  font-size: 14px;
  font-weight: 600;
  color: #0f172a;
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
  font-size: 15px;
  font-weight: 600;
  color: #0f172a;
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
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  background: var(--card-bg, #fff);
  border-radius: 10px;
  border: 1px solid var(--card-border, #e8ecf0);
  cursor: pointer;
  font-size: 13px;
}

.recent-item:hover {
  background: #f1f5f9;
}

.recent-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.recent-dot.status-success {
  background: #00B578;
}

.recent-dot.status-failed {
  background: #ff4d4f;
}

.recent-dot.status-default {
  background: #94a3b8;
}

.recent-run {
  font-family: 'JetBrains Mono', ui-monospace, monospace;
  color: #64748b;
  min-width: 72px;
}

.recent-task {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #0f172a;
}

.recent-meta {
  color: #64748b;
  font-size: 12px;
}

.achievements-section {
  margin-bottom: 20px;
}

.achievements-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

.achievement-badge {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 14px;
  border-radius: 10px;
  border: 1px solid var(--card-border, #e8ecf0);
  background: var(--card-bg, #fff);
  opacity: 0.6;
}

.achievement-badge.unlocked {
  opacity: 1;
  border-color: rgba(0, 181, 120, 0.4);
  background: rgba(0, 181, 120, 0.06);
}

.badge-icon {
  font-size: 18px;
  color: #00B578;
}

.badge-name {
  font-weight: 600;
  font-size: 13px;
  color: #0f172a;
}

.badge-desc {
  font-size: 12px;
  color: #64748b;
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
  background: var(--card-bg, #fff);
  border-radius: 12px;
  padding: 16px 20px;
  border: 1px solid var(--card-border, #e8ecf0);
  min-width: 160px;
}

.quality-value {
  display: block;
  font-size: 20px;
  font-weight: 700;
  color: #0f172a;
}

.quality-label {
  font-size: 12px;
  color: #64748b;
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
  border: 1px solid var(--card-border, #e8ecf0);
  font-size: 13px;
}

.explore-item.clickable {
  cursor: pointer;
}

.explore-item.clickable:hover {
  background: #f1f5f9;
}

.explore-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 500;
  color: #0f172a;
}

.explore-count {
  color: #64748b;
  font-size: 12px;
}

.explore-last {
  font-size: 12px;
}

.explore-last.status-success { color: #00B578; }
.explore-last.status-failed { color: #ff4d4f; }
.explore-last.status-default { color: #94a3b8; }

@media (max-width: 900px) {
  .kpi-row {
    grid-template-columns: repeat(2, 1fr);
  }
  .charts-row {
    grid-template-columns: 1fr;
  }
}
</style>
