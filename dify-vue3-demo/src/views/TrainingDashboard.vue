<!--
  实训首页：核心看板、能力雷达、通关路径、最近快照、Soft Dark IDE 风格。
  路由：/task-management
-->
<template>
  <div class="dashboard-page" role="main" aria-label="实训首页">
    <div class="dashboard-container">
      <div class="dashboard-header">
        <h1 class="greeting">您好, {{ user?.username || 'Student' }}</h1>
        <p class="sub-greeting">您已完成基础 Agent 开发环境配置，可以开始构建您的智能体应用</p>
      </div>

      <!-- 一、核心看板层 -->
      <div class="stats-row">
        <div class="stat-card">
          <div class="stat-content">
            <div class="stat-number">{{ dashboardStats?.todayCount ?? 0 }}</div>
            <div class="stat-label">今日实验 (Today's Runs)</div>
            <div class="stat-trend" v-if="dashboardStats && dashboardStats.totalCount > 0">
              <span class="trend-text">总 {{ dashboardStats.totalCount }} 次</span>
            </div>
          </div>
          <div class="stat-icon icon-today">
            <el-icon><Timer /></el-icon>
          </div>
        </div>
        <div class="stat-card">
          <div class="stat-content">
            <div class="stat-number">{{ successRateText }}</div>
            <div class="stat-label">调优成功率 (Avg. Success Rate)</div>
          </div>
          <div class="stat-icon icon-success">
            <el-icon><Check /></el-icon>
          </div>
        </div>
        <div class="stat-card">
          <div class="stat-content">
            <div class="stat-number">
              <template v-if="tokenAchievement">🎯</template>
              <template v-else>—</template>
            </div>
            <div class="stat-label">Token 节约成就</div>
            <div class="stat-trend" v-if="tokenAchievement">
              <span class="trend-text">最近一次低于平均</span>
            </div>
          </div>
          <div class="stat-icon icon-token" :class="{ 'icon-token--achieved': tokenAchievement }">
            <el-icon><Trophy /></el-icon>
          </div>
        </div>
      </div>

      <div class="dashboard-layout">
        <!-- 左侧：实训进度层（通关路径） -->
        <div class="main-panel">
          <div class="chart-card level-card">
            <h3 class="card-title">通关路径</h3>
            <div class="level-map">
              <template v-for="(task, idx) in levelTasks" :key="task.id">
                <div
                  v-if="idx > 0"
                  class="level-connector"
                  aria-hidden="true"
                />
                <div
                  class="level-node"
                  tabindex="0"
                  :class="{
                    'level-node--recommend': taskStatsMap.get(task.id)?.recommend,
                    'level-node--completed': (task as LevelTask).progress === 100
                  }"
                  @click="enterTraining(task)"
                >
                  <div class="level-node-inner">
                    <div class="task-icon">
                      <el-icon><Monitor /></el-icon>
                    </div>
                    <div class="task-info">
                      <div class="task-name-row">
                        <span class="task-name">{{ task.name }}</span>
                        <span class="task-status">完成度: {{ (task as LevelTask).progress ?? 0 }}%</span>
                      </div>
                      <el-progress
                        :percentage="(task as LevelTask).progress ?? 0"
                        :color="getProgressColor(task)"
                        :show-text="false"
                        class="task-progress"
                      />
                      <div class="task-meta">
                        <span
                          v-if="lastRunByTaskId.get(task.id)"
                          class="last-run-tag"
                          @click.stop="goToTaskWithTrace(task.id, lastRunByTaskId.get(task.id)!.id)"
                        >
                          上次实验: {{ formatTimeAgo(lastRunByTaskId.get(task.id)!.createdAt) }}
                        </span>
                        <span
                          v-if="taskStatsMap.get(task.id)?.recommend"
                          class="recommend-tag"
                        >
                          建议进行 A/B 对比分析
                        </span>
                      </div>
                    </div>
                  </div>
                  <!-- 完成任务粒子喷洒 -->
                  <div v-if="(task as LevelTask).progress === 100" class="particle-burst" aria-hidden="true">
                    <span v-for="i in 8" :key="i" class="particle-dot" :style="particleStyle(i)" />
                  </div>
                </div>
              </template>
              <el-empty v-if="levelTasks.length === 0" description="暂无实训任务" :image-size="60" class="level-empty" />
            </div>
          </div>

          <!-- 饼图保留 -->
          <div class="charts-section">
            <div class="chart-card pie-card">
              <h3 class="card-title">实训进度分布</h3>
              <div class="chart-wrapper">
                <v-chart class="echart" :option="pieOption" autoresize />
              </div>
              <div class="chart-legend">
                <span class="legend-item"><span class="dot dot--pending"></span> 待开始</span>
                <span class="legend-item"><span class="dot dot--ongoing"></span> 开发中</span>
                <span class="legend-item"><span class="dot dot--completed"></span> 已完成</span>
              </div>
            </div>
          </div>
        </div>

        <!-- 右侧 -->
        <div class="right-panel">
          <!-- 能力评估层：五维雷达 -->
          <div class="chart-card radar-card">
            <h3 class="card-title">能力评估 · 五维雷达</h3>
            <div class="radar-wrapper">
              <v-chart v-if="radarOption.indicator?.length" class="echart" :option="radarOption" autoresize />
              <el-empty v-else description="完成实验后生成能力雷达" :image-size="80" />
            </div>
          </div>

          <!-- 动态流层：最近记录快照 -->
          <div class="chart-card recent-card">
            <h3 class="card-title">最近记录快照</h3>
            <div class="recent-snapshot">
              <template v-if="recentTraces.length === 0">
                <el-empty description="暂无最近活动" :image-size="60" />
              </template>
              <template v-else>
                <div
                  v-for="t in recentTraces"
                  :key="t.id"
                  class="recent-item"
                  tabindex="0"
                  role="button"
                  :aria-label="`查看运行记录 ${runIdShort(t)}`"
                  @click="goToTaskWithTrace(t.taskId, t.id)"
                  @keydown.enter="goToTaskWithTrace(t.taskId, t.id)"
                  @keydown.space.prevent="goToTaskWithTrace(t.taskId, t.id)"
                >
                  <StatusDot :status="t.status" class="recent-dot" />
                  <span class="recent-run-id">#{{ runIdShort(t) }}</span>
                  <span class="recent-preview" :title="inputPreviewFull(t)">{{ inputPreview(t) }}</span>
                </div>
                <div v-if="comparePair" class="recent-compare-bar">
                  <el-button type="primary" size="small" @click="openCompareDialog(comparePair[0], comparePair[1])">
                    一键对比
                  </el-button>
                </div>
              </template>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 一键对比弹窗 -->
    <el-dialog
      v-model="compareDialogVisible"
      title="实验对比"
      width="90%"
      class="dashboard-compare-dialog"
      append-to-body
      destroy-on-close
    >
      <div v-loading="compareLoading" class="compare-dialog-body">
        <TraceComparePanels
          v-if="compareTraces && compareTraces.length === 2"
          :traces="compareTraces"
          :show-export-button="false"
        />
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, computed } from 'vue'
import { useRouter } from 'vue-router'
import { Timer, Check, Trophy, Monitor } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import studentWorkflowApi from '@/api/studentWorkflowApi'
import executionTraceApi from '@/api/executionTraceApi'
import standardTrainingApi from '@/api/standardTrainingApi'
import type { DashboardStatsResponse } from '@/api/executionTraceApi'
import useAuth from '@/composables/useAuth'
import type { Task, StudentWorkflow, ExecutionTrace } from '@/api/types'
import { ElMessage } from 'element-plus'
import StatusDot from '@/components/StatusDot.vue'
import TraceComparePanels from '@/components/execution-trace/TraceComparePanels.vue'

