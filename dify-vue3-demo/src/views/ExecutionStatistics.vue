<!--
  执行统计页（教师端）：KPI、图表（执行量柱状、状态饼图、耗时条形、趋势折线）、任务明细卡片。
  路由：/statistics
-->
<template>
  <div class="statistics-container">
    <div class="statistics-header glass-panel">
      <h2 class="page-title">执行统计</h2>
      <p class="page-desc">各任务的执行次数与结果分布，便于掌握实训整体情况。</p>
      <div class="search-row">
        <el-input
          v-model="searchKeyword"
          placeholder="按任务名称搜索..."
          clearable
          class="search-input"
          @input="applyFilter"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>
      </div>
    </div>

    <div v-loading="loading" class="statistics-content">
      <template v-if="!loading && filteredTasks.length > 0">
        <!-- KPI 卡片 -->
        <div class="kpi-row">
          <div class="kpi-card">
            <div class="kpi-value">{{ aggregateTotal }}</div>
            <div class="kpi-label">总执行次数</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-value">{{ aggregateSuccessRateText }}</div>
            <div class="kpi-label">整体成功率</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-value">{{ aggregateAvgDurationText }}</div>
            <div class="kpi-label">平均耗时</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-value">{{ filteredTasks.length }}</div>
            <div class="kpi-label">统计任务数</div>
          </div>
        </div>

        <!-- 图表区：上排 -->
        <div class="charts-row">
          <div class="chart-card">
            <h3 class="chart-title">各任务执行量</h3>
            <div class="chart-wrapper">
              <v-chart class="echart" :option="barOption" autoresize />
            </div>
          </div>
          <div class="chart-card">
            <h3 class="chart-title">全平台状态分布</h3>
            <div class="chart-wrapper">
              <v-chart class="echart" :option="pieOption" autoresize />
            </div>
          </div>
        </div>
        <!-- 图表区：下排 -->
        <div class="charts-row">
          <div class="chart-card">
            <h3 class="chart-title">各任务平均耗时</h3>
            <div class="chart-wrapper">
              <v-chart class="echart" :option="durationBarOption" autoresize />
            </div>
          </div>
          <div class="chart-card">
            <h3 class="chart-title">执行趋势（近 14 天）</h3>
            <div class="chart-wrapper">
              <v-chart class="echart" :option="lineOption" autoresize />
            </div>
          </div>
        </div>

        <!-- 任务明细卡片 -->
        <h3 class="section-title">任务明细</h3>
        <div class="stats-grid">
          <div
            v-for="task in filteredTasks"
            :key="task.id"
            class="glass-card stats-card"
          >
            <div class="card-header">
              <h3 class="task-name" :title="task.name">{{ task.name }}</h3>
              <el-tag v-if="task.difficulty" size="small" type="info">{{ difficultyLabel(task.difficulty) }}</el-tag>
            </div>
            <div v-if="statsMap.get(task.id)" class="stats-grid-inner">
              <div class="stat-item">
                <span class="stat-label">总次数</span>
                <span class="stat-value">{{ statsMap.get(task.id)!.total }}</span>
              </div>
              <div class="stat-item">
                <span class="stat-label">成功</span>
                <span class="stat-value success">{{ statsMap.get(task.id)!.succeeded }}</span>
              </div>
              <div class="stat-item">
                <span class="stat-label">失败</span>
                <span class="stat-value failed">{{ statsMap.get(task.id)!.failed }}</span>
              </div>
              <div class="stat-item">
                <span class="stat-label">停止</span>
                <span class="stat-value">{{ statsMap.get(task.id)!.stopped }}</span>
              </div>
              <div class="stat-item full-width">
                <span class="stat-label">成功率</span>
                <span class="stat-value">{{ taskSuccessRateText(task.id) }}</span>
              </div>
              <div class="stat-item full-width">
                <span class="stat-label">平均耗时</span>
                <span class="stat-value">{{ formatDurationMs(statsMap.get(task.id)!.avgDurationMs) }}</span>
              </div>
            </div>
            <div v-else class="stats-placeholder">
              <span class="placeholder-text">暂无数据</span>
            </div>
          </div>
        </div>
      </template>
      <el-empty v-else-if="!loading && filteredTasks.length === 0" description="暂无任务或未匹配到任务" :image-size="80" />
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
import { TooltipComponent, LegendComponent, GridComponent } from 'echarts/components'
import VChart from 'vue-echarts'

use([CanvasRenderer, BarChart, LineChart, PieChart, TooltipComponent, LegendComponent, GridComponent])

interface TaskStats {
  total: number
  succeeded: number
  failed: number
  stopped: number
  avgDurationMs?: number
}

const loading = ref(false)
const tasks = ref<Task[]>([])
const statsMap = ref<Map<string, TaskStats>>(new Map())
const searchKeyword = ref('')
const filteredTasks = ref<Task[]>([])
const dailyStats = ref<Array<{ date: string; count: number; succeeded: number; failed: number; stopped: number }>>([])

