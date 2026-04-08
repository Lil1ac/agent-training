<!--
  实训首页：核心看板、学习计划专题折叠、任务行、能力雷达、待优化与近期异常、实训活跃度热力图。
  路由：/learning/dashboard。视觉与登录页统一：暖色中性、Instrument Serif + Fira Sans、深青绿强调。
-->
<template>
  <div class="dashboard-page" role="main" aria-label="实训首页">
    <div class="dashboard-accent" aria-hidden="true"></div>
    <div class="dashboard-container">
      <div class="dashboard-header dash-anim" style="--anim-order: 0">
        <div class="header-top">
          <div class="header-text">
            <h1 class="greeting">{{ user?.username || 'Student' }}，你好</h1>
            <p class="sub-greeting">从下方学习计划选择任务开始练习，或查看执行记录与统计。</p>
          </div>
          <div class="header-cta">
            <el-button
              v-if="todayGoalTask"
              type="primary"
              size="large"
              class="main-cta"
              @click="enterTraining(todayGoalTask)"
            >
              <el-icon class="cta-icon"><VideoPlay /></el-icon>
              开始今日实训
            </el-button>
            <el-button
              v-else-if="levelTasks.length > 0"
              type="primary"
              size="large"
              class="main-cta"
              @click="goToFirstTask"
            >
              <el-icon class="cta-icon"><VideoPlay /></el-icon>
              开始实训
            </el-button>
          </div>
        </div>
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
          <el-dropdown v-if="isTeacher" trigger="click" @command="handleQuickCommand">
            <a class="quick-entry quick-entry-more" href="#" @click.prevent aria-label="更多入口">
              <el-icon class="quick-entry-icon"><MoreFilled /></el-icon>
              <span>更多</span>
              <el-icon class="quick-entry-arrow"><ArrowDown /></el-icon>
            </a>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="workspace-statistics">
                  <el-icon><DataAnalysis /></el-icon>
                  执行统计
                </el-dropdown-item>
                <el-dropdown-item command="workspace-task-manage">
                  <el-icon><Setting /></el-icon>
                  任务配置
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </div>

      <!-- 一、核心看板层 -->
      <div class="stats-row dash-anim" style="--anim-order: 1">
        <div class="stat-card" tabindex="0" role="region" aria-label="今日实验">
          <div class="stat-content">
            <div class="stat-number">{{ dashboardStats?.todayCount ?? 0 }}</div>
            <div class="stat-label">今日实验</div>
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
            <div class="stat-label">调优成功率</div>
          </div>
          <div class="stat-icon icon-success">
            <el-icon><Check /></el-icon>
          </div>
        </div>
        <div class="stat-card" tabindex="0" role="region" aria-label="满意任务数">
          <div class="stat-content">
            <div class="stat-number">{{ dashboardStats?.satisfiedCount ?? 0 }}</div>
            <div class="stat-label">满意任务数</div>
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
        <!-- 左侧：实训专题 · 学习计划 -->
        <div class="main-panel dash-anim" style="--anim-order: 2">
          <div class="chart-card study-plan-card">
            <div class="study-plan-head">
              <div class="card-title-row">
                <h3 class="card-title">实训专题 · 学习计划</h3>
                <div v-if="topicsWithTasksFiltered.length > 0" class="card-actions">
                <button
                  type="button"
                  class="text-btn"
                  @click="expandAllTopics"
                >
                  全部展开
                </button>
                <span class="card-actions-sep">|</span>
                <button
                  type="button"
                  class="text-btn"
                  @click="collapseAllTopics"
                >
                  全部折叠
                </button>
              </div>
              </div>
            <p v-if="levelTasks.length > 0" class="study-plan-desc">按专题查看任务，点击任务进入演练</p>
            </div>
            <!-- 筛选与排序 -->
            <div v-if="levelTasks.length > 0" class="study-plan-filters">
              <el-input
                v-model="studyPlanSearch"
                placeholder="搜索任务名"
                clearable
                class="filter-search"
                :prefix-icon="Search"
              />
              <el-select
                v-model="studyPlanDifficulty"
                placeholder="难度"
                clearable
                class="filter-difficulty"
              >
                <el-option
                  v-for="opt in DIFFICULTY_OPTIONS"
                  :key="opt.value"
                  :label="opt.label"
                  :value="opt.value"
                />
              </el-select>
              <el-select
                v-model="studyPlanTags"
                placeholder="标签"
                multiple
                collapse-tags
                collapse-tags-tooltip
                clearable
                class="filter-tags"
              >
                <el-option
                  v-for="opt in TAG_OPTIONS"
                  :key="opt.value"
                  :label="opt.label"
                  :value="opt.value"
                />
              </el-select>
              <el-select
                v-model="studyPlanSort"
                class="filter-sort"
              >
                <el-option
                  v-for="opt in studyPlanSortOptions"
                  :key="opt.value"
                  :label="opt.label"
                  :value="opt.value"
                />
              </el-select>
              <div class="filter-group-toggle">
                <el-radio-group v-model="studyPlanGroupByTopic" size="small">
                  <el-radio-button :value="true">分专题</el-radio-button>
                  <el-radio-button :value="false">不分专题</el-radio-button>
                </el-radio-group>
              </div>
            </div>
            <el-empty v-if="levelTasks.length === 0" description="暂无实训任务，从左侧实训工作台选择任务开始练习" :image-size="60" class="study-plan-empty" />
            <el-empty v-else-if="topicsWithTasksFiltered.length === 0" description="没有匹配的任务，试试调整筛选条件" :image-size="50" class="study-plan-empty" />
            <template v-else>
              <div
                v-for="topic in topicsWithTasksFiltered"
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

        <!-- 右侧：题目完成总览、能力雷达、需要关注 -->
        <div class="right-panel dash-anim" style="--anim-order: 3">
          <!-- 题目完成总览 + 按难度 -->
          <div v-if="levelTasks.length > 0" class="chart-card progress-overview-card">
            <h3 class="card-title">任务完成</h3>
            <div class="progress-overview-inner">
              <div class="progress-overview-left">
                <div class="progress-ring-wrap">
                  <svg class="progress-ring" viewBox="0 0 120 120" aria-hidden="true">
                    <circle class="progress-ring-bg" cx="60" cy="60" r="52" fill="none" stroke-width="12" />
                    <circle
                      class="progress-ring-fill"
                      cx="60"
                      cy="60"
                      r="52"
                      fill="none"
                      stroke-width="12"
                      :stroke-dasharray="progressRingDash"
                      stroke-dashoffset="0"
                    />
                  </svg>
                  <div class="progress-ring-center">
                    <div class="progress-ring-main">{{ progressSummary.completed }}/{{ progressSummary.total }}</div>
                    <div class="progress-ring-label">
                      <el-icon class="progress-ring-icon"><CircleCheckFilled /></el-icon>
                      已解答
                    </div>
                    <div v-if="progressSummary.inProgress > 0" class="progress-ring-sub">{{ progressSummary.inProgress }} 尝试中</div>
                  </div>
                </div>
              </div>
              <div class="progress-overview-right">
                <div
                  v-for="d in difficultyStats"
                  :key="d.difficulty"
                  class="difficulty-stat-card"
                  :class="`is-${d.difficultyClass}`"
                >
                  <span class="difficulty-stat-label">{{ d.label }}</span>
                  <span class="difficulty-stat-value">{{ d.completed }}/{{ d.total }}</span>
                </div>
              </div>
            </div>
          </div>

          <!-- 能力评估 · 五维雷达 -->
          <div class="chart-card radar-card">
            <h3 class="card-title">能力评估 · 五维雷达</h3>
            <div class="radar-wrapper">
              <v-chart v-if="radarOption.indicator?.length" class="echart" :option="radarOption" autoresize />
              <el-empty v-else description="完成实验后生成能力雷达" :image-size="80" />
            </div>
          </div>

          <!-- 需要关注：待优化 + 近期异常 合并 -->
          <div v-if="needOptimizationTasks.length > 0 || recentBadTraces.length > 0" class="chart-card need-attention-card">
            <div class="need-attention-head">
              <h3 class="card-title">需要关注</h3>
              <p class="need-attention-desc">成功率偏低或近期异常，建议优先处理</p>
            </div>
            <div v-if="needOptimizationTasks.length > 0" class="need-attention-block">
              <p class="need-attention-subtitle">成功率低于 80%</p>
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
            <div v-if="recentBadTraces.length > 0" class="need-attention-block">
              <p class="need-attention-subtitle">近期运行异常</p>
              <div class="recent-snapshot">
                <div
                  v-for="t in recentBadTraces.slice(0, 3)"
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
              </div>
              <a
                v-if="recentBadTraces.length > 0"
                class="view-all-link"
                href="#"
                @click.prevent="router.push({ name: 'learning-execution-trace' })"
              >
                查看全部执行记录
              </a>
            </div>
          </div>
        </div>
      </div>

      <!-- 底部：最近执行 -->
      <div class="recent-runs-section dash-anim" style="--anim-order: 4">
        <div class="chart-card recent-runs-card">
          <div class="recent-runs-head">
            <h3 class="card-title">最近执行</h3>
            <p v-if="currentUserId && recentTraces.length > 0" class="recent-runs-desc">点击某条可查看该次运行详情</p>
          </div>
          <template v-if="!currentUserId">
            <p class="recent-runs-empty">登录后查看最近执行记录</p>
          </template>
          <template v-else-if="recentTraces.length === 0">
            <p class="recent-runs-empty">暂无执行记录，完成实验后将在此展示</p>
          </template>
          <template v-else>
            <div class="recent-runs-list">
              <div
                v-for="t in recentTraces"
                :key="t.id"
                class="recent-run-item"
                tabindex="0"
                role="button"
                :aria-label="`${getTaskName(t.taskId)}，${traceStatusLabel(t.status)}，${formatTimeAgo(t.createdAt)}`"
                @click="goToTaskWithTrace(t.taskId, t.id)"
                @keydown.enter.prevent="goToTaskWithTrace(t.taskId, t.id)"
                @keydown.space.prevent="goToTaskWithTrace(t.taskId, t.id)"
              >
                <StatusDot :status="t.status" class="recent-run-dot" />
                <div class="recent-run-body">
                  <span class="recent-run-task">{{ getTaskName(t.taskId) }}</span>
                  <span class="recent-run-meta">{{ formatTimeAgo(t.createdAt) }} · {{ traceStatusLabel(t.status) }}</span>
                </div>
              </div>
            </div>
            <a
              class="recent-runs-link"
              href="#"
              @click.prevent="router.push({ name: 'learning-execution-trace' })"
            >
              查看全部执行记录
            </a>
          </template>
        </div>
      </div>
    </div>

  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, computed, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Timer, Check, Star, DataLine, DataBoard, DataAnalysis, Setting, CircleCheckFilled, ArrowRight, VideoPlay, MoreFilled, ArrowDown, Search } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import studentWorkflowApi from '@/api/studentWorkflowApi'
