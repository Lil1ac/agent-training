<!--
  实训首页：核心看板、学习计划专题折叠、任务行。
  路由：/learning/dashboard。
-->
<template>
  <div class="dashboard-page" aria-label="实训首页">
    <header class="dashboard-header">
      <h1>{{ user?.username ? user.username + '，你好' : '我的实训' }}</h1>
      <nav class="quick-entries" aria-label="学习数据">
        <router-link :to="{ name: 'learning-execution-trace' }"><el-icon><DataLine /></el-icon>执行记录</router-link>
        <router-link :to="{ name: 'learning-my-statistics' }"><el-icon><DataBoard /></el-icon>我的统计</router-link>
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
        <div class="focus-context">
          <el-icon><Compass /></el-icon>
          {{ resumeTask ? '进行中的演练' : '实训任务' }}
        </div>
        <h2>{{ featuredTask.name }}</h2>
        <div class="focus-bottom">
          <span v-if="resumeTask && featuredSteps?.totalSteps">
            已完成 {{ Math.min(featuredSteps.currentStepIndex, featuredSteps.totalSteps) }} / {{ featuredSteps.totalSteps }} 步
          </span>
          <span v-else>{{ featuredTask.taskType }} · {{ getDifficultyLabel(featuredTask.difficulty) }}</span>
          <router-link class="focus-link" :to="{ name: resumeTask ? 'learning-training-standard' : 'learning-training-mode', params: { taskId: featuredTask.id } }">
            {{ resumeTask ? '继续演练' : '查看任务' }} <el-icon aria-hidden="true"><Right /></el-icon>
          </router-link>
        </div>
      </section>
      <dl class="learning-metrics">
        <div><dt>今日运行</dt><dd>{{ dashboardStats?.todayCount ?? '—' }}</dd></div>
        <div><dt>运行成功率</dt><dd>{{ successRateText }}</dd></div>
      </dl>
    </div>
    <section class="study-plan-card" aria-label="任务目录">
      <header class="card-title-row">
        <div class="catalog-title"><h2>任务目录</h2><span>{{ filteredLevelTasks.length }} 项任务</span></div>
        <div v-if="topicsWithTasksFiltered.length" class="card-actions">
          <button type="button" class="text-btn" @click="expandAllTopics">全部展开</button>
          <button type="button" class="text-btn" @click="collapseAllTopics">全部折叠</button>
        </div>
      </header>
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
            <el-skeleton v-if="loading && !levelTasks.length" :rows="3" animated class="study-plan-empty" />
            <el-empty v-else-if="levelTasks.length === 0" description="暂无实训任务" :image-size="60" class="study-plan-empty" />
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
                  :aria-label="`${topic.title}，${topic.completedCount}/${topic.tasks.length} 项任务已完成演练步骤`"
                  @click="toggleTopic(topic.id)"
                  @keydown.enter.prevent="toggleTopic(topic.id)"
                  @keydown.space.prevent="toggleTopic(topic.id)"
                >
                  <el-icon class="section-chevron"><ArrowRight /></el-icon>
                  <span class="section-title">{{ topic.title }}</span>
                  <span class="section-progress">{{ topic.completedCount }}/{{ topic.tasks.length }} 项已完成演练步骤</span>
                </div>
                <div v-show="expandedTopicIds.includes(topic.id)" class="study-plan-section-body">
                  <div
                    v-for="row in topic.tasks"
                    :key="row.task.id"
                    class="task-row"
                    tabindex="0"
                    role="button"
                    :aria-label="`${row.task.name}，${row.difficultyLabel}，${row.statusLabel}`"
                    @click="enterTraining(row.task)"
                    @keydown.enter.prevent="enterTraining(row.task)"
                    @keydown.space.prevent="enterTraining(row.task)"
                  >
                    <span class="task-row-symbol" aria-hidden="true"><el-icon><Connection /></el-icon></span>
                    <span class="task-row-status" :class="row.statusClass" :title="row.statusLabel">
                      <el-icon v-if="row.progress === 100"><CircleCheckFilled /></el-icon>
                      <span v-else class="task-row-status-dot" />
                      {{ row.statusLabel }}
                    </span>
                    <span class="task-row-main">
                      <span class="task-row-name" :title="row.task.name">{{ row.task.name }}</span>
                      <span v-if="getTaskTags(row.task).length > 0" class="task-row-tags" aria-label="任务标签">
                        <span v-for="tag in getTaskTags(row.task)" :key="tag" class="task-row-tag">{{ tag }}</span>
                      </span>
                    </span>
                    <span class="task-row-difficulty" :class="`is-${row.difficultyClass}`">{{ row.difficultyLabel }}</span>
                    <span class="task-row-rate">{{ row.runSuccessRateText }}</span>
                    <el-icon class="row-arrow" aria-hidden="true"><ArrowRight /></el-icon>
                  </div>
                </div>
              </div>
            </template>
    </section>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, computed, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Compass, Connection, Right, DataLine, DataBoard, CircleCheckFilled, ArrowRight, MoreFilled, Search } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import executionTraceApi from '@/api/executionTraceApi'
