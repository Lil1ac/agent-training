<!--
  实训工作台：学习概览和完整任务目录共用 /learning/overview。
-->
<template>
  <div class="dashboard-page" aria-label="实训工作台">
    <header class="dashboard-header">
      <h2>学习概览</h2>
      <nav class="quick-entries" aria-label="学习数据">
        <router-link aria-label="执行记录" :to="{ name: 'learning-execution-trace' }"><el-icon><DataLine /></el-icon>执行记录</router-link>
        <router-link aria-label="我的统计" :to="{ name: 'learning-my-statistics' }"><el-icon><DataBoard /></el-icon>我的统计</router-link>
        <el-dropdown v-if="isTeacher" trigger="click" @command="handleQuickCommand">
          <button type="button" class="quick-more" aria-label="更多入口"><el-icon><MoreFilled /></el-icon></button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="workspace-statistics">执行统计</el-dropdown-item>
              <el-dropdown-item command="workspace-task-manage">任务配置</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </nav>
    </header>
    <div class="learning-overview">
      <section v-if="featuredTask" class="learning-focus">
        <div class="focus-copy">
          <div class="focus-context">{{ resumeTask ? '进行中的演练' : '实训任务' }}</div>
          <h3 class="task-title-summary" :title="featuredTask.name">{{ featuredTask.name }}</h3>
          <div v-if="resumeTask && featuredSteps?.totalSteps" class="focus-progress">
            <span class="focus-track" aria-hidden="true"><span :style="{ width: featuredTask.progress + '%' }" /></span>
            已完成 {{ Math.min(featuredSteps.currentStepIndex, featuredSteps.totalSteps) }} / {{ featuredSteps.totalSteps }} 步
          </div>
          <div v-else class="focus-progress">{{ [featuredTask.taskType, getDifficultyLabel(featuredTask.difficulty)].filter(Boolean).join(' / ') }}</div>
        </div>
        <router-link class="focus-link" :to="resumeTask && !featuredTask.practiceCode
          ? { name: 'learning-training-standard', params: { taskId: featuredTask.id } }
          : studentTaskRoute(featuredTask)">
          {{ resumeTask ? '继续演练' : '查看任务' }} <el-icon aria-hidden="true"><Right /></el-icon>
        </router-link>
      </section>
      <section class="learning-summary" aria-label="学习概览">
        <dl class="learning-metrics">
          <div>
            <dt>今日运行</dt>
            <dd>{{ dashboardStats?.todayCount ?? '—' }}</dd>
          </div>
          <div>
            <dt>运行成功率</dt>
            <dd>{{ successRateText }}</dd>
          </div>
        </dl>
        <div v-if="levelTasks.length && stepProgressByTaskId" class="summary-progress">
          <div>已完成演练步骤的任务 <span><b>{{ completedTasks }}</b> / {{ levelTasks.length }}</span></div>
          <div class="summary-track" aria-hidden="true"><span :style="{ width: 100 * completedTasks / levelTasks.length + '%' }" /></div>
        </div>
      </section>
    </div>
    <section class="study-plan-card" aria-label="任务目录">
      <header class="card-title-row">
        <div class="catalog-title">
          <h2>任务目录</h2><span aria-live="polite">{{ filteredLevelTasks.length }} 项</span>
          <button v-if="studyPlanSearch || studyPlanDifficulty || studyPlanTags.length" type="button"
            class="text-btn reset-btn" @click="resetFilters">清空筛选</button>
        </div>
        <button v-if="topicsWithTasksFiltered.length" type="button" class="text-btn"
          @click="allExpanded ? collapseAllTopics() : expandAllTopics()">
          <el-icon><component :is="allExpanded ? DArrowLeft : DArrowRight" /></el-icon>{{ allExpanded ? '全部折叠' : '全部展开' }}
        </button>
      </header>
      <div v-if="levelTasks.length && loadFailed" class="catalog-retry" role="status">
        <span>部分学习数据暂时无法加载</span>
        <el-button link type="primary" :disabled="loading" @click="fetchData">重新加载</el-button>
      </div>
      <div v-if="levelTasks.length" class="study-plan-filters">
        <el-input v-model="studyPlanSearch" placeholder="搜索任务名或题号" aria-label="搜索任务名或题号" clearable class="filter-search" :prefix-icon="Search" />
        <el-select v-model="studyPlanDifficulty" placeholder="难度" aria-label="按难度筛选" clearable class="filter-difficulty">
          <el-option v-for="opt in DIFFICULTY_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
        </el-select>
        <el-select v-model="studyPlanTags" placeholder="标签" aria-label="按标签筛选" multiple collapse-tags collapse-tags-tooltip clearable class="filter-tags">
          <el-option v-for="opt in TAG_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
        </el-select>
        <el-select v-model="studyPlanSort" aria-label="任务排序" class="filter-sort">
          <el-option v-for="opt in studyPlanSortOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
        </el-select>
        <div class="filter-group-toggle" role="group" aria-label="任务分组">
          <button type="button" :aria-pressed="studyPlanGroupByTopic" @click="studyPlanGroupByTopic = true"><el-icon><FolderOpened /></el-icon>分专题</button>
          <button type="button" :aria-pressed="!studyPlanGroupByTopic" @click="studyPlanGroupByTopic = false"><el-icon><List /></el-icon>不分专题</button>
        </div>
      </div>
      <el-skeleton v-if="loading && !levelTasks.length" :rows="3" animated class="study-plan-empty" />
      <el-empty v-else-if="loadFailed && !levelTasks.length" description="暂时无法加载任务目录" :image-size="60">
        <el-button @click="fetchData">重新加载</el-button>
      </el-empty>
      <el-empty v-else-if="levelTasks.length === 0" description="暂无实训任务" :image-size="60" class="study-plan-empty" />
      <el-empty v-else-if="topicsWithTasksFiltered.length === 0" description="没有匹配的任务" :image-size="50" class="study-plan-empty" />
      <template v-else>
        <div
          v-for="topic in topicsWithTasksFiltered"
          :key="topic.id"
          class="study-plan-section"
          :class="{ 'is-expanded': expandedTopicIds.includes(topic.id) }"
        >
          <button type="button" class="study-plan-section-header"
            :aria-expanded="expandedTopicIds.includes(topic.id)"
            :aria-label="stepProgressByTaskId ? `${topic.title}，${topic.completedCount}/${topic.tasks.length} 项任务已完成演练步骤` : topic.title"
            @click="toggleTopic(topic.id)"
          >
            <el-icon class="section-chevron"><ArrowRight /></el-icon>
            <span class="section-title">{{ topic.title }}</span>
            <span v-if="stepProgressByTaskId" class="section-progress">步骤完成 {{ topic.completedCount }} / {{ topic.tasks.length }}</span>
          </button>
          <div v-show="expandedTopicIds.includes(topic.id)" class="study-plan-section-body">
            <router-link v-for="row in topic.tasks" :key="row.task.id" class="task-row"
              :to="studentTaskRoute(row.task)"
              :aria-label="`${row.task.name}，${row.difficultyLabel}，${row.statusLabel}`"
              @keydown.space.prevent="router.push(studentTaskRoute(row.task))"
            >
              <span class="task-row-status" :class="row.statusClass" :title="row.statusLabel">
                <el-icon v-if="row.progress === 100"><CircleCheckFilled /></el-icon>
                <span v-else class="task-row-status-dot" />
                {{ row.statusLabel }}
              </span>
              <span class="task-row-main">
                <span class="task-row-name task-title-summary" :title="row.task.name">{{ row.task.name }}</span>
                <span v-if="row.task.practiceCode || getTaskTags(row.task).length" class="task-row-tags" aria-label="任务标签">
                  <span v-if="row.task.practiceCode" class="task-code">{{ row.task.practiceCode }}</span>
                  <span v-for="tag in getTaskTags(row.task)" :key="tag" class="task-row-tag">{{ tag }}</span>
                </span>
              </span>
              <span class="task-row-difficulty" :class="`is-${row.difficultyClass}`">{{ row.difficultyLabel }}</span>
              <span class="task-row-rate">{{ row.runSuccessRateText }}</span>
              <el-icon class="row-arrow" aria-hidden="true"><ArrowRight /></el-icon>
            </router-link>
          </div>
        </div>
      </template>
    </section>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, computed, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  Right, DataLine, DataBoard, CircleCheckFilled, ArrowRight, MoreFilled,
  Search, FolderOpened, List, DArrowLeft, DArrowRight
} from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import executionTraceApi from '@/api/executionTraceApi'
import labApi from '@/api/labApi'
import type { DashboardStatsResponse } from '@/api/executionTraceApi'
import useAuth from '@/composables/useAuth'
import { studentTaskRoute } from '@/utils/studentNavigation'
import type { Task, ExecutionTrace } from '@/api/types'
import {
  getTopicsByTaskType,
  taskBelongsToTaskType,
  getDifficultyLabel,
  getDifficultyClass,
  taskHasTag,
  TAG_OPTIONS,
  DIFFICULTY_OPTIONS
} from '@/constants/studyPlan'