function difficultyLabel(d: string) {
  const s = (d || '').toString().toLowerCase()
  if (s === 'easy') return '基础'
  if (s === 'medium') return '进阶'
  if (s === 'hard') return '高阶'
  return d || '-'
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

const barOption = computed(() => {
  const list = filteredTasks.value
  const taskNames = list.map(t => (t.name || t.id).slice(0, 10))
  const succeeded = list.map(t => statsMap.value.get(t.id)?.succeeded ?? 0)
  const failed = list.map(t => statsMap.value.get(t.id)?.failed ?? 0)
  const stopped = list.map(t => statsMap.value.get(t.id)?.stopped ?? 0)
  return {
    tooltip: { trigger: 'axis' },
    legend: { data: ['成功', '失败', '停止'], bottom: 0 },
    grid: { left: '3%', right: '4%', bottom: '15%', top: '8%', containLabel: true },
    xAxis: { type: 'category', data: taskNames, axisLabel: { rotate: 30 } },
    yAxis: { type: 'value' },
    series: [
      { name: '成功', type: 'bar', stack: 'total', data: succeeded, itemStyle: { color: '#00B578' } },
      { name: '失败', type: 'bar', stack: 'total', data: failed, itemStyle: { color: '#ff4d4f' } },
      { name: '停止', type: 'bar', stack: 'total', data: stopped, itemStyle: { color: '#94a3b8' } }
    ]
  }
})

const pieOption = computed(() => {
  let succeeded = 0
  let failed = 0
  let stopped = 0
  filteredTasks.value.forEach(t => {
    const s = statsMap.value.get(t.id)
    if (s) {
      succeeded += s.succeeded
      failed += s.failed
      stopped += s.stopped
    }
  })
  const data = [
    { value: succeeded, name: '成功', itemStyle: { color: '#00B578' } },
    { value: failed, name: '失败', itemStyle: { color: '#ff4d4f' } },
    { value: stopped, name: '停止', itemStyle: { color: '#94a3b8' } }
  ].filter(d => d.value > 0)
  return {
    tooltip: { trigger: 'item' },
    legend: { orient: 'vertical', right: 10, top: 'center' },
    graphic: data.length === 0 ? [{ type: 'text', left: 'center', top: 'middle', style: { text: '暂无数据', fontSize: 14, fill: '#94a3b8' } }] : undefined,
    series: [
      {
        name: '状态分布',
        type: 'pie',
        radius: ['45%', '70%'],
        center: ['40%', '50%'],
        label: { show: data.length > 0, formatter: '{b}: {c}' },
        data
      }
    ]
  }
})

const durationBarOption = computed(() => {
  const list = filteredTasks.value.filter(t => (statsMap.value.get(t.id)?.avgDurationMs ?? 0) > 0)
  const taskNames = list.map(t => (t.name || t.id).slice(0, 10))
  const durationSec = list.map(t => {
    const ms = statsMap.value.get(t.id)?.avgDurationMs ?? 0
    return Math.round(ms / 1000 * 10) / 10
  })
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: '3%', right: '4%', bottom: '5%', top: '8%', containLabel: true },
    xAxis: { type: 'value', name: '秒' },
    yAxis: { type: 'category', data: taskNames },
    series: [{ type: 'bar', data: durationSec, itemStyle: { color: '#0ea5e9' } }]
  }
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
      loading.value = false
      await loadDailyStats()
      return
    }
    await Promise.all(
      tasks.value.map(async (task) => {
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
  } catch (e) {
    console.error('加载执行统计失败', e)
  } finally {
    loading.value = false
  }
}

onMounted(() => loadTasksAndStats())
</script>

<style scoped>
.statistics-container {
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

.statistics-header .page-title {
  margin: 0 0 6px;
  font-size: 18px;
  font-weight: 700;
  color: #0f172a;
}

.statistics-header .page-desc {
  margin: 0 0 14px;
  font-size: 13px;
  color: #475569;
}

.search-row {
  margin-top: 12px;
}

.search-input {
  max-width: 320px;
}

.statistics-content {
  flex: 1;
  min-height: 200px;
  overflow: auto;
}

.kpi-row {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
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

.chart-title {
  margin: 0 0 12px;
  font-size: 14px;
  font-weight: 600;
  color: #0f172a;
}

.chart-wrapper {
  height: 260px;
}

.echart {
  width: 100%;
  height: 100%;
}

.section-title {
  margin: 0 0 12px;
  font-size: 15px;
  font-weight: 600;
  color: #0f172a;
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 16px;
}

.glass-card {
  background: rgba(255, 255, 255, 0.9);
  backdrop-filter: blur(12px);
  border-radius: 14px;
  border: 1px solid rgba(255, 255, 255, 0.6);
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.04);
  padding: 16px;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 12px;
  padding-bottom: 10px;
  border-bottom: 1px solid rgba(0, 0, 0, 0.06);
}

.task-name {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: #0f172a;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  min-width: 0;
}

.stats-grid-inner {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px 16px;
}

.stat-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 13px;
}

.stat-item.full-width {
  grid-column: 1 / -1;
}

.stat-label {
  color: #64748b;
}

.stat-value {
  font-weight: 600;
  color: #0f172a;
}

.stat-value.success {
  color: #00B578;
}

.stat-value.failed {
  color: #ff4d4f;
}

.stats-placeholder {
  padding: 12px 0;
  text-align: center;
}

.placeholder-text {
  font-size: 13px;
  color: #94a3b8;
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