import { use } from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'
import { PieChart, RadarChart } from 'echarts/charts'
import { TooltipComponent, LegendComponent, GridComponent } from 'echarts/components'
import VChart from 'vue-echarts'

use([CanvasRenderer, PieChart, RadarChart, TooltipComponent, LegendComponent, GridComponent])

const { user } = useAuth()
const router = useRouter()
const tasks = ref<Task[]>([])
const workflows = ref<StudentWorkflow[]>([])
const dashboardStats = ref<DashboardStatsResponse | null>(null)
const recentTraces = ref<ExecutionTrace[]>([])
const recentTracesFull = ref<ExecutionTrace[]>([]) // 用于 lastRunByTaskId 与 radar
const taskStatsMap = ref<Map<string, { total: number; succeeded: number; failed: number; stopped: number; recommend: boolean }>>(new Map())
/** 各任务的标准演练步骤进展：currentStepIndex（0 基）、totalSteps，用于完成度 */
const stepProgressByTaskId = ref<Map<string, { currentStepIndex: number; totalSteps: number }>>(new Map())
const lastRunByTaskId = ref<Map<string, ExecutionTrace>>(new Map())
const latestTraceForToken = ref<ExecutionTrace | null>(null)
const compareDialogVisible = ref(false)
const compareTraces = ref<[ExecutionTrace, ExecutionTrace] | null>(null)
const compareLoading = ref(false)