const { user } = useAuth()
const router = useRouter()

const isTeacher = computed(() => {
  const r = (user.value?.role || '').toString().toLowerCase()
  return r === 'teacher' || r === 'admin'
})

const loading = ref(true)
const loadFailed = ref(false)
const tasks = ref<Task[]>([])
const dashboardStats = ref<DashboardStatsResponse | null>(null)
const recentTracesFull = ref<ExecutionTrace[]>([])
// null 表示尚未取得该组数据，空对象表示已查询、当前没有记录。
const statsByTaskId = ref<Record<string, DashboardStatsResponse> | null>(null)
const stepProgressByTaskId = ref<Awaited<ReturnType<typeof labApi.getViewBatch>> | null>(null)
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

function resetFilters() {
  studyPlanSearch.value = ''
  studyPlanTags.value = []
  studyPlanDifficulty.value = ''
}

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

// 关卡任务：顺序由后端 sortOrder 保证，完成度来自标准演练的步骤进展，状态来自 stepProgress.status
const levelTasks = computed((): LevelTask[] => {
  const stepProgress = stepProgressByTaskId.value
  return tasks.value.map(t => {
    const step = stepProgress?.[t.id]
    let progress = 0
    if (step && !step.protocolOutdated && step.totalSteps > 0) {
      const completed = Math.min(step.currentStepIndex, step.totalSteps)
      progress = Math.round((completed / step.totalSteps) * 100)
    }
    const taskStatus = step?.protocolOutdated ? 'PROTOCOL_OUTDATED' : step?.status ?? 'pending'
    return {
      ...t,
      progress,
      status: taskStatus,
      isCompleted: progress === 100
    }
  })
})

