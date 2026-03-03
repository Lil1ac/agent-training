<!--
  我的执行统计（学生端）：KPI、执行趋势、按任务完成情况、状态分布饼图、能力雷达。
  路由：/my-statistics
-->
<template>
  <div class="my-stats-container">
    <div class="stats-header glass-panel">
      <h2 class="page-title">我的统计</h2>
      <p class="page-desc">查看个人实验执行情况与能力概览。</p>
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

        <!-- 图表区 -->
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
            <h3 class="chart-title">按任务我的执行次数</h3>
            <div class="chart-wrapper">
              <v-chart v-if="taskStatsForChart.length" class="echart" :option="taskBarOption" autoresize />
              <el-empty v-else description="暂无任务数据" :image-size="60" class="chart-empty" />
            </div>
          </div>
          <div class="chart-card">
            <h3 class="chart-title">我的状态分布</h3>
            <div class="chart-wrapper">
              <v-chart v-if="statusPieData.length" class="echart" :option="statusPieOption" autoresize />
              <el-empty v-else description="暂无执行记录" :image-size="60" class="chart-empty" />
            </div>
          </div>
        </div>
        <div class="charts-row">
          <div class="chart-card chart-card--full">
            <h3 class="chart-title">能力评估 · 五维雷达</h3>
            <div class="radar-wrapper">
              <v-chart v-if="radarOption.indicator?.length" class="echart" :option="radarOption" autoresize />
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

const taskStatsForChart = computed(() => {
  return tasks.value
    .map(t => ({
      name: (t.name || t.id).slice(0, 12),
      count: taskStatsByTask.value.get(t.id)?.totalCount ?? 0
    }))
    .filter(x => x.count > 0)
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

const taskBarOption = computed(() => {
  const list = taskStatsForChart.value
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: '3%', right: '4%', bottom: '10%', top: '8%', containLabel: true },
    xAxis: { type: 'category', data: list.map(x => x.name), axisLabel: { rotate: 25 } },
    yAxis: { type: 'value' },
    series: [{ type: 'bar', data: list.map(x => x.count), itemStyle: { color: '#00B578' } }]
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
      executionTraceApi.getExecutionTraceList({ userId: currentUserId.value, page: 1, size: 10 })
    ])
    tasks.value = tasksRes ?? []
    dashboardStats.value = stats
    dailyStats.value = daily ?? []
    recentTraces.value = traceRes?.list?.slice(0, 8) ?? []

    const byTask = new Map<string, { totalCount: number; successRate: number | null }>()
    await Promise.all(
      tasks.value.map(async task => {
        try {
          const s = await executionTraceApi.getDashboardStats({ userId: currentUserId.value, taskId: task.id })
          byTask.set(task.id, { totalCount: s?.totalCount ?? 0, successRate: s?.successRate ?? null })
        } catch {
          byTask.set(task.id, { totalCount: 0, successRate: null })
        }
      })
    )
    taskStatsByTask.value = byTask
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

@media (max-width: 900px) {
  .kpi-row {
    grid-template-columns: repeat(2, 1fr);
  }
  .charts-row {
    grid-template-columns: 1fr;
  }
}
</style>