import labApi from '@/api/labApi'
import type { DashboardStatsResponse } from '@/api/executionTraceApi'
import useAuth from '@/composables/useAuth'
import type { Task, ExecutionTrace } from '@/api/types'
import { ElMessage } from 'element-plus'
import {
  getTopicsByTaskType,
  taskBelongsToTaskType,
  getDifficultyLabel,
  getDifficultyClass,
  taskHasTag,
  TAG_OPTIONS,
  DIFFICULTY_OPTIONS
} from '@/constants/studyPlan'

// echarts 暂时隐藏（五维雷达）
// import { use } from 'echarts/core'
// import { CanvasRenderer } from 'echarts/renderers'
// import { TooltipComponent, LegendComponent, GridComponent } from 'echarts/components'
// import VChart from 'vue-echarts'
// use([CanvasRenderer, TooltipComponent, LegendComponent, GridComponent])

const { user } = useAuth()
const router = useRouter()

const isTeacher = computed(() => {
  const r = (user.value?.role || '').toString().toLowerCase()
  return r === 'teacher' || r === 'admin'
})

const loading = ref(true)
const tasks = ref<Task[]>([])
const dashboardStats = ref<DashboardStatsResponse | null>(null)
const recentTracesFull = ref<ExecutionTrace[]>([]) // 用于 lastRunByTaskId 与 radar
const taskStatsMap = ref<Map<string, { total: number; succeeded: number; failed: number; stopped: number; recommend: boolean }>>(new Map())
/** 各任务的标准演练步骤进展与状态：currentStepIndex、totalSteps、status（NOT_STARTED/IN_PROGRESS/SUBMITTED） */
const stepProgressByTaskId = ref<Map<string, { currentStepIndex: number; totalSteps: number; status?: string; protocolOutdated?: boolean }>>(new Map())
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

