<!--
  实训首页（LeetCode 风格）：核心看板、学习计划专题折叠、任务行（难度/通过率/状态）、
  能力雷达、今日目标、待优化案例、近期运行异常、实训活跃度热力图。
  路由：/learning/dashboard
-->
<template>
  <div class="dashboard-page" role="main" aria-label="实训首页">
    <div class="dashboard-container">
      <div class="dashboard-header">
        <h1 class="greeting">您好, {{ user?.username || 'Student' }}</h1>
        <p class="sub-greeting">您已完成基础 Agent 开发环境配置，可以开始构建您的智能体应用</p>
        <!-- 快捷入口 -->
        <div class="quick-entries">
          <a
            class="quick-entry"
            href="#"
            @click.prevent="router.push({ name: 'learning-execution-trace' })"
            aria-label="我的执行记录"
          >
            <el-icon class="quick-entry-icon"><DataLine /></el-icon>
            <span>我的执行记录</span>
          </a>
          <a
            class="quick-entry"
            href="#"
            @click.prevent="router.push({ name: 'learning-my-statistics' })"
            aria-label="我的统计"
          >
            <el-icon class="quick-entry-icon"><DataBoard /></el-icon>
            <span>我的统计</span>
          </a>
          <template v-if="isTeacher">
            <a
              class="quick-entry"
              href="#"
              @click.prevent="router.push({ name: 'workspace-statistics' })"
              aria-label="执行统计"
            >
              <el-icon class="quick-entry-icon"><DataAnalysis /></el-icon>
              <span>执行统计</span>
            </a>
            <a
              class="quick-entry"
              href="#"
              @click.prevent="router.push({ name: 'workspace-task-manage' })"
              aria-label="任务配置"
            >
              <el-icon class="quick-entry-icon"><Setting /></el-icon>
              <span>任务配置</span>
            </a>
          </template>
        </div>
      </div>

      <!-- 一、核心看板层 -->
      <div class="stats-row">
        <div class="stat-card" tabindex="0" role="region" aria-label="今日实验">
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
        <div class="stat-card" tabindex="0" role="region" aria-label="调优成功率">
          <div class="stat-content">
            <div class="stat-number">{{ successRateText }}</div>
            <div class="stat-label">调优成功率 (Avg. Success Rate)</div>
          </div>
          <div class="stat-icon icon-success">
            <el-icon><Check /></el-icon>
          </div>
        </div>
        <div class="stat-card" tabindex="0" role="region" aria-label="满意任务数">
          <div class="stat-content">
            <div class="stat-number">{{ dashboardStats?.satisfiedCount ?? 0 }}</div>
            <div class="stat-label">满意任务数 (Satisfied Runs)</div>
            <div class="stat-trend" v-if="dashboardStats && dashboardStats.totalCount > 0">
              <span class="trend-text">共 {{ dashboardStats.totalCount }} 次实验</span>
            </div>
          </div>
          <div class="stat-icon icon-satisfied">
            <el-icon><Star /></el-icon>
          </div>
        </div>
      </div>

      <div class="dashboard-layout">
        <!-- 左侧 60%：学习计划专题折叠 + 任务行 -->
        <div class="main-panel">
          <div class="chart-card study-plan-card">
            <h3 class="card-title">实训专题 · 学习计划</h3>
            <el-empty v-if="levelTasks.length === 0" description="暂无实训任务，从左侧浸入式实训选择任务开始练习" :image-size="60" class="study-plan-empty" />
            <template v-else>
              <div
                v-for="topic in topicsWithTasks"
                :key="topic.id"
                class="study-plan-section"
                :class="{ 'is-expanded': expandedTopicIds.includes(topic.id) }"
              >
                <div
                  class="study-plan-section-header"
                  tabindex="0"
                  role="button"
                  :aria-expanded="expandedTopicIds.includes(topic.id)"
                  :aria-label="`${topic.title}，${topic.completedCount}/${topic.tasks.length} 已完成`"
                  @click="toggleTopic(topic.id)"
                  @keydown.enter.prevent="toggleTopic(topic.id)"
                  @keydown.space.prevent="toggleTopic(topic.id)"
                >
                  <el-icon class="section-chevron"><ArrowRight /></el-icon>
                  <span class="section-title">{{ topic.title }}</span>
                  <span class="section-progress">{{ topic.completedCount }}/{{ topic.tasks.length }} 已完成</span>
                </div>
                <div v-show="expandedTopicIds.includes(topic.id)" class="study-plan-section-body">
                  <div
                    v-for="(row, rowIdx) in topic.tasks"
                    :key="row.task.id"
                    class="task-row"
                    tabindex="0"
                    role="button"
                    :aria-label="`${row.task.name}，${row.difficultyLabel}，${row.statusLabel}`"
                    @click="enterTraining(row.task)"
                    @keydown.enter.prevent="enterTraining(row.task)"
                    @keydown.space.prevent="enterTraining(row.task)"
                  >
                    <span class="task-row-index">{{ rowIdx + 1 }}</span>
                    <span class="task-row-status" :class="row.statusClass" :title="row.statusLabel" aria-hidden="true">
                      <el-icon v-if="row.progress === 100"><CircleCheckFilled /></el-icon>
                      <span v-else class="task-row-status-dot" />
                    </span>
                    <span class="task-row-name">{{ row.task.name }}</span>
                    <span class="task-row-difficulty" :class="`is-${row.difficultyClass}`">{{ row.difficultyLabel }}</span>
                    <span class="task-row-rate">{{ row.passRateText }}</span>
                  </div>
                </div>
              </div>
            </template>
          </div>
        </div>

        <!-- 右侧 40%：能力雷达、今日目标、待优化、Bad Case -->
        <div class="right-panel">
          <!-- 能力评估 · 五维雷达 -->
          <div class="chart-card radar-card">
            <h3 class="card-title">能力评估 · 五维雷达</h3>
            <div class="radar-wrapper">
              <v-chart v-if="radarOption.indicator?.length" class="echart" :option="radarOption" autoresize />
              <el-empty v-else description="完成实验后生成能力雷达" :image-size="80" />
            </div>
          </div>

          <!-- 今日目标 -->
          <div class="chart-card today-goal-card">
            <h3 class="card-title">今日目标</h3>
            <div v-if="todayGoalTask" class="today-goal-body">
              <p class="today-goal-name">{{ todayGoalTask.name }}</p>
              <el-button type="primary" size="small" @click="enterTraining(todayGoalTask)">
                去完成
              </el-button>
            </div>
            <el-empty v-else description="暂无推荐任务" :image-size="50" />
          </div>

          <!-- 待优化案例（成功率 &lt; 80%） -->
          <div v-if="needOptimizationTasks.length > 0" class="chart-card need-optimize-card">
            <h3 class="card-title">待优化案例</h3>
            <p class="card-desc">以下任务运行成功率低于 80%，建议调优</p>
            <div class="need-optimize-list">
              <div
                v-for="t in needOptimizationTasks"
                :key="t.task.id"
                class="need-optimize-item"
                tabindex="0"
                role="button"
                @click="enterTraining(t.task)"
                @keydown.enter.prevent="enterTraining(t.task)"
                @keydown.space.prevent="enterTraining(t.task)"
              >
                <span class="need-optimize-name">{{ t.task.name }}</span>
                <span class="need-optimize-rate">{{ t.passRateText }}</span>
              </div>
            </div>
          </div>

          <!-- Bad Case 统计：近期 5 条运行异常 -->
          <div class="chart-card bad-case-card">
            <h3 class="card-title">近期运行异常</h3>
            <div class="recent-snapshot">
              <template v-if="recentBadTraces.length === 0">
                <el-empty description="暂无异常记录" :image-size="50" />
              </template>
              <template v-else>
                <div
                  v-for="t in recentBadTraces"
                  :key="t.id"
                  class="recent-item"
                  tabindex="0"
                  role="button"
                  :aria-label="`查看运行记录：${getTaskName(t.taskId)}，${formatTimeAgo(t.createdAt)}`"
                  @click="goToTaskWithTrace(t.taskId, t.id)"
                  @keydown.enter="goToTaskWithTrace(t.taskId, t.id)"
                  @keydown.space.prevent="goToTaskWithTrace(t.taskId, t.id)"
                >
                  <StatusDot :status="t.status" class="recent-dot" />
                  <div class="recent-item-body">
                    <div class="recent-item-meta">
                      <span class="recent-task-name">{{ getTaskName(t.taskId) }}</span>
                      <span class="recent-time">{{ formatTimeAgo(t.createdAt) }}</span>
                    </div>
                    <span class="recent-status-text">{{ traceStatusLabel(t.status) }}</span>
                  </div>
                </div>
              </template>
            </div>
          </div>
        </div>
      </div>

      <!-- 底部：实训活跃度热力图 -->
      <div class="heatmap-section">
        <div class="chart-card heatmap-card">
          <h3 class="card-title">实训活跃度</h3>
          <ContributionHeatmap :daily-stats="dailyStats" />
        </div>
      </div>
    </div>

  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, computed, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Timer, Check, Star, DataLine, DataBoard, DataAnalysis, Setting, CircleCheckFilled, ArrowRight } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import studentWorkflowApi from '@/api/studentWorkflowApi'