// 仅已开始且版本兼容的标准演练可直接续练，优先显示最近运行过的任务。
const resumeTask = computed(() => {
  const inProgress = levelTasks.value.filter(task => task.status === 'IN_PROGRESS')
  const recent = recentTracesFull.value.find(trace => inProgress.some(task => task.id === trace.taskId))
  return inProgress.find(task => task.id === recent?.taskId) ?? inProgress[0]
})
// 完成演练步骤与提交判题分开统计。筛选目录不应改变学习概览。
const completedTasks = computed(() => levelTasks.value.filter(task => task.isCompleted).length)
const featuredTask = computed(() => resumeTask.value ?? levelTasks.value[0])
const featuredSteps = computed(() => featuredTask.value && stepProgressByTaskId.value?.[featuredTask.value.id])

/** 运行成功率来自学生自己的执行记录；交卷判分由标准演练展示。 */
function buildTaskRow(task: LevelTask) {
  const stats = statsByTaskId.value?.[task.id]
  const succeeded = stats?.succeededCount ?? 0
  const total = succeeded + (stats?.failedCount ?? 0) + (stats?.stoppedCount ?? 0)
  const runSuccessRateText = !statsByTaskId.value ? '—'
    : total ? `运行成功率 ${Math.round(100 * succeeded / total)}%` : '暂无运行记录'
  const difficultyLabel = getDifficultyLabel(task.difficulty)
  const difficultyClass = getDifficultyClass(task.difficulty)
  const progress = task.progress ?? 0
  const backendStatus = task.status ?? ''
  let statusLabel = '未开始'
  let statusClass = 'status-pending'
  if (!stepProgressByTaskId.value) {
    statusLabel = loading.value ? '加载中' : '进度未知'
  } else if (backendStatus === 'PROTOCOL_OUTDATED') {
    statusLabel = '步骤已更新'
    statusClass = 'status-attempted'
  } else if (backendStatus === 'SUBMITTED') {
    statusLabel = '已提交'
    statusClass = 'status-submitted'
  } else if (backendStatus === 'IN_PROGRESS') {
    statusLabel = '进行中'
    statusClass = 'status-attempted'
  } else if (progress === 100) {
    statusLabel = '演练步骤已完成'
    statusClass = 'status-solved'
  } else if (progress > 0) {
    statusLabel = '尝试中'
    statusClass = 'status-attempted'
  }
  return {
    task,
    progress,
    difficultyLabel,
    difficultyClass,
    runSuccessRateText,
    statusLabel,
    statusClass
  }
}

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
    list = list.filter(t => t.name?.toLowerCase().includes(kw) || t.practiceCode?.toLowerCase().includes(kw))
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