import executionTraceApi from '@/api/executionTraceApi'
import standardTrainingApi from '@/api/standardTrainingApi'
import type { DashboardStatsResponse } from '@/api/executionTraceApi'
import useAuth from '@/composables/useAuth'
import type { Task, StudentWorkflow, ExecutionTrace } from '@/api/types'
import { traceStatusLabel } from '@/utils/executionTraceFormat'
import { ElMessage } from 'element-plus'
import StatusDot from '@/components/common/StatusDot.vue'
import {
  getTopicsByTaskType,
  taskBelongsToTaskType,
  getDifficultyLabel,
  getDifficultyClass,
  taskHasTag,
  TAG_OPTIONS,
  DIFFICULTY_OPTIONS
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

/** 学习计划筛选与排序 */
const studyPlanGroupByTopic = ref(true)
const studyPlanSort = ref<'default' | 'difficulty-asc' | 'difficulty-desc' | 'progress' | 'name'>('default')
const studyPlanDifficulty = ref('')
const studyPlanTags = ref<string[]>([])
const studyPlanSearch = ref('')

const studyPlanSortOptions = [
  { label: '默认顺序', value: 'default' },
  { label: '难度从易到难', value: 'difficulty-asc' },
  { label: '难度从难到易', value: 'difficulty-desc' },
  { label: '未完成优先', value: 'progress' },
  { label: '名称 A-Z', value: 'name' }
]

function toggleTopic(topicId: string) {
  const idx = expandedTopicIds.value.indexOf(topicId)
  if (idx >= 0) {
    expandedTopicIds.value = expandedTopicIds.value.filter(id => id !== topicId)
  } else {
    expandedTopicIds.value = [...expandedTopicIds.value, topicId]
  }
}

function expandAllTopics() {
  expandedTopicIds.value = topicsWithTasksFiltered.value.map(t => t.id)
}

function collapseAllTopics() {
  expandedTopicIds.value = []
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

/** 难度排序权重：简单=0 中等=1 困难=2 */
function difficultySortKey(d: string | undefined): number {
  if (d === '简单') return 0
  if (d === '困难') return 2
  return 1
}

/** 应用筛选与排序后的任务列表 */
const filteredLevelTasks = computed((): LevelTask[] => {
  let list = [...levelTasks.value]
  const kw = studyPlanSearch.value.trim().toLowerCase()
  const diff = studyPlanDifficulty.value
  const tags = studyPlanTags.value

  if (kw) {
    list = list.filter(t => (t.name || '').toLowerCase().includes(kw))
  }
  if (diff) {
    list = list.filter(t => (t.difficulty || '') === diff)
  }
  if (tags.length > 0) {
    list = list.filter(t => tags.some(tag => taskHasTag(t, tag)))
  }

  const order = studyPlanSort.value
  if (order === 'difficulty-asc') {
    list = [...list].sort((a, b) => difficultySortKey(a.difficulty) - difficultySortKey(b.difficulty))
  } else if (order === 'difficulty-desc') {
    list = [...list].sort((a, b) => difficultySortKey(b.difficulty) - difficultySortKey(a.difficulty))
  } else if (order === 'progress') {
    list = [...list].sort((a, b) => (a.progress ?? 0) - (b.progress ?? 0))
  } else if (order === 'name') {
    list = [...list].sort((a, b) => (a.name || '').localeCompare(b.name || '', 'zh-CN'))
  }
  return list
})

/** 学习计划展示：分专题或不分专题（全部任务一条列表） */
const topicsWithTasksFiltered = computed(() => {
  const list = filteredLevelTasks.value
  if (list.length === 0) return []

  if (studyPlanGroupByTopic.value) {
    const topics = getTopicsByTaskType(list)
    return topics.map(topic => {
      const tasksInTopic = list.filter(t => taskBelongsToTaskType(t, topic.id))
      const completedCount = tasksInTopic.filter(t => (t as LevelTask).progress === 100).length
      const rows = tasksInTopic.map(t => buildTaskRow(t as LevelTask))
      return {
        id: topic.id,
        title: topic.title,
        tasks: rows,
        completedCount
      }
    })
  }
  const rows = list.map(t => buildTaskRow(t))
  const completedCount = list.filter(t => t.progress === 100).length
  return [{ id: '_all', title: '全部任务', tasks: rows, completedCount }]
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

/** 题目完成总览：已解答数、总数、尝试中数（用于圆形进度区） */
const progressSummary = computed(() => {
  const list = levelTasks.value
  const total = list.length
  const completed = list.filter(t => t.progress === 100).length
  const inProgress = list.filter(t => t.status === 'IN_PROGRESS' || ((t.progress ?? 0) > 0 && (t.progress ?? 0) < 100)).length
  return { total, completed, inProgress }
})

/** 圆形进度条 stroke-dasharray：周长约 2*π*52，按完成比例 */
const progressRingDash = computed(() => {
  const { total, completed } = progressSummary.value
  if (total <= 0) return '0 327'
  const circumference = 2 * Math.PI * 52
  const filled = (completed / total) * circumference
  return `${filled} 327`
})

/** 按难度（简单/中等/困难）的完成数与总数 */
const difficultyStats = computed(() => {
  const list = levelTasks.value
  return DIFFICULTY_OPTIONS.map(opt => {
    const diff = opt.value
    const inDiff = list.filter(t => (t.difficulty || '中等') === diff)
    const total = inDiff.length
    const completed = inDiff.filter(t => t.progress === 100).length
    return {
      difficulty: diff,
      label: opt.label,
      difficultyClass: getDifficultyClass(diff),
      total,
      completed
    }
  }).filter(d => d.total > 0)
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

function goToTaskWithTrace(_taskId: string, traceId: string) {
  router.push({ name: 'learning-execution-trace', query: { traceId } })
}

function goToFirstTask() {
  for (const topic of topicsWithTasks.value) {
    const first = topic.tasks[0]?.task
    if (first) {
      enterTraining(first)
      return
    }
  }
}

function handleQuickCommand(command: string) {
  if (command === 'workspace-statistics') router.push({ name: 'workspace-statistics' })
  else if (command === 'workspace-task-manage') router.push({ name: 'workspace-task-manage' })
}

// 五维雷达：五个任务类型完成的数量的百分比当作得分（基础功能、插件工具、知识问答、流程编排、智能对话）
const RADAR_TASK_TYPES = ['基础功能', '插件工具', '知识问答', '流程编排', '智能对话'] as const
const radarOption = computed(() => {
  const list = levelTasks.value
  const indicators = RADAR_TASK_TYPES.map(name => ({ name, max: 100 }))
  const values = RADAR_TASK_TYPES.map(typeId => {
    const inType = list.filter(t => taskBelongsToTaskType(t, typeId))
    const total = inType.length
    if (total === 0) return 0
    const completed = inType.filter(t => t.progress === 100).length
    return Math.round((completed / total) * 100)
  })
  return {
    backgroundColor: 'transparent',
    indicator: indicators,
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
        data: [
          {
            value: values,
            name: '能力',
            areaStyle: { color: 'rgba(13, 92, 84, 0.22)' },
            lineStyle: { color: '#0d5c54' },
            itemStyle: { color: '#0d5c54' }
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

    const statsMap = new Map<string, { total: number; succeeded: number; failed: number; stopped: number; recommend: boolean }>()
    const taskIds = tasks.value.map(t => t.id)
    if (taskIds.length > 0) {
      const statsBatch = await executionTraceApi.getStatsBatch(taskIds)
      for (const task of tasks.value) {
        const s = statsBatch[task.id] ?? { total: 0, succeeded: 0, failed: 0, stopped: 0 }
        statsMap.set(task.id, {
          ...s,
          recommend: s.failed >= 2 && s.succeeded > 0
        })
      }
    }
    taskStatsMap.value = statsMap

    // 拉取各任务的标准演练步骤进展与任务状态（实验进展），用于完成度与三态展示
    const stepMap = new Map<string, { currentStepIndex: number; totalSteps: number; status?: string }>()
    if (taskIds.length > 0) {
      const viewBatch = await standardTrainingApi.getViewBatch(currentUserId.value, taskIds)
      for (const task of tasks.value) {
        const v = viewBatch[task.id]
        if (v) {
          stepMap.set(task.id, { currentStepIndex: v.currentStepIndex, totalSteps: v.totalSteps, status: v.status })
        } else {
          stepMap.set(task.id, { currentStepIndex: 0, totalSteps: 0 })
        }
      }
    }
    stepProgressByTaskId.value = stepMap
  } catch (error) {
    console.error('获取看板数据失败', error)
    ElMessage.error('无法加载看板数据')
  }
}

watch(
  topicsWithTasksFiltered,
  (topics) => {
    if (topics.length > 0) {
      expandedTopicIds.value = topics.map(t => t.id)
    }
  },
  { immediate: true }
)

watch(studyPlanGroupByTopic, (byTopic) => {
  if (!byTopic && topicsWithTasksFiltered.value.length > 0) {
    expandedTopicIds.value = ['_all']
  }
})

onMounted(() => {
  fetchData()
})
</script>

<style scoped>
.dashboard-page {
  --dash-bg: #f5f2ed;
  --dash-card: #fdfcfa;
  --dash-text: #1c1917;
  --dash-muted: #57534e;
  --dash-border: #e8e4dd;
  --dash-primary: #0d5c54;
  --dash-primary-hover: #0a4942;
  --dash-radius: 12px;
  --dash-font-title: 'Instrument Serif', Georgia, serif;
  --dash-font-body: 'Fira Sans', system-ui, sans-serif;
  min-height: 100vh;
  background: var(--dash-bg);
  font-family: var(--dash-font-body);
  position: relative;
}

.dashboard-accent {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 4px;
  background: var(--dash-primary);
  z-index: 0;
}

.dashboard-container {
  position: relative;
  z-index: 1;
  max-width: 1200px;
  margin: 0 auto;
  padding: 28px 24px;
}

/* 入场动效 */
.dash-anim {
  opacity: 0;
  animation: dashFadeIn 0.35s ease forwards;
  animation-delay: calc(var(--anim-order, 0) * 0.08s);
}

@keyframes dashFadeIn {
  from {
    opacity: 0;
    transform: translateY(12px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@media (prefers-reduced-motion: reduce) {
  .dash-anim {
    animation: none;
    opacity: 1;
  }
}

.dashboard-header {
  margin-bottom: 24px;
}

.header-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 24px;
  flex-wrap: wrap;
  margin-bottom: 16px;
}

.header-text {
  flex: 1;
  min-width: 0;
}

.header-cta {
  flex-shrink: 0;
}

.main-cta {
  font-family: var(--dash-font-body);
  font-weight: 600;
  background: var(--dash-primary) !important;
  border-color: var(--dash-primary) !important;
  transition: background-color 0.2s ease, box-shadow 0.2s ease;
}

.main-cta:hover {
  background: var(--dash-primary-hover) !important;
  border-color: var(--dash-primary-hover) !important;
  box-shadow: 0 6px 20px rgba(13, 92, 84, 0.25);
}

.main-cta:focus-visible {
  outline: 2px solid var(--dash-primary);
  outline-offset: 2px;
}

.cta-icon {
  margin-right: 6px;
  vertical-align: middle;
}

.greeting {
  font-family: var(--dash-font-title);
  font-size: 1.5rem;
  font-weight: 400;
  color: var(--dash-text);
  margin: 0 0 6px 0;
  letter-spacing: 0.02em;
}

.sub-greeting {
  font-size: 0.9375rem;
  color: var(--dash-muted);
  margin: 0;
  line-height: 1.5;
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
  border-color: var(--dash-primary);
  color: var(--dash-primary);
}

.quick-entry:focus-visible {
  outline: 2px solid var(--dash-primary);
  outline-offset: 2px;
}

.quick-entry-icon {
  font-size: 18px;
}

.quick-entry-more {
  display: inline-flex;
  align-items: center;
}

.quick-entry-arrow {
  font-size: 12px;
  margin-left: 4px;
  opacity: 0.8;
}

/* 核心看板卡片 */
.stats-row {
  display: flex;
  flex-wrap: wrap;
  gap: 22px;
  margin-bottom: 28px;
  width: 100%;
  justify-content: center;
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
  box-shadow: 0 2px 12px rgba(28, 25, 23, 0.04);
  transition: box-shadow 0.2s ease, transform 0.2s ease;
  cursor: default;
}

.stat-card:hover {
  box-shadow: 0 6px 24px rgba(28, 25, 23, 0.08);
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
  background: rgba(13, 92, 84, 0.1);
  color: var(--dash-primary);
}

.icon-success {
  background: rgba(13, 92, 84, 0.1);
  color: var(--dash-primary);
}

.icon-satisfied {
  background: rgba(180, 83, 9, 0.12);
  color: #b45309;
}

.dashboard-layout {
  display: flex;
  gap: 24px;
  width: 100%;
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
  box-shadow: 0 2px 12px rgba(28, 25, 23, 0.04);
  transition: box-shadow 0.2s ease, border-color 0.2s ease;
}

.chart-card:hover {
  box-shadow: 0 6px 20px rgba(28, 25, 23, 0.06);
}

.card-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 20px;
}

.card-title {
  font-family: var(--dash-font-title);
  font-size: 1.0625rem;
  font-weight: 400;
  color: var(--dash-text);
  margin: 0;
}

.card-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.card-actions-sep {
  color: var(--dash-border);
  font-size: 12px;
  user-select: none;
}

.text-btn {
  background: none;
  border: none;
  padding: 0 4px;
  font-size: 12px;
  color: var(--dash-primary);
  cursor: pointer;
  transition: color 0.2s ease;
}

.text-btn:hover {
  color: var(--dash-text);
}

.text-btn:focus-visible {
  outline: 2px solid var(--dash-primary);
  outline-offset: 2px;
  border-radius: 4px;
}

/* 学习计划筛选栏：与整体设计统一 */
.study-plan-filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 12px;
  margin-bottom: 16px;
  padding: 14px 0 0;
  border-top: 1px solid var(--dash-border);
}

.study-plan-filters .filter-search {
  width: 160px;
}

.study-plan-filters .filter-difficulty {
  width: 100px;
}

.study-plan-filters .filter-tags {
  min-width: 120px;
  max-width: 200px;
}

.study-plan-filters .filter-sort {
  width: 140px;
}

.study-plan-filters .filter-group-toggle {
  margin-left: auto;
}

/* 筛选输入框：暖色边框、聚焦主色 */
.study-plan-filters :deep(.el-input__wrapper) {
  background: var(--dash-card);
  border: 1px solid var(--dash-border);
  border-radius: 10px;
  box-shadow: none;
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

.study-plan-filters :deep(.el-input__wrapper:hover) {
  border-color: #c9c4bb;
}

.study-plan-filters :deep(.el-input__wrapper.is-focus) {
  border-color: var(--dash-primary);
  box-shadow: 0 0 0 2px rgba(13, 92, 84, 0.12);
}

.study-plan-filters :deep(.el-input__inner) {
  font-family: var(--dash-font-body);
  font-size: 0.8125rem;
  color: var(--dash-text);
}

.study-plan-filters :deep(.el-input__inner::placeholder),
.study-plan-filters :deep(.el-select .el-input__inner::placeholder) {
  color: var(--dash-muted);
}

/* 分专题单选：主色选中、无布局抖动 */
.study-plan-filters .filter-group-toggle :deep(.el-radio-button__inner) {
  font-family: var(--dash-font-body);
  font-size: 0.8125rem;
  border-color: var(--dash-border);
  background: var(--dash-card);
  color: var(--dash-text);
  transition: background-color 0.2s ease, border-color 0.2s ease, color 0.2s ease;
}

.study-plan-filters .filter-group-toggle :deep(.el-radio-button__original-radio:checked + .el-radio-button__inner) {
  background: var(--dash-primary);
  border-color: var(--dash-primary);
  color: #fff;
  box-shadow: none;
}

.study-plan-filters .filter-group-toggle :deep(.el-radio-button:first-child .el-radio-button__inner) {
  border-radius: 10px 0 0 10px;
}

.study-plan-filters .filter-group-toggle :deep(.el-radio-button:last-child .el-radio-button__inner) {
  border-radius: 0 10px 10px 0;
}

.study-plan-filters .filter-group-toggle :deep(.el-radio-button__inner:hover) {
  color: var(--dash-primary);
}

/* 学习计划专题 */
.study-plan-card {
  flex: 1;
}

.study-plan-head {
  margin-bottom: 6px;
}

.study-plan-head .card-title-row {
  margin-bottom: 4px;
}

.study-plan-desc {
  font-family: var(--dash-font-body);
  font-size: 0.75rem;
  color: var(--dash-muted);
  margin: 0;
  letter-spacing: 0.01em;
}

.study-plan-empty {
  padding: 28px 24px;
  font-family: var(--dash-font-body);
}

.study-plan-empty :deep(.el-empty__description) {
  font-size: 0.8125rem;
  color: var(--dash-muted);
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
  border-bottom: 1px solid transparent;
  transition: background-color 0.2s ease, border-color 0.2s ease;
}

.study-plan-section-header:hover {
  background: var(--dash-bg);
}

.study-plan-section.is-expanded .study-plan-section-header {
  border-bottom-color: var(--dash-border);
}

.study-plan-section-header:focus-visible {
  outline: 2px solid var(--dash-primary);
  outline-offset: -2px;
}

.section-chevron {
  font-size: 14px;
  color: var(--dash-muted);
  transition: transform 0.2s ease;
  flex-shrink: 0;
}

.study-plan-section.is-expanded .section-chevron {
  transform: rotate(90deg);
  color: var(--dash-primary);
}

.section-title {
  flex: 1;
  font-family: var(--dash-font-body);
  font-size: 0.875rem;
  font-weight: 600;
  color: var(--dash-text);
  min-width: 0;
}

.section-progress {
  font-family: var(--dash-font-body);
  font-size: 0.75rem;
  color: var(--dash-muted);
  flex-shrink: 0;
}

.study-plan-section-body {
  padding: 10px 14px 14px;
  border-top: none;
  background: var(--dash-bg);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.task-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid var(--dash-border);
  cursor: pointer;
  background: var(--dash-card);
  transition: background-color 0.2s ease, border-color 0.2s ease;
}

.task-row:hover {
  background: var(--dash-bg);
  border-color: rgba(13, 92, 84, 0.35);
}

.task-row:focus-visible {
  outline: 2px solid var(--dash-primary);
  outline-offset: 2px;
}

.task-row-index {
  width: 22px;
  font-family: var(--dash-font-body);
  font-size: 0.75rem;
  font-weight: 500;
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
  color: var(--dash-primary);
}

.task-row-status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.task-row-status.status-solved .task-row-status-dot { background: var(--dash-primary); }
.task-row-status.status-attempted .task-row-status-dot { background: #b45309; }
.task-row-status.status-submitted .task-row-status-dot { background: var(--dash-primary); }
.task-row-status.status-pending .task-row-status-dot { background: #a8a29e; }

.task-row-name {
  flex: 1;
  font-family: var(--dash-font-body);
  font-size: 0.8125rem;
  font-weight: 500;
  color: var(--dash-text);
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.task-row-difficulty {
  font-family: var(--dash-font-body);
  font-size: 0.6875rem;
  font-weight: 600;
  padding: 2px 6px;
  border-radius: 4px;
  flex-shrink: 0;
}

.task-row-difficulty.is-easy {
  background: rgba(13, 92, 84, 0.12);
  color: var(--dash-primary);
}

.task-row-difficulty.is-medium {
  background: rgba(180, 83, 9, 0.12);
  color: #b45309;
}

.task-row-difficulty.is-hard {
  background: rgba(239, 68, 68, 0.12);
  color: #b91c1c;
}

.task-row-rate {
  font-family: var(--dash-font-body);
  font-size: 0.75rem;
  color: var(--dash-muted);
  min-width: 36px;
  text-align: right;
}

/* 需要关注（待优化 + 近期异常 合并） */
.need-attention-head {
  margin-bottom: 14px;
  text-align: center;
}
.need-attention-head .card-title {
  margin-bottom: 4px;
  text-align: center;
}
.need-attention-head .need-attention-desc {
  text-align: center;
}

.need-attention-desc {
  font-family: var(--dash-font-body);
  font-size: 0.75rem;
  color: var(--dash-muted);
  margin: 0;
  letter-spacing: 0.01em;
}

.need-attention-block {
  margin-top: 18px;
}

.need-attention-block:first-of-type {
  margin-top: 0;
}

.need-attention-subtitle {
  font-family: var(--dash-font-body);
  font-size: 0.6875rem;
  font-weight: 600;
  color: var(--dash-muted);
  margin: 0 0 8px 0;
  letter-spacing: 0.04em;
  text-transform: uppercase;
}

.view-all-link {
  display: inline-block;
  margin-top: 12px;
  font-family: var(--dash-font-body);
  font-size: 0.8125rem;
  font-weight: 500;
  color: var(--dash-primary);
  text-decoration: none;
  cursor: pointer;
  transition: color 0.2s ease, text-decoration-color 0.2s ease;
}

.view-all-link:hover {
  color: var(--dash-primary-hover);
  text-decoration: underline;
}

.view-all-link:focus-visible {
  outline: 2px solid var(--dash-primary);
  outline-offset: 2px;
  border-radius: 4px;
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
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid var(--dash-border);
  cursor: pointer;
  background: var(--dash-card);
  transition: background-color 0.2s ease, border-color 0.2s ease;
}

.need-optimize-item:hover {
  background: var(--dash-bg);
  border-color: rgba(13, 92, 84, 0.35);
}

.need-optimize-item:focus-visible {
  outline: 2px solid var(--dash-primary);
  outline-offset: 2px;
}

.need-optimize-name {
  font-family: var(--dash-font-body);
  font-size: 0.8125rem;
  font-weight: 500;
  color: var(--dash-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.need-optimize-rate {
  font-family: var(--dash-font-body);
  font-size: 0.75rem;
  font-weight: 600;
  color: #b91c1c;
  flex-shrink: 0;
  margin-left: 8px;
}

/* 需要关注 · 近期异常列表 */
.recent-snapshot {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.need-attention-card .recent-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid var(--dash-border);
  cursor: pointer;
  background: var(--dash-card);
  transition: background-color 0.2s ease, border-color 0.2s ease;
}

.need-attention-card .recent-item:hover {
  background: var(--dash-bg);
  border-color: rgba(13, 92, 84, 0.35);
}

.need-attention-card .recent-item:focus-visible {
  outline: 2px solid var(--dash-primary);
  outline-offset: 2px;
}

.need-attention-card .recent-item-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.need-attention-card .recent-task-name {
  font-family: var(--dash-font-body);
  font-size: 0.8125rem;
  font-weight: 500;
  color: var(--dash-text);
}

.need-attention-card .recent-time {
  font-size: 0.6875rem;
  color: var(--dash-muted);
}

.need-attention-card .recent-status-text {
  font-size: 0.6875rem;
  color: var(--dash-muted);
}

.card-desc {
  font-size: 0.75rem;
  color: var(--dash-muted);
  margin: -8px 0 12px 0;
}

/* 最近执行（底部） */
.recent-runs-section {
  margin-top: 28px;
  width: 100%;
}
.recent-runs-head {
  margin-bottom: 14px;
  text-align: center;
}
.recent-runs-head .card-title {
  margin-bottom: 4px;
  text-align: center;
}

.recent-runs-desc {
  font-family: var(--dash-font-body);
  font-size: 0.75rem;
  color: var(--dash-muted);
  margin: 0;
  letter-spacing: 0.01em;
}

.recent-runs-empty {
  font-family: var(--dash-font-body);
  font-size: 0.8125rem;
  color: var(--dash-muted);
  margin: 0;
}

.recent-runs-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.recent-run-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid var(--dash-border);
  cursor: pointer;
  background: var(--dash-card);
  transition: background-color 0.2s ease, border-color 0.2s ease;
}

.recent-run-item:hover {
  background: var(--dash-bg);
  border-color: rgba(13, 92, 84, 0.35);
}

.recent-run-item:focus-visible {
  outline: 2px solid var(--dash-primary);
  outline-offset: 2px;
}

.recent-run-dot {
  flex-shrink: 0;
  margin-top: 2px;
}

.recent-run-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.recent-run-task {
  font-family: var(--dash-font-body);
  font-size: 0.8125rem;
  font-weight: 500;
  color: var(--dash-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.recent-run-meta {
  font-family: var(--dash-font-body);
  font-size: 0.75rem;
  color: var(--dash-muted);
}

.recent-runs-link {
  display: inline-block;
  margin-top: 14px;
  font-family: var(--dash-font-body);
  font-size: 0.8125rem;
  font-weight: 500;
  color: var(--dash-primary);
  text-decoration: none;
  cursor: pointer;
  transition: color 0.2s ease, text-decoration-color 0.2s ease;
}

.recent-runs-link:hover {
  color: var(--dash-primary-hover);
  text-decoration: underline;
}

.recent-runs-link:focus-visible {
  outline: 2px solid var(--dash-primary);
  outline-offset: 2px;
  border-radius: 4px;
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
.dot--ongoing { background: #b45309; }
.dot--completed { background: var(--dash-primary); }

/* 题目完成总览 + 按难度统计（右侧栏内） */
.progress-overview-card .card-title {
  margin-bottom: 14px;
  text-align: center;
}
.progress-overview-inner {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 20px;
  flex-wrap: wrap;
}
.progress-overview-left {
  flex-shrink: 0;
  display: flex;
  justify-content: center;
}
.progress-ring-wrap {
  position: relative;
  width: 120px;
  height: 120px;
}
.progress-ring {
  width: 100%;
  height: 100%;
  transform: rotate(-90deg);
}
.progress-ring-bg {
  stroke: var(--dash-bg);
}
.progress-ring-fill {
  stroke: var(--dash-primary);
  transition: stroke-dasharray 0.3s ease;
}
.progress-ring-center {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
}
.progress-ring-main {
  font-family: var(--dash-font-body);
  font-size: 1rem;
  font-weight: 600;
  color: var(--dash-text);
}
.progress-ring-label {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 0.75rem;
  color: var(--dash-muted);
}
.progress-ring-icon {
  font-size: 0.875rem;
  color: var(--dash-primary);
}
.progress-ring-sub {
  font-size: 0.6875rem;
  color: var(--dash-muted);
}
.progress-overview-right {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 140px;
  align-items: stretch;
}
.difficulty-stat-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 14px;
  border-radius: 8px;
  background: var(--dash-bg);
  border: 1px solid var(--dash-border);
}
.difficulty-stat-card.is-easy .difficulty-stat-label { color: #0d9488; }
.difficulty-stat-card.is-medium .difficulty-stat-label { color: #b45309; }
.difficulty-stat-card.is-hard .difficulty-stat-label { color: #dc2626; }
.difficulty-stat-label {
  font-size: 0.8125rem;
  font-weight: 500;
}
.difficulty-stat-value {
  font-size: 0.8125rem;
  color: var(--dash-text);
}

.radar-card .card-title {
  text-align: center;
  margin-bottom: 12px;
}
.radar-wrapper {
  height: 250px;
  display: flex;
  justify-content: center;
  align-items: center;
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
  outline: 2px solid var(--dash-primary);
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
  .dashboard-container {
    padding: 16px;
  }
  .header-top {
    flex-direction: column;
    align-items: stretch;
  }
  .header-cta .main-cta {
    width: 100%;
  }
  .stats-row {
    flex-direction: column;
  }
  .quick-entries {
    flex-direction: row;
    flex-wrap: wrap;
  }
  .card-title-row {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