function particleStyle(i: number) {
  const angle = ((i - 1) / 8) * 360
  const rad = (angle * Math.PI) / 180
  const dist = 24 + (i % 3) * 8
  const tx = Math.cos(rad) * dist
  const ty = Math.sin(rad) * dist
  return {
    '--tx': `${tx}px`,
    '--ty': `${ty}px`,
    '--delay': `${(i - 1) * 0.03}s`
  } as Record<string, string>
}

interface LevelTask extends Task {
  progress: number
  status?: string
  isCompleted?: boolean
}

const currentUserId = computed(() => user.value?.id ?? '')

// 核心看板：成功率文案
const successRateText = computed(() => {
  const r = dashboardStats.value?.successRate
  if (r == null) return '—'
  return `${(r * 100).toFixed(1)}%`
})

// Token 节约成就：最近一次 < avgTokens
const tokenAchievement = computed(() => {
  const avg = dashboardStats.value?.avgTokens
  if (avg == null || latestTraceForToken.value == null) return false
  const summary = getSummaryFromParsedLogs(latestTraceForToken.value.parsedLogs)
  const tokens = summary?.total_tokens
  if (tokens == null || typeof tokens !== 'number') return false
  return tokens < avg
})

function getSummaryFromParsedLogs(parsed: unknown): { total_tokens?: number } | null {
  if (!parsed) return null
  try {
    const obj = typeof parsed === 'string' ? JSON.parse(parsed) : parsed
    const sum = obj?.summary
    return sum && typeof sum === 'object' ? sum : null
  } catch {
    return null
  }
}

// 关卡任务：所有任务按 difficulty 排序，完成度来自标准演练的步骤进展（实验进展）
const levelTasks = computed((): LevelTask[] => {
  const stepProgress = stepProgressByTaskId.value
  const list = tasks.value.map(t => {
    const w = workflows.value.find(wf => wf.taskId === t.id)
    const step = stepProgress.get(t.id)
    let progress = 0
    if (step && step.totalSteps > 0) {
      const completed = Math.min(step.currentStepIndex, step.totalSteps)
      progress = Math.round((completed / step.totalSteps) * 100)
    } else {
      const isDone = w?.status === 'completed' || w?.status === 'success'
      progress = isDone ? 100 : 0
    }
    return {
      ...t,
      progress,
      status: w?.status ?? 'pending',
      isCompleted: progress === 100
    }
  })
  const order = (a: LevelTask, b: LevelTask) => {
    const d = (x: string) => (x === 'easy' ? 0 : x === 'medium' ? 1 : x === 'hard' ? 2 : 0)
    return d(a.difficulty || '') - d(b.difficulty || '') || (a.name || '').localeCompare(b.name || '')
  }
  return [...list].sort(order)
})

function getProgressColor(task: LevelTask) {
  const p = task.progress ?? 0
  if (p === 100) return '#00B578'
  if (p > 0) return '#FF9900'
  return '#c9cdd4'
}