function getTaskTags(task: Task): string[] {
  return Array.isArray(task.tags) ? task.tags.filter(Boolean).slice(0, 3) : []
}

function handleQuickCommand(command: string) {
  if (command === 'workspace-statistics') router.push({ name: 'workspace-statistics' })
  else if (command === 'workspace-task-manage') router.push({ name: 'workspace-task-manage' })
}

const allExpanded = computed(() => topicsWithTasksFiltered.value.every(topic => expandedTopicIds.value.includes(topic.id)))

async function fetchData() {
  loading.value = true
  loadFailed.value = false
  try {
    const tasksRes = await taskApi.getAllTasks()
    tasks.value = tasksRes || []

    const userId = currentUserId.value
    if (!userId) {
      dashboardStats.value = null
      recentTracesFull.value = []
      statsByTaskId.value = null
      stepProgressByTaskId.value = null
      return
    }

    // 进度由 Lab 提供，单独的统计或历史请求失败时仍可继续演练。
    const taskIds = tasks.value.map(task => task.id)
    const [stats, history, byTask, progress] = await Promise.allSettled([
      executionTraceApi.getDashboardStats({ userId }),
      executionTraceApi.getExecutionTraceList({ userId, page: 1, size: 30 }),
      taskIds.length ? executionTraceApi.getDashboardStatsBatch({ userId, taskIds }) : {},
      taskIds.length ? labApi.getViewBatch(userId, taskIds) : {}
    ])
    dashboardStats.value = stats.status === 'fulfilled' ? stats.value : null
    recentTracesFull.value = history.status === 'fulfilled' ? history.value?.items ?? [] : []
    statsByTaskId.value = byTask.status === 'fulfilled' ? byTask.value : null
    stepProgressByTaskId.value = progress.status === 'fulfilled' ? progress.value : null
    loadFailed.value = [stats, history, byTask, progress].some(result => result.status === 'rejected')
  } catch (error) {
    loadFailed.value = true
    console.error('获取任务目录失败', error)
  } finally {
    loading.value = false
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
.dashboard-page { max-width: 1360px; margin-inline: auto; padding-bottom: 24px; color: var(--student-text); }
.dashboard-header, .quick-entries, .quick-entries a, .card-title-row, .catalog-title,
.focus-context, .focus-progress, .text-btn, .learning-metrics dt { display: flex; align-items: center; }
.dashboard-header, .card-title-row { justify-content: space-between; gap: 12px; flex-wrap: wrap; }
.dashboard-header { margin-bottom: 12px; }
.dashboard-header h2, .learning-focus h3, .catalog-title h2 { margin: 0; overflow-wrap: anywhere; }
.dashboard-header h2 { font-size: 18px; line-height: 1.4; font-weight: 680; }
.quick-entries { gap: 4px; }
.quick-entries a, .quick-more, .text-btn {
  gap: 7px;
  padding: 8px 10px;
  background: transparent;
  border: 0;
  border-radius: var(--el-border-radius-base);
  color: var(--portal-secondary);
  font: 500 13px/1.4 var(--font-body);
  text-decoration: none;
  cursor: pointer;
}
.quick-entries .el-icon { font-size: 16px; }
.quick-more { display: grid; place-items: center; }
.learning-overview {
  display: grid;
  grid-template-columns: minmax(0, 1.7fr) minmax(315px, 1fr);
  padding: 20px 0;
  margin-bottom: var(--portal-gap);
}
.catalog-retry {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
  padding: 8px 16px;
  margin: 0 16px 12px;
  background: var(--student-shell-bg);
  color: var(--student-muted);
  border-radius: var(--el-border-radius-base);
  font-size: 13px;
}
.learning-focus {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-width: 0;
  padding: 0 clamp(18px, 2vw, 26px);
  border-right: 1px solid var(--student-border);
}
.focus-copy { min-width: 0; }
.focus-context { color: var(--student-accent); font-size: 13px; font-weight: 600; }
.learning-focus h3 { font-size: clamp(18px, 1.5vw, 22px); line-height: 1.4; margin: 5px 0 8px; }
.focus-progress { gap: 10px; color: var(--student-muted); font-size: 13px; flex-wrap: wrap; }
.focus-track, .summary-track { display: block; height: 5px; border-radius: 5px; overflow: hidden; background: var(--student-hover); }
.focus-track { width: min(9vw, 124px); }
.focus-track span, .summary-track span { display: block; height: 100%; background: var(--student-accent); border-radius: inherit; }
.focus-link {
  display: inline-flex;
  align-items: center;
  flex: none;
  gap: 8px;
  padding: 9px 12px 9px 14px;
  font-size: 14px;
  font-weight: 600;
  border-radius: var(--el-border-radius-base);
  color: var(--workbench-on-accent);
  background: var(--student-accent);
  text-decoration: none;
}
.learning-overview, .study-plan-card {
  border-radius: var(--portal-radius);
  border: 1px solid var(--student-border);
  background: var(--student-surface);
}
.learning-summary { display: grid; align-content: center; padding-inline: clamp(18px, 2vw, 26px); gap: 12px; }
.learning-summary:only-child { grid-column: 1 / -1; }
.learning-metrics { display: grid; grid-template-columns: 1fr 1fr; margin: 0; }
.learning-metrics dt, .summary-progress, .catalog-title span { font-size: 13px; color: var(--student-muted); }
.learning-metrics dd { margin: 3px 0 0; font: 650 clamp(21px, 1.85vw, 27px)/1.2 var(--font-display); font-variant-numeric: tabular-nums; }
.summary-progress > div:first-child { display: flex; align-items: baseline; justify-content: space-between; gap: 10px; }
.summary-progress b { color: var(--student-text); font-size: 16px; }
.summary-track { margin-top: 6px; }
.card-title-row { padding: 18px 23px 12px; }
.catalog-title { gap: 12px; flex-wrap: wrap; }
.catalog-title h2 { font-size: 17px; }
.reset-btn { color: var(--student-accent); }
.text-btn { border: 0; background: transparent; padding-inline: 4px; }
.text-btn .el-icon { transform: rotate(90deg); }
.study-plan-filters { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; padding: 0 23px 18px; }
.study-plan-filters :deep(:is(.el-input__wrapper, .el-select__wrapper)) { min-height: 36px; }
.filter-search { flex: 1 1 160px; max-width: 360px; }
.filter-difficulty { width: 100px; }
.filter-tags { width: 112px; }
.filter-sort { width: 144px; }
.filter-group-toggle { margin-left: auto; display: flex; padding: 3px; background: var(--student-hover); border-radius: 10px; }
.filter-group-toggle button {
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 5px;
  padding: 0 10px;
  min-height: 30px;
  background: transparent;
  border: none;
  border-radius: 7px;
  color: var(--student-muted);
  font: 500 13px var(--font-body);
  cursor: pointer;
}
.filter-group-toggle [aria-pressed="true"] { background: var(--student-surface); color: var(--student-accent); box-shadow: var(--workbench-control-shadow); font-weight: 600; }
.study-plan-empty { padding: 26px; }
.study-plan-section-header {
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 46px;
  width: 100%;
  padding: 8px 23px;
  border: 0;
  border-top: 1px solid var(--portal-line);
  border-bottom: 1px solid var(--portal-line);
  background: color-mix(in srgb, var(--student-shell-bg) 70%, var(--student-surface));
  color: var(--student-text);
  font: inherit;
  text-align: start;
  cursor: pointer;
}
.study-plan-section:last-child:not(.is-expanded) .study-plan-section-header { border-radius: 0 0 var(--portal-radius) var(--portal-radius); }
.section-chevron, .row-arrow { color: var(--student-muted); font-size: 14px; flex: none; }
.section-chevron { transition: transform 150ms ease; }
.is-expanded .section-chevron { transform: rotate(90deg); }
.section-title { font-size: 15px; font-weight: 650; overflow-wrap: anywhere; }
.section-progress { margin-left: auto; flex: none; font-size: 12px; color: var(--student-muted); font-variant-numeric: tabular-nums; }
.study-plan-section-body { padding-inline: 14px; }
.task-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(108px, .28fr) 64px minmax(108px, .26fr) 16px;
  grid-template-areas: "task status difficulty rate arrow";
  align-items: center;
  gap: 14px;
  padding: 12px 10px 12px 33px;
  font-size: 14px;
  text-decoration: none;
  color: var(--student-text);
}
.task-row + .task-row { border-top: 1px solid var(--portal-line); }
.task-row-main { grid-area: task; display: grid; gap: 5px; min-width: 0; overflow-wrap: anywhere; }
.task-row-name { font-size: 15px; font-weight: 600; }
.task-row-tags { display: flex; flex-wrap: wrap; align-items: baseline; gap: 4px 10px; font-size: 12px; color: var(--student-muted); }
.task-code { font-family: var(--font-mono); color: var(--student-accent); }
.task-row-status { grid-area: status; display: inline-flex; align-items: center; gap: 6px; color: var(--student-muted); font-size: 13px; }
.task-row-status-dot { width: 6px; height: 6px; border-radius: 50%; background: currentColor; flex: none; }
.status-solved, .status-submitted { color: var(--status-success-color); }
.status-attempted { color: var(--student-accent); }
.task-row-difficulty { grid-area: difficulty; justify-self: start; font-size: 13px; }
.is-easy { color: var(--status-success-color); }
.is-medium { color: var(--student-warning); }
.is-hard { color: var(--status-fail-color); }
.task-row-rate { grid-area: rate; text-align: end; font-size: 13px; color: var(--student-muted); font-variant-numeric: tabular-nums; }
.row-arrow { grid-area: arrow; }

@media (hover: hover) {
  .quick-entries a:hover, .quick-more:hover, .text-btn:hover, .task-row:hover, .study-plan-section-header:hover { color: var(--student-accent); background: var(--student-hover); }
  .focus-link:hover { background: var(--student-accent-hover); }
}
@media (max-width: 1140px) {
  .learning-overview { grid-template-columns: minmax(0, 1.45fr) minmax(280px, 1fr); }
  .focus-track { width: 68px; }
  .filter-search { flex-basis: 100%; max-width: none; }
  .task-row { grid-template-columns: minmax(0,1fr) 105px 48px 108px 14px; gap: 10px; }
}
@media (max-width: 760px) {
  .learning-overview { grid-template-columns: minmax(0, 1fr); padding-block: 16px; }
  .learning-focus { padding: 0 0 16px; margin: 0 16px 14px; border-right: 0; border-bottom: 1px solid var(--student-border); }
  .learning-summary { padding-inline: 16px; gap: 12px; }
  .learning-metrics > div { display: flex; flex-wrap: wrap; align-items: baseline; gap: 4px 8px; }
  .learning-metrics > div + div { justify-content: end; }
  .learning-metrics dd { margin: 0; font-size: 18px; }
  .card-title-row, .study-plan-filters { padding-inline: 14px; }
  .study-plan-filters { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr) minmax(108px, 1.3fr); gap: 8px; }
  .study-plan-filters > * { width: 100%; min-width: 0; box-sizing: border-box; }
  .filter-search, .filter-group-toggle { grid-column: 1 / -1; }
  .filter-group-toggle button { flex: 1; }
  .study-plan-section-body { padding-inline: 8px; }
  .study-plan-section-header { padding: 8px 14px; }
  .task-row { grid-template-columns: minmax(0, 1fr) auto 12px; grid-template-areas: "task status arrow" "rate difficulty ."; gap: 6px 10px; padding: 13px 6px; }
  .task-row-name { font-size: 14px; }
  .task-row-rate { text-align: start; font-size: 12px; }
  .task-row-status { font-size: 12px; max-width: 84px; }
}
@media (max-width: 560px) {
  .quick-entries a { padding: 7px 4px; }
  .quick-entries a .el-icon { display: none; }
  .focus-link { font-size: 13px; padding: 9px 12px; }
  .focus-link .el-icon { display: none; }
  .section-progress { font-size: 12px; }
  .focus-track { display: none; }
}
</style>