// 关卡任务：顺序由后端 sortOrder 保证，完成度来自标准演练的步骤进展，状态来自 stepProgress.status
const levelTasks = computed((): LevelTask[] => {
  const stepProgress = stepProgressByTaskId.value
  return tasks.value.map(t => {
    const step = stepProgress.get(t.id)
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
const featuredTask = computed(() => resumeTask.value ?? levelTasks.value[0])
const featuredSteps = computed(() => featuredTask.value && stepProgressByTaskId.value.get(featuredTask.value.id))

/** 运行成功率来自学生自己的执行记录；交卷判分由标准演练展示。 */
function buildTaskRow(task: LevelTask) {
  const stats = taskStatsMap.value.get(task.id)
  const total = stats ? stats.succeeded + stats.failed + stats.stopped : 0
  const runSuccessRateText = stats && total > 0
    ? `运行成功率 ${Math.round(100 * stats.succeeded / total)}%`
    : '暂无运行记录'
  const difficultyLabel = getDifficultyLabel(task.difficulty)
  const difficultyClass = getDifficultyClass(task.difficulty)
  const progress = task.progress ?? 0
  const backendStatus = task.status ?? ''
  let statusLabel = '未开始'
  let statusClass = 'status-pending'
  if (backendStatus === 'PROTOCOL_OUTDATED') {
    statusLabel = '步骤已更新'
    statusClass = 'status-attempted'
  } else if (backendStatus === 'SUBMITTED') {
    statusLabel = '已提交'
    statusClass = 'status-submitted'
  } else if (backendStatus === 'IN_PROGRESS') {
    statusLabel = '进行中'
    statusClass = 'status-attempted'
  } else if (backendStatus === 'NOT_STARTED' || !backendStatus) {
    if (progress === 100) {
      statusLabel = '演练步骤已完成'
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
      statusLabel = '演练步骤已完成'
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

function getTaskTags(task: Task): string[] {
  return Array.isArray(task.tags) ? task.tags.filter(Boolean).slice(0, 3) : []
}

function enterTraining(task: Task) {
  router.push({ name: 'learning-training-mode', params: { taskId: task.id } })
}

function handleQuickCommand(command: string) {
  if (command === 'workspace-statistics') router.push({ name: 'workspace-statistics' })
  else if (command === 'workspace-task-manage') router.push({ name: 'workspace-task-manage' })
}

// 五维雷达：五个任务类型完成的数量的百分比当作得分（基础功能、插件工具、知识问答、流程编排、智能对话）—— 暂时隐藏
// const RADAR_TASK_TYPES = ['基础功能', '插件工具', '知识问答', '流程编排', '智能对话'] as const
// const radarOption = computed(() => {
//   const list = levelTasks.value
//   const indicators = RADAR_TASK_TYPES.map(name => ({ name, max: 100 }))
//   const values = RADAR_TASK_TYPES.map(typeId => {
//     const inType = list.filter(t => taskBelongsToTaskType(t, typeId))
//     const total = inType.length
//     if (total === 0) return 0
//     const completed = inType.filter(t => t.progress === 100).length
//     return Math.round((completed / total) * 100)
//   })
//   return {
//     backgroundColor: 'transparent',
//     indicator: indicators,
//     tooltip: {},
//     radar: {
//       indicator: indicators,
//       splitArea: { areaStyle: { color: ['rgba(13, 92, 84, 0.06)', 'rgba(13, 92, 84, 0.02)'] } },
//       axisLine: { lineStyle: { color: '#e8e4dd' } },
//       splitLine: { lineStyle: { color: '#e8e4dd' } }
//     },
//     series: [
//       {
//         type: 'radar',
//         data: [
//           {
//             value: values,
//             name: '能力',
//             areaStyle: { color: 'rgba(13, 92, 84, 0.22)' },
//             lineStyle: { color: '#0d5c54' },
//             itemStyle: { color: '#0d5c54' }
//           }
//         ]
//       }
//     ]
//   }
// })

async function fetchData() {
  try {
    const tasksRes = await taskApi.getAllTasks()
    tasks.value = tasksRes || []

    if (!currentUserId.value) {
      dashboardStats.value = null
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
    const traceList = traceRes?.items ?? []
    recentTracesFull.value = traceList

    const byTask = new Map<string, ExecutionTrace>()
    for (const t of traceList) {
      if (!byTask.has(t.taskId)) byTask.set(t.taskId, t)
    }
    lastRunByTaskId.value = byTask

    const statsMap = new Map<string, { total: number; succeeded: number; failed: number; stopped: number; recommend: boolean }>()
    const taskIds = tasks.value.map(t => t.id)
    if (taskIds.length > 0) {
      // 学生首页只展示本人的统计；任务全员聚合接口仅供教师使用。
      const statsBatch = await executionTraceApi.getDashboardStatsBatch({ userId: currentUserId.value, taskIds })
      for (const task of tasks.value) {
        const studentStats = statsBatch[task.id]
        const s = {
          total: studentStats?.totalCount ?? 0,
          succeeded: studentStats?.succeededCount ?? 0,
          failed: studentStats?.failedCount ?? 0,
          stopped: studentStats?.stoppedCount ?? 0
        }
        statsMap.set(task.id, {
          ...s,
          recommend: s.failed >= 2 && s.succeeded > 0
        })
      }
    }
    taskStatsMap.value = statsMap

    // 拉取各任务的标准演练步骤进展与任务状态（实验进展），用于完成度与三态展示
    const stepMap = new Map<string, { currentStepIndex: number; totalSteps: number; status?: string; protocolOutdated?: boolean }>()
    if (taskIds.length > 0) {
      const viewBatch = await labApi.getViewBatch(currentUserId.value, taskIds)
      for (const task of tasks.value) {
        const v = viewBatch[task.id]
        if (v) {
          stepMap.set(task.id, { currentStepIndex: v.currentStepIndex, totalSteps: v.totalSteps, status: v.status, protocolOutdated: v.protocolOutdated })
        } else {
          stepMap.set(task.id, { currentStepIndex: 0, totalSteps: 0 })
        }
      }
    }
    stepProgressByTaskId.value = stepMap
  } catch (error) {
    console.error('获取看板数据失败', error)
    ElMessage.error('无法加载看板数据')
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
.dashboard-page {
  width: 100%;
  max-width: 1280px;
  margin-inline: auto;
  padding-bottom: 28px;
  color: var(--student-text);
}
.dashboard-header, .quick-entries, .card-title-row, .catalog-title, .card-actions, .focus-context, .focus-bottom, .focus-link {
  display: flex;
  align-items: center;
}
.dashboard-header { justify-content: space-between; gap: 12px; margin-bottom: 20px; flex-wrap: wrap; }
.dashboard-header h1, .learning-focus h2, .catalog-title h2 { margin: 0; overflow-wrap: anywhere; }
.dashboard-header h1 { font-size: clamp(22px, 2.3vw, 32px); line-height: 1.35; font-weight: 680; }
.quick-entries { gap: 15px; }
.quick-entries a, .quick-more, .text-btn {
  background: transparent; border: 0; color: var(--student-muted); cursor: pointer; font: inherit;
}
.quick-entries a, .focus-link { display: inline-flex; align-items: center; gap: 6px; text-decoration: none; font-size: 13px; }
.quick-entries a:hover, .text-btn:hover { color: var(--student-accent); }
.learning-overview { display: grid; grid-template-columns: minmax(0, 1.5fr) minmax(260px, 1fr); gap: 18px; margin-bottom: 26px; }
.learning-focus { display: grid; align-content: space-between; gap: 13px; min-width: 0; padding: 20px 24px; background: var(--student-accent); color: var(--workbench-on-accent); border-radius: 14px; }
.focus-context { gap: 6px; font-size: 12px; font-weight: 600; }
.learning-focus h2 { font-size: clamp(20px, 1.7vw, 27px); line-height: 1.35; }
.focus-bottom { justify-content: space-between; gap: 14px; flex-wrap: wrap; font-size: 13px; }
.focus-link { flex-shrink: 0; padding: 7px 11px; font-weight: 650; border-radius: 6px; color: var(--student-accent); background: var(--workbench-on-accent); }
.focus-link:hover { text-decoration: underline; text-underline-offset: 3px; }
.learning-metrics { display: grid; grid-template-columns: repeat(2,minmax(0,1fr)); align-content: center; gap: 14px; margin: 0; padding: 20px clamp(16px, 2vw, 28px); background: var(--student-surface); border: 1px solid var(--student-border); border-radius: 14px; }
.learning-metrics:only-child { grid-column: 1 / -1; }
.learning-metrics div + div { border-left: 1px solid var(--student-border); padding-left: clamp(12px,1.8vw,26px); }
.learning-metrics dt, .catalog-title span { font-size: 13px; color: var(--student-muted); }
.learning-metrics dd { margin: 8px 0 0; font-size: clamp(22px,2.1vw,34px); font-weight: 650; font-variant-numeric: tabular-nums; line-height: 1.2; }
.study-plan-card { border: 1px solid var(--student-border); border-radius: 14px; background: var(--student-surface); }
.card-title-row { padding: 19px 22px 12px; justify-content: space-between; gap: 12px; flex-wrap: wrap; }
.catalog-title { gap: 10px; flex-wrap: wrap; }
.catalog-title h2 { font-size: 20px; letter-spacing: -.02em; }
.card-actions { gap: 10px; }
.text-btn { font-size: 12px; padding: 4px; }
.study-plan-filters { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; padding: 0 22px 17px; }
.filter-search { flex: 1 1 180px; max-width: 340px; }
.filter-difficulty, .filter-tags { width: 90px; }
.filter-sort { width: 122px; }
.filter-group-toggle { margin-left: auto; }
.study-plan-empty { padding: 26px; }
.study-plan-section-header { display: flex; align-items: center; gap: 8px; min-height: 42px; padding: 0 22px; border-top: 1px solid var(--student-border); background: color-mix(in srgb, var(--student-shell-bg) 57%, var(--student-surface)); cursor: pointer; }
.study-plan-section:last-child .study-plan-section-header { border-radius: 0 0 14px 14px; }
.study-plan-section:last-child.is-expanded .study-plan-section-header { border-radius: 0; }
.section-chevron, .row-arrow { color: var(--student-muted); font-size: 12px; flex: none; }
.is-expanded .section-chevron { transform: rotate(90deg); }
.section-title { font-size: 14px; font-weight: 650; }
.section-progress { margin-left: auto; font-size: 12px; color: var(--student-muted); font-variant-numeric: tabular-nums; }
.study-plan-section-body { padding: 0 20px; }
.task-row { display: grid; grid-template-columns: 34px minmax(110px,1fr) 94px 60px minmax(80px,100px) 14px; grid-template-areas: "symbol task status difficulty rate arrow"; align-items: center; gap: 12px; padding: 14px 2px; font-size: 13px; cursor: pointer; }
.task-row + .task-row { border-top: 1px solid var(--student-border); }
.task-row:hover { background: color-mix(in srgb, var(--student-accent) 4%, var(--student-surface)); }
.task-row-symbol { grid-area: symbol; display: grid; place-items: center; width: 32px; height: 32px; border-radius: 8px; background: var(--student-accent-soft); color: var(--student-accent); font-size: 17px; }
.task-row-main { grid-area: task; display: grid; gap: 3px; min-width: 0; }
.task-row-name { font-weight: 620; color: var(--student-text); overflow-wrap: anywhere; }
.task-row-tags { display: flex; flex-wrap: wrap; gap: 7px; font-size: 12px; color: var(--student-muted); }
.task-row-status { grid-area: status; display: inline-flex; align-items: center; gap: 5px; color: var(--student-muted); font-size: 12px; }
.task-row-status-dot { width: 6px; height: 6px; border-radius: 50%; background: currentColor; }
.status-solved, .status-submitted { color: var(--student-accent); }
.status-attempted { color: var(--student-warning); }
.task-row-difficulty { grid-area: difficulty; justify-self: start; font-size: 12px; color: var(--student-muted); }
.task-row-rate { grid-area: rate; text-align: end; font-size: 12px; color: var(--student-muted); }
.row-arrow { grid-area: arrow; }
.dashboard-page :is(button, a, [role=button]):focus-visible { outline: 2px solid var(--student-accent); outline-offset: 2px; }
.focus-link:focus-visible { outline-color: var(--workbench-on-accent); }
@media (max-width: 1050px) {
  .filter-group-toggle { margin-left: 0; }
  .learning-overview { grid-template-columns: minmax(0,1.3fr) minmax(210px,1fr); }
  .task-row { grid-template-columns: 30px minmax(100px,1fr) 78px 44px minmax(68px,90px) 12px; gap: 8px; }
}
@media (max-width: 760px) {
  .learning-overview { grid-template-columns: 1fr; gap: 10px; margin-bottom: 18px; }
  .learning-focus { padding: 16px 18px; }
  .learning-metrics { padding: 12px 16px; }
  .learning-metrics dd { font-size: 21px; margin-top: 3px; }
  .card-title-row, .study-plan-filters { padding-inline: 14px; }
  .study-plan-section-body { padding-inline: 14px; }
  .study-plan-section-header { padding: 6px 14px; }
  .filter-search { max-width: none; flex-basis: 100%; }
  .filter-sort { flex: 1 1 112px; }
  .section-progress { font-size: 11px; }
  .task-row { grid-template-columns: 26px minmax(0,1fr) auto 10px; grid-template-areas: "symbol task status arrow" ". rate difficulty ."; gap: 5px 8px; }
  .task-row-symbol { width: 26px; height: 30px; }
  .task-row-rate { text-align: start; }
}
</style>