function formatTimeAgo(createdAt: string | undefined): string {
  if (!createdAt) return '—'
  const d = new Date(createdAt).getTime()
  const now = Date.now()
  const diff = Math.floor((now - d) / 1000)
  if (diff < 60) return '刚刚'
  if (diff < 3600) return `${Math.floor(diff / 60)} 分钟前`
  if (diff < 86400) return `${Math.floor(diff / 3600)} 小时前`
  return `${Math.floor(diff / 86400)} 天前`
}

function enterTraining(task: Task) {
  router.push({ name: 'training-mode', params: { taskId: task.id } })
}

function goToTaskWithTrace(taskId: string, traceId: string) {
  router.push({ name: 'training-standard', params: { taskId }, query: { traceId } })
}

// 一键对比：最近记录中同任务且一成一败的一对
const comparePair = computed((): [ExecutionTrace, ExecutionTrace] | null => {
  const list = recentTracesFull.value.slice(0, 15)
  for (let i = 0; i < list.length - 1; i++) {
    const a = list[i]
    const b = list[i + 1]
    if (a.taskId !== b.taskId) continue
    const ok = (s: string) => (s || '').toUpperCase() === 'SUCCEEDED'
    const fail = (s: string) => ['FAILED', 'STOPPED', 'ERROR'].includes((s || '').toUpperCase())
    if ((ok(a.status) && fail(b.status)) || (fail(a.status) && ok(b.status))) return [a, b]
  }
  return null
})

function runIdShort(t: ExecutionTrace) {
  const id = t.runId ?? (t as unknown as { executionId?: string }).executionId ?? t.id ?? ''
  return String(id).slice(0, 8) || 'N/A'
}

const MAX_PREVIEW = 12
function inputPreview(t: ExecutionTrace): string {
  const inp = t.inputs
  if (!inp || typeof inp !== 'object') return '—'
  const parts: string[] = []
  for (const [k, v] of Object.entries(inp)) {
    if (k === 'system_prompt') continue
    parts.push(typeof v === 'object' ? JSON.stringify(v) : String(v ?? ''))
  }
  const t2 = parts.join(' ').replace(/\s+/g, ' ').trim()
  return t2.length <= MAX_PREVIEW ? t2 || '—' : t2.slice(0, MAX_PREVIEW) + '…'
}

function inputPreviewFull(t: ExecutionTrace): string {
  const inp = t.inputs
  if (!inp || typeof inp !== 'object') return '(无)'
  return Object.entries(inp)
    .filter(([k]) => k !== 'system_prompt')
    .map(([k, v]) => `${k}: ${typeof v === 'object' ? JSON.stringify(v) : v}`)
    .join('\n') || '(无)'
}

async function openCompareDialog(t1: ExecutionTrace, t2: ExecutionTrace) {
  compareDialogVisible.value = true
  compareTraces.value = null
  compareLoading.value = true
  try {
    const [full1, full2] = await Promise.all([
      executionTraceApi.getExecutionTraceById(t1.id),
      executionTraceApi.getExecutionTraceById(t2.id)
    ])
    compareTraces.value = [full1, full2]
  } catch {
    compareTraces.value = [t1, t2]
  } finally {
    compareLoading.value = false
  }
}

// 饼图：实训进度分布，按学生的步骤进展统计（与通关路径完成度一致）
const pieOption = computed(() => {
  const list = levelTasks.value
  const total = list.length
  const completed = list.filter(t => (t as LevelTask).progress === 100).length
  const ongoing = list.filter(t => {
    const p = (t as LevelTask).progress ?? 0
    return p > 0 && p < 100
  }).length
  const pending = list.filter(t => (t as LevelTask).progress === 0).length
  return {
    tooltip: { trigger: 'item' },
    series: [
      {
        name: '实验进度',
        type: 'pie',
        radius: ['50%', '70%'],
        label: {
          show: true,
          position: 'center',
          formatter: `总计\n${total}`,
          fontSize: 18,
          fontWeight: 'bold',
          color: 'var(--text-color-secondary, #5c6b7a)'
        },
        labelLine: { show: false },
        data: [
          { value: ongoing, name: '开发中', itemStyle: { color: '#FF9900' } },
          { value: completed, name: '已完成', itemStyle: { color: '#00B578' } },
          { value: pending, name: '待开始', itemStyle: { color: '#e8ecf0' } }
        ]
      }
    ]
  }
})