import executionTraceApi from '@/api/executionTraceApi'
import standardTrainingApi from '@/api/standardTrainingApi'
import type { DashboardStatsResponse, DailyStatItem } from '@/api/executionTraceApi'
import useAuth from '@/composables/useAuth'
import type { Task, StudentWorkflow, ExecutionTrace } from '@/api/types'
import { traceStatusLabel } from '@/utils/executionTraceFormat'
import { ElMessage } from 'element-plus'
import StatusDot from '@/components/common/StatusDot.vue'
import ContributionHeatmap from '@/components/dashboard/ContributionHeatmap.vue'
import {
  getTopicsByTaskType,
  taskBelongsToTaskType,
  getDifficultyLabel,
  getDifficultyClass
} from '@/constants/studyPlan'

import { use } from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'
import { RadarChart } from 'echarts/charts'
import { TooltipComponent, LegendComponent, GridComponent } from 'echarts/components'
import VChart from 'vue-echarts'

use([CanvasRenderer, RadarChart, TooltipComponent, LegendComponent, GridComponent])

const { user } = useAuth()
const router = useRouter()

const isTeacher = computed(() => {
  const r = (user.value?.role || '').toString().toLowerCase()
  return r === 'teacher' || r === 'admin'
})

const tasks = ref<Task[]>([])
const workflows = ref<StudentWorkflow[]>([])
const dashboardStats = ref<DashboardStatsResponse | null>(null)
const recentTraces = ref<ExecutionTrace[]>([])
const recentTracesFull = ref<ExecutionTrace[]>([]) // 用于 lastRunByTaskId 与 radar
const taskStatsMap = ref<Map<string, { total: number; succeeded: number; failed: number; stopped: number; recommend: boolean }>>(new Map())
/** 各任务的标准演练步骤进展与状态：currentStepIndex、totalSteps、status（NOT_STARTED/IN_PROGRESS/SUBMITTED） */
const stepProgressByTaskId = ref<Map<string, { currentStepIndex: number; totalSteps: number; status?: string }>>(new Map())
const lastRunByTaskId = ref<Map<string, ExecutionTrace>>(new Map())
/** 学习计划专题展开状态 */
const expandedTopicIds = ref<string[]>([])
/** 每日执行次数（热力图） */
const dailyStats = ref<DailyStatItem[]>([])