// 五维雷达：Prompt 编写、逻辑拆解、成本控制、异常处理、输出质量
const radarOption = computed(() => {
  const stats = dashboardStats.value
  const list = recentTracesFull.value
  const totalCount = stats?.totalCount ?? 0
  const successRate = stats?.successRate ?? 0
  const avgTokens = stats?.avgTokens ?? 0
  const satisfiedCount = stats?.satisfiedCount ?? 0

  const satisfiedRatio = totalCount > 0 ? satisfiedCount / totalCount : 0
  const tokenScore = avgTokens <= 0 ? 50 : Math.min(100, Math.max(0, 150 - (avgTokens / 500))) // 启发式

  const indicators = [
    { name: 'Prompt 编写', max: 100 },
    { name: '逻辑拆解', max: 100 },
    { name: '成本控制', max: 100 },
    { name: '异常处理', max: 100 },
    { name: '输出质量', max: 100 }
  ]
  const values = [
    Math.round(30 + satisfiedRatio * 70), // 启发式 + 满意占比
    list.length > 0 ? 50 : 0, // 占位：思考链利用
    Math.round(tokenScore),
    Math.round((successRate ?? 0) * 100),
    Math.round(satisfiedRatio * 100)
  ]
  return {
    backgroundColor: 'transparent',
    indicator: indicators,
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
        data: [
          {
            value: values,
            name: '能力',
            areaStyle: { color: 'rgba(0, 181, 120, 0.25)' },
            lineStyle: { color: '#00B578' },
            itemStyle: { color: '#00B578' }
          }
        ]
      }
    ]
  }
})

async function fetchData() {
  try {
    const [tasksRes, workflowsRes] = await Promise.all([
      taskApi.getAllTasks(),
      user.value?.id ? studentWorkflowApi.getAllWorkflows(user.value.id) : Promise.resolve([])
    ])
    tasks.value = tasksRes || []
    workflows.value = Array.isArray(workflowsRes) ? workflowsRes : []

    if (!currentUserId.value) {
      dashboardStats.value = null
      recentTraces.value = []
      recentTracesFull.value = []
      lastRunByTaskId.value = new Map()
      taskStatsMap.value = new Map()
      stepProgressByTaskId.value = new Map()
      return
    }

    const [stats, traceRes] = await Promise.all([
      executionTraceApi.getDashboardStats({ userId: currentUserId.value }),
      executionTraceApi.getExecutionTraceList({ userId: currentUserId.value, page: 1, size: 30 })
    ])
    dashboardStats.value = stats
    const traceList = traceRes?.list ?? []
    recentTracesFull.value = traceList
    recentTraces.value = traceList.slice(0, 5)

    const byTask = new Map<string, ExecutionTrace>()
    for (const t of traceList) {
      if (!byTask.has(t.taskId)) byTask.set(t.taskId, t)
    }
    lastRunByTaskId.value = byTask

    if (traceList.length > 0) {
      try {
        const full = await executionTraceApi.getExecutionTraceById(traceList[0].id)
        latestTraceForToken.value = full
      } catch {
        latestTraceForToken.value = traceList[0]
      }
    } else {
      latestTraceForToken.value = null
    }

    const statsMap = new Map<string, { total: number; succeeded: number; failed: number; stopped: number; recommend: boolean }>()
    await Promise.all(
      tasks.value.map(async task => {
        const s = await executionTraceApi.getStats(task.id)
        statsMap.set(task.id, {
          ...s,
          recommend: s.failed >= 2 && s.succeeded > 0
        })
      })
    )
    taskStatsMap.value = statsMap

    // 拉取各任务的标准演练步骤进展（实验进展），用于完成度
    const stepMap = new Map<string, { currentStepIndex: number; totalSteps: number }>()
    await Promise.all(
      tasks.value.map(async task => {
        try {
          const view = await standardTrainingApi.getView(currentUserId.value, task.id)
          const totalSteps = view?.protocol?.steps?.length ?? 0
          const currentStepIndex = view?.state?.currentStepIndex ?? 0
          stepMap.set(task.id, { currentStepIndex, totalSteps })
        } catch {
          stepMap.set(task.id, { currentStepIndex: 0, totalSteps: 0 })
        }
      })
    )
    stepProgressByTaskId.value = stepMap
  } catch (error) {
    console.error('获取看板数据失败', error)
    ElMessage.error('无法加载看板数据')
  }
}

onMounted(() => {
  fetchData()
})
</script>

<style scoped>
.dashboard-page {
  --dash-bg: var(--bg-color, #f5f7fa);
  --dash-card: var(--card-bg, #ffffff);
  --dash-text: var(--text-color, #1a1a1a);
  --dash-muted: var(--text-color-secondary, #5c6b7a);
  --dash-border: var(--card-border, #e8ecf0);
  min-height: 100vh;
  background: var(--dash-bg);
}

.dashboard-container {
  max-width: 1400px;
  margin: 0 auto;
  padding: 24px;
  font-family: var(--font-body, 'DM Sans', system-ui, sans-serif);
}

.dashboard-header {
  margin-bottom: 24px;
}

.greeting {
  font-size: 24px;
  font-weight: 700;
  color: var(--dash-text);
  margin-bottom: 8px;
}

.sub-greeting {
  font-size: 14px;
  color: var(--dash-muted);
}

/* 核心看板卡片 */
.stats-row {
  display: flex;
  gap: 20px;
  margin-bottom: 24px;
}

.stat-card {
  flex: 1;
  background: var(--dash-card);
  border-radius: 16px;
  padding: 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border: 1px solid var(--dash-border);
  box-shadow: var(--card-shadow, 0 2px 12px rgba(0, 0, 0, 0.04));
  transition: transform 0.2s ease, box-shadow 0.2s ease;
}

.stat-card:hover {
  transform: translateY(-2px);
  box-shadow: var(--card-shadow-hover, 0 8px 24px rgba(0, 0, 0, 0.06));
}

.stat-content {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.stat-number {
  font-size: 32px;
  font-weight: 700;
  color: var(--dash-text);
  line-height: 1.2;
}

.stat-label {
  font-size: 13px;
  color: var(--dash-muted);
}

.stat-trend .trend-text {
  font-size: 12px;
  color: var(--dash-muted);
}

.stat-icon {
  width: 48px;
  height: 48px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
}

.icon-today {
  background: #e6f4ff;
  color: #1677ff;
}

.icon-success {
  background: var(--primary-light, rgba(0, 181, 120, 0.08));
  color: var(--el-color-primary, #00B578);
}

.icon-token {
  background: #f5f5f5;
  color: var(--dash-muted);
}

.icon-token--achieved {
  background: #fffbe6;
  color: var(--el-color-warning, #FF9900);
}

.dashboard-layout {
  display: flex;
  gap: 24px;
}

.main-panel {
  flex: 2;
  display: flex;
  flex-direction: column;
  gap: 24px;
}

.right-panel {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 24px;
  min-width: 300px;
}

.chart-card {
  background: var(--dash-card);
  border-radius: 16px;
  padding: 24px;
  border: 1px solid var(--dash-border);
  box-shadow: var(--card-shadow, 0 2px 12px rgba(0, 0, 0, 0.04));
  transition: transform 0.2s ease, box-shadow 0.2s ease;
}

.chart-card:hover {
  box-shadow: var(--card-shadow-hover, 0 8px 24px rgba(0, 0, 0, 0.06));
}

.card-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--dash-text);
  margin-bottom: 20px;
}

/* 通关路径 */
.level-card {
  flex: 1;
}

.level-map {
  display: flex;
  flex-direction: column;
  gap: 0;
  position: relative;
}

.level-connector {
  width: 2px;
  height: 16px;
  background: var(--dash-border);
  margin-left: 28px;
  flex-shrink: 0;
}

.level-node {
  position: relative;
  cursor: pointer;
  border-radius: 12px;
  padding: 4px;
  transition: background 0.2s, box-shadow 0.2s;
}

.level-node:hover {
  background: #f5f7fa;
}

.level-node--recommend {
  border: 1px solid var(--el-color-warning, #FF9900);
  background: rgba(255, 153, 0, 0.06);
}

.level-node--completed {
  border: 1px solid var(--primary-border, rgba(0, 181, 120, 0.35));
}

.level-node-inner {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 12px 0;
}

.level-empty {
  padding: 24px;
}

.task-icon {
  width: 40px;
  height: 40px;
  background: var(--primary-light, rgba(0, 181, 120, 0.08));
  color: var(--el-color-primary, #00B578);
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
}

.task-info {
  flex: 1;
  min-width: 0;
}

.task-name-row {
  display: flex;
  justify-content: space-between;
  margin-bottom: 8px;
}

.task-name {
  font-weight: 500;
  font-size: 14px;
  color: var(--dash-text);
}

.task-status {
  font-size: 12px;
  color: var(--dash-muted);
}

.task-progress {
  margin-bottom: 6px;
}

.task-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 6px;
}

.last-run-tag {
  font-size: 11px;
  color: #1677ff;
  cursor: pointer;
  text-decoration: underline;
}

.last-run-tag:hover {
  color: #4096ff;
}

.recommend-tag {
  font-size: 11px;
  color: var(--el-color-warning, #FF9900);
}

.particle-burst {
  position: absolute;
  left: 50%;
  top: 50%;
  width: 0;
  height: 0;
  pointer-events: none;
}

.particle-dot {
  position: absolute;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--el-color-primary, #00B578);
  left: 0;
  top: 0;
  animation: particle-fly 0.8s ease-out forwards;
  animation-delay: var(--delay, 0s);
  opacity: 0;
  box-shadow: 0 0 6px rgba(0, 181, 120, 0.5);
}

@keyframes particle-fly {
  0% {
    opacity: 1;
    transform: translate(0, 0) scale(1);
  }
  100% {
    opacity: 0;
    transform: translate(var(--tx, 0), var(--ty, 0)) scale(0.3);
  }
}

.charts-section {
  display: flex;
  gap: 24px;
}

.pie-card {
  flex: 1;
}

.chart-wrapper {
  width: 100%;
  height: 220px;
}

.echart {
  width: 100%;
  height: 100%;
}

.chart-legend {
  display: flex;
  gap: 16px;
  margin-top: 10px;
}

.legend-item {
  font-size: 12px;
  color: var(--dash-muted);
  display: flex;
  align-items: center;
}

.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  margin-right: 6px;
}

.dot--pending { background: var(--dash-muted); }
.dot--ongoing { background: var(--el-color-warning, #FF9900); }
.dot--completed { background: var(--el-color-primary, #00B578); }

.radar-wrapper {
  height: 250px;
}

.recent-snapshot {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.recent-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.2s;
  border: 1px solid transparent;
}

.recent-item:hover {
  background: #f0f2f5;
}

.recent-item:focus-visible,
.level-node:focus-visible,
.stat-card:focus-within {
  outline: 2px solid var(--el-color-primary, #00B578);
  outline-offset: 2px;
}

.recent-dot {
  flex-shrink: 0;
}

.recent-run-id {
  font-variant-numeric: tabular-nums;
  font-size: 12px;
  color: var(--dash-muted);
  min-width: 52px;
}

.recent-preview {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  color: var(--dash-text);
}

.recent-compare-bar {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px solid var(--dash-border);
}

.dashboard-compare-dialog :deep(.el-dialog__body) {
  padding: 16px;
  max-height: 80vh;
  overflow: auto;
}

.compare-dialog-body {
  min-height: 200px;
}

@media (max-width: 1024px) {
  .dashboard-layout {
    flex-direction: column;
  }
  .charts-section {
    flex-direction: column;
  }
}
</style>