function toggleTopic(topicId: string) {
  const idx = expandedTopicIds.value.indexOf(topicId)
  if (idx >= 0) {
    expandedTopicIds.value = expandedTopicIds.value.filter(id => id !== topicId)
  } else {
    expandedTopicIds.value = [...expandedTopicIds.value, topicId]
  }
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

// 关卡任务：顺序由后端 sortOrder 保证，完成度来自标准演练的步骤进展，状态来自 state.status
const levelTasks = computed((): LevelTask[] => {
  const stepProgress = stepProgressByTaskId.value
  return tasks.value.map(t => {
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
    const taskStatus = step?.status ?? w?.status ?? 'pending'
    return {
      ...t,
      progress,
      status: taskStatus,
      isCompleted: progress === 100
    }
  })
})

/** 单任务行展示数据（难度、通过率、状态文案与样式；优先用后端 state.status 三态） */
function buildTaskRow(task: LevelTask) {
  const stats = taskStatsMap.value.get(task.id)
  const total = stats ? stats.succeeded + stats.failed + stats.stopped : 0
  const passRate = total > 0 && stats ? (stats.succeeded / total) * 100 : null
  const passRateText = passRate != null ? `${Math.round(passRate)}%` : '—'
  const difficultyLabel = getDifficultyLabel(task.difficulty)
  const difficultyClass = getDifficultyClass(task.difficulty)
  const progress = task.progress ?? 0
  const backendStatus = task.status ?? ''
  let statusLabel = '未开始'
  let statusClass = 'status-pending'
  if (backendStatus === 'SUBMITTED') {
    statusLabel = '已提交'
    statusClass = 'status-submitted'
  } else if (backendStatus === 'IN_PROGRESS') {
    statusLabel = '进行中'
    statusClass = 'status-attempted'
  } else if (backendStatus === 'NOT_STARTED' || !backendStatus) {
    if (progress === 100) {
      statusLabel = '通过'
      statusClass = 'status-solved'
    } else if (progress > 0) {
      statusLabel = '尝试中'
      statusClass = 'status-attempted'
    } else {
      statusLabel = '未开始'
      statusClass = 'status-pending'
    }
  } else {
    if (progress === 100) {
      statusLabel = '通过'
      statusClass = 'status-solved'
    } else if (progress > 0) {
      statusLabel = '尝试中'
      statusClass = 'status-attempted'
    }
  }
  return {
    task,
    progress,
    difficultyLabel,
    difficultyClass,
    passRateText,
    statusLabel,
    statusClass
  }
}

/** 按 taskType 分组的任务列表，专题顺序由配置与数据决定 */
const topicsWithTasks = computed(() => {
  const levelList = levelTasks.value
  const topics = getTopicsByTaskType(levelList)
  return topics.map(topic => {
    const tasksInTopic = levelList.filter(t => taskBelongsToTaskType(t, topic.id))
    const completedCount = tasksInTopic.filter(t => (t as LevelTask).progress === 100).length
    const rows = tasksInTopic.map(t => buildTaskRow(t as LevelTask))
    return {
      id: topic.id,
      title: topic.title,
      tasks: rows,
      completedCount
    }
  })
})

/** 待优化：成功率 < 80% 且至少运行过 1 次 */
const needOptimizationTasks = computed(() => {
  const list: { task: LevelTask; passRateText: string }[] = []
  for (const t of levelTasks.value) {
    const stats = taskStatsMap.value.get(t.id)
    const total = stats ? stats.succeeded + stats.failed + stats.stopped : 0
    if (total < 1) continue
    const rate = stats!.succeeded / total
    if (rate < 0.8) {
      list.push({ task: t, passRateText: `${Math.round(rate * 100)}%` })
    }
  }
  return list
})

/** 近期 5 条运行异常（FAILED / STOPPED） */
const recentBadTraces = computed(() => {
  return recentTracesFull.value
    .filter(t => ['FAILED', 'STOPPED', 'ERROR'].includes((t.status || '').toUpperCase()))
    .slice(0, 5)
})

/** 今日推荐任务：优先待优化中的第一个，否则按专题顺序第一个未完成 */
const todayGoalTask = computed((): LevelTask | null => {
  if (needOptimizationTasks.value.length > 0) {
    return needOptimizationTasks.value[0].task
  }
  for (const topic of topicsWithTasks.value) {
    const firstIncomplete = topic.tasks.find(r => r.progress < 100)
    if (firstIncomplete) return firstIncomplete.task
  }
  return null
})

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

function getTaskName(taskId: string): string {
  const task = tasks.value.find(t => t.id === taskId)
  return task?.name ?? '未知任务'
}

function enterTraining(task: Task) {
  router.push({ name: 'learning-training-mode', params: { taskId: task.id } })
}

function goToTaskWithTrace(taskId: string, traceId: string) {
  router.push({ name: 'learning-training-standard', params: { taskId }, query: { traceId } })
}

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
      dailyStats.value = []
      return
    }

    const [stats, traceRes, dailyRes] = await Promise.all([
      executionTraceApi.getDashboardStats({ userId: currentUserId.value }),
      executionTraceApi.getExecutionTraceList({ userId: currentUserId.value, page: 1, size: 30 }),
      executionTraceApi.getDashboardStatsDaily({ userId: currentUserId.value, days: 180 })
    ])
    dashboardStats.value = stats
    dailyStats.value = dailyRes ?? []
    const traceList = traceRes?.list ?? []
    recentTracesFull.value = traceList
    recentTraces.value = traceList.slice(0, 5)

    const byTask = new Map<string, ExecutionTrace>()
    for (const t of traceList) {
      if (!byTask.has(t.taskId)) byTask.set(t.taskId, t)
    }
    lastRunByTaskId.value = byTask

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

    // 拉取各任务的标准演练步骤进展与任务状态（实验进展），用于完成度与三态展示
    const stepMap = new Map<string, { currentStepIndex: number; totalSteps: number; status?: string }>()
    await Promise.all(
      tasks.value.map(async task => {
        try {
          const view = await standardTrainingApi.getView(currentUserId.value, task.id)
          const totalSteps = view?.protocol?.steps?.length ?? 0
          const currentStepIndex = view?.state?.currentStepIndex ?? 0
          const status = view?.state?.status ?? undefined
          stepMap.set(task.id, { currentStepIndex, totalSteps, status })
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

watch(
  topicsWithTasks,
  (topics) => {
    if (topics.length > 0 && expandedTopicIds.value.length === 0) {
      expandedTopicIds.value = [topics[0].id]
    }
  },
  { immediate: true }
)

onMounted(() => {
  fetchData()
})
</script>

<style scoped>
.dashboard-page {
  --dash-bg: var(--bg-color, #F5F3FF);
  --dash-card: var(--card-bg, #ffffff);
  --dash-text: var(--text-color, #1E1B4B);
  --dash-muted: var(--text-color-secondary, #5c6b7a);
  --dash-border: var(--card-border, #e8ecf0);
  --dash-primary: var(--el-color-primary, #00B578);
  --dash-radius: 16px;
  min-height: 100vh;
  background: var(--dash-bg);
}

.dashboard-container {
  max-width: 1400px;
  margin: 0 auto;
  padding: 12px;
  font-family: var(--font-body, 'Fira Sans', 'DM Sans', system-ui, sans-serif);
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

.quick-entries {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 16px;
}

.quick-entry {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 8px 14px;
  border-radius: 10px;
  background: var(--dash-card);
  border: 1px solid var(--dash-border);
  color: var(--dash-text);
  font-size: 13px;
  text-decoration: none;
  cursor: pointer;
  transition: color 0.2s ease, background-color 0.2s ease, border-color 0.2s ease, box-shadow 0.2s ease;
}

.quick-entry:hover {
  background: var(--dash-bg);
  border-color: var(--el-color-primary, #00B578);
  color: var(--el-color-primary, #00B578);
}

.quick-entry:focus-visible {
  outline: 2px solid var(--el-color-primary, #00B578);
  outline-offset: 2px;
}

.quick-entry-icon {
  font-size: 18px;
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
  border-radius: var(--dash-radius);
  padding: 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border: 1px solid var(--dash-border);
  box-shadow: var(--card-shadow, 0 2px 12px rgba(0, 0, 0, 0.04));
  transition: box-shadow 0.2s ease;
  cursor: default;
}

.stat-card:hover {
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

.icon-satisfied {
  background: #fff7e6;
  color: #fa8c16;
}

.dashboard-layout {
  display: flex;
  gap: 24px;
}

.main-panel {
  flex: 3;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 24px;
}

.right-panel {
  flex: 2;
  display: flex;
  flex-direction: column;
  gap: 24px;
  min-width: 280px;
}

.chart-card {
  background: var(--dash-card);
  border-radius: var(--dash-radius);
  padding: 24px;
  border: 1px solid var(--dash-border);
  box-shadow: var(--card-shadow, 0 2px 12px rgba(0, 0, 0, 0.04));
  transition: box-shadow 0.2s ease;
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

/* 学习计划专题 */
.study-plan-card {
  flex: 1;
}

.study-plan-empty {
  padding: 24px;
}

.study-plan-section {
  border: 1px solid var(--dash-border);
  border-radius: 10px;
  margin-bottom: 12px;
  overflow: hidden;
}

.study-plan-section:last-child {
  margin-bottom: 0;
}

.study-plan-section-header {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  cursor: pointer;
  background: var(--dash-card);
  transition: background-color 0.2s ease;
}

.study-plan-section-header:hover {
  background: var(--dash-bg);
}

.study-plan-section-header:focus-visible {
  outline: 2px solid var(--el-color-primary, #00B578);
  outline-offset: -2px;
}

.section-chevron {
  font-size: 14px;
  color: var(--dash-muted);
  transition: transform 0.2s ease;
}

.study-plan-section.is-expanded .section-chevron {
  transform: rotate(90deg);
}

.section-title {
  flex: 1;
  font-size: 14px;
  font-weight: 600;
  color: var(--dash-text);
}

.section-progress {
  font-size: 12px;
  color: var(--dash-muted);
}

.study-plan-section-body {
  padding: 0 14px 12px;
  border-top: 1px solid var(--dash-border);
  background: var(--dash-bg);
}

.task-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  border-radius: 6px;
  cursor: pointer;
  transition: background-color 0.2s ease;
}

.task-row:hover {
  background: var(--dash-card);
}

.task-row:focus-visible {
  outline: 2px solid var(--el-color-primary, #00B578);
  outline-offset: -2px;
}

.task-row-index {
  width: 20px;
  font-size: 12px;
  color: var(--dash-muted);
  flex-shrink: 0;
}

.task-row-status {
  width: 20px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.task-row-status .el-icon {
  font-size: 16px;
  color: #00B578;
}

.task-row-status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.task-row-status.status-solved .task-row-status-dot { background: #00B578; }
.task-row-status.status-attempted .task-row-status-dot { background: #FF9900; }
.task-row-status.status-submitted .task-row-status-dot { background: #00B578; }
.task-row-status.status-pending .task-row-status-dot { background: #c9cdd4; }

.task-row-name {
  flex: 1;
  font-size: 13px;
  color: var(--dash-text);
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.task-row-difficulty {
  font-size: 11px;
  padding: 2px 6px;
  border-radius: 4px;
  flex-shrink: 0;
}

.task-row-difficulty.is-easy {
  background: rgba(0, 181, 120, 0.12);
  color: #00B578;
}

.task-row-difficulty.is-medium {
  background: rgba(255, 153, 0, 0.12);
  color: #d48806;
}

.task-row-difficulty.is-hard {
  background: rgba(255, 77, 79, 0.12);
  color: #cf1322;
}

.task-row-rate {
  font-size: 12px;
  color: var(--dash-muted);
  min-width: 32px;
  text-align: right;
}

/* 今日目标 */
.today-goal-card .card-title {
  margin-bottom: 12px;
}

.today-goal-body {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.today-goal-name {
  font-size: 14px;
  color: var(--dash-text);
  margin: 0;
}

/* 待优化案例 */
.card-desc {
  font-size: 12px;
  color: var(--dash-muted);
  margin: -8px 0 12px;
}

.need-optimize-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.need-optimize-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 10px;
  border-radius: 6px;
  cursor: pointer;
  transition: background-color 0.2s ease;
}

.need-optimize-item:hover {
  background: var(--dash-bg);
}

.need-optimize-item:focus-visible {
  outline: 2px solid var(--el-color-primary, #00B578);
  outline-offset: -2px;
}

.need-optimize-name {
  font-size: 13px;
  color: var(--dash-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.need-optimize-rate {
  font-size: 12px;
  color: var(--el-color-danger, #f56c6c);
  flex-shrink: 0;
}

/* 热力图区域 */
.heatmap-section {
  margin-top: 24px;
}

.heatmap-card .card-title {
  margin-bottom: 12px;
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
  align-items: flex-start;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  cursor: pointer;
  transition: background-color 0.2s ease;
  border: 1px solid transparent;
}

.recent-item:hover {
  background: var(--dash-bg);
}

.recent-item:focus-visible,
.stat-card:focus-within {
  outline: 2px solid var(--el-color-primary, #00B578);
  outline-offset: 2px;
}

.recent-dot {
  flex-shrink: 0;
  margin-top: 2px;
}

.recent-item-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.recent-item-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  font-size: 12px;
}

.recent-task-name {
  font-weight: 500;
  color: var(--dash-text);
}

.recent-time {
  color: var(--dash-muted);
}

.recent-status-text {
  color: var(--dash-muted);
  font-size: 11px;
}

.recent-preview {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  color: var(--dash-muted);
}

@media (max-width: 1024px) {
  .dashboard-layout {
    flex-direction: column;
  }
}

@media (max-width: 768px) {
  .stats-row {
    flex-direction: column;
  }
  .quick-entries {
    flex-direction: column;
  }
}
</style>
