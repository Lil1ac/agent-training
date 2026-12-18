<!-- 教师端：学生任务进度总览。展示所有学生×所有任务的完整矩阵，含进度状态与执行情况。 -->
<template>
  <div class="stp">
    <TeacherMetricStrip label="学生任务进度汇总" :items="[
      { label: '学生总数', icon: User, value: overview.studentCount },
      { label: '任务总数', icon: Files, tone: 'violet', value: overview.taskCount },
      { label: '已提交', icon: Finished, tone: 'success', value: overview.submittedCount },
      { label: '整体完成率', icon: PieChart, tone: 'success', value: overview.completionRate + '%' }
    ]" />

    <!-- 筛选栏 -->
    <section class="stp__toolbar">
      <div class="stp__filters">
        <div class="stp__filter-group">
          <label class="stp__filter-label">任务</label>
          <el-select
            v-model="filters.taskId"
            placeholder="全部任务"
            clearable
            filterable
            class="stp__select"
            @change="onFilterChange"
          >
            <el-option
              v-for="t in taskList"
              :key="t.id"
              :label="t.name || t.id"
              :value="t.id"
            />
          </el-select>
        </div>
        <div class="stp__filter-group">
          <label class="stp__filter-label">学生</label>
          <el-input
            v-model="filters.studentKeyword"
            placeholder="搜索用户名 / 邮箱"
            clearable
            class="stp__input"
            @keyup.enter="onFilterChange"
          />
        </div>
        <div class="stp__filter-group">
          <label class="stp__filter-label">进度</label>
          <el-select
            v-model="filters.progressStatus"
            placeholder="全部状态"
            clearable
            class="stp__select stp__select--sm"
            @change="onFilterChange"
          >
            <el-option label="未开始" value="NOT_STARTED" />
            <el-option label="进行中" value="IN_PROGRESS" />
            <el-option label="已提交" value="SUBMITTED" />
            <el-option label="有提交记录" value="HAS_SUBMISSION" />
          </el-select>
        </div>
        <div class="stp__filter-actions">
          <el-button type="primary" @click="onFilterChange">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
        </div>
      </div>
    </section>

    <!-- 主内容区 -->
    <section v-loading="loading" class="stp__main">
      <template v-if="!loading && groupedByStudent.length === 0">
        <el-empty description="暂无匹配的学生数据" :image-size="100" />
      </template>

      <div v-else class="stp__panels">
        <!-- 左侧学生列表 -->
        <aside class="stp__left">
          <div class="stp__left-head">学生列表 <span>{{ groupedByStudent.length }}</span></div>
          <ul class="stp__student-list" role="list">
            <li
              v-for="group in groupedByStudent"
              :key="group.userId"
              class="stp__student-item"
              :class="{ 'stp__student-item--active': selectedUserId === group.userId }"
              role="button"
              tabindex="0"
              @click="selectedUserId = group.userId"
              :aria-pressed="selectedUserId === group.userId"
              @keydown.space.prevent="selectedUserId = group.userId"
              @keydown.enter.prevent="selectedUserId = group.userId"
            >
              <span class="stp__student-avatar">{{ avatarChar(group.userName) }}</span>
              <div class="stp__student-info">
                <span class="stp__student-name">{{ group.userName || group.userId || '—' }}</span>
                <span class="stp__student-meta">{{ group.email || '' }}</span>
              </div>
              <span class="stp__student-badge" :class="badgeClass(group.submitted, group.total, group.inProgress)">{{ group.submitted }}/{{ group.total }}</span>
            </li>
          </ul>
        </aside>

        <!-- 右侧任务进度表 -->
        <div class="stp__right">
          <template v-if="!selectedUserId">
            <div class="stp__right-empty">
              <span>选择学生查看任务进度</span>
            </div>
          </template>
          <template v-else>
            <!-- 选中学生概览 -->
            <div class="stp__right-head">
              <div class="stp__right-head-top">
                <span class="stp__right-avatar">{{ avatarChar(selectedGroup?.userName ?? '') }}</span>
                <div>
                  <span class="stp__right-title">{{ selectedGroup?.userName || selectedUserId }}</span>
                  <span class="stp__right-sub">{{ selectedGroup?.email || '' }}</span>
                </div>
              </div>
              <div class="stp__right-stats">
                <div class="stp__mini-stat">
                  <span class="stp__mini-stat-val stp__mini-stat-val--done">{{ selectedGroup?.submitted ?? 0 }}</span>
                  <span class="stp__mini-stat-lbl">已提交</span>
                </div>
                <div class="stp__mini-stat">
                  <span class="stp__mini-stat-val stp__mini-stat-val--active">{{ selectedGroup?.inProgress ?? 0 }}</span>
                  <span class="stp__mini-stat-lbl">进行中</span>
                </div>
                <div class="stp__mini-stat">
                  <span class="stp__mini-stat-val stp__mini-stat-val--wait">{{ selectedGroup?.notStarted ?? 0 }}</span>
                  <span class="stp__mini-stat-lbl">未开始</span>
                </div>
                <div class="stp__mini-stat">
                  <div class="stp__mini-bar">
                    <div
                      class="stp__mini-bar-fill"
                      :style="{ width: selectedCompletionRate + '%' }"
                    />
                  </div>
                  <span class="stp__mini-stat-lbl">{{ selectedCompletionRate }}% 完成</span>
                </div>
              </div>
            </div>

            <!-- 任务表格 -->
            <div class="stp__right-table-wrap">
              <table class="stp__task-table">
                <thead>
                  <tr>
                    <th class="stp__th--task">任务</th>
                    <th class="stp__th--status">进度状态</th>
                    <th class="stp__th--exec">执行情况</th>
                    <th class="stp__th--time">最近活动</th>
                    <th class="stp__th--action">操作</th>
                  </tr>
                </thead>
                <tbody>
                  <tr
                    v-for="row in (selectedGroup?.tasks ?? [])"
                    :key="row.taskId"
                    class="stp__task-tr"
                  >
                    <td class="stp__task-name-cell">
                      <span class="stp__task-name">{{ taskNameMap.get(row.taskId) || row.taskId || '—' }}</span>
                    </td>
                    <td>
                      <el-tag
                        :type="statusTagType(row.progressStatus)"
                        size="small"
                        effect="plain"
                        disable-transitions
                      >
                        {{ progressStatusLabel(row.progressStatus) }}
                      </el-tag>
                    </td>
                    <td class="stp__task-exec-cell">
                      <div class="stp__exec-stats">
                        <template v-if="row.runCount > 0">
                          <span class="stp__exec-stat stp__exec-stat--ok">{{ row.succeededCount }} 成功</span>
                          <span v-if="row.failedCount > 0" class="stp__exec-stat stp__exec-stat--fail">{{ row.failedCount }} 失败</span>
                          <span v-if="row.stoppedCount > 0" class="stp__exec-stat stp__exec-stat--stop">{{ row.stoppedCount }} 停止</span>
                        </template>
                        <span v-else class="stp__exec-none">—</span>
                      </div>
                    </td>
                    <td class="stp__task-time-cell">
                      <template v-if="row.lastRunAt">
                        {{ formatDateTime(row.lastRunAt) }}
                        <span class="stp__last-badge" :class="lastBadgeClass(row.lastRunStatus)">{{ lastRunStatusLabel(row.lastRunStatus) }}</span>
                      </template>
                      <span v-else class="stp__exec-none">—</span>
                    </td>
                    <td class="stp__task-action-cell">
                      <div class="stp__task-actions">
                        <template v-for="submission in row.submissions" :key="submission.submittedRunId">
                          <el-button link type="primary" size="small" @click="openSubmission(row, submission)">
                            查看提交<span v-if="row.submissions.length > 1">（{{ modeLabel(submission.mode) }}）</span>
                          </el-button>
                          <el-tag v-if="submission.evaluationStatus" size="small" effect="plain"
                            :type="evaluationTagType(submission.evaluationStatus)">
                            {{ evaluationStatusLabels[submission.evaluationStatus] }}
                          </el-tag>
                        </template>
                        <el-button
                          link
                          type="primary"
                          size="small"
                          :disabled="row.runCount === 0"
                          @click="goToExecutionManage(row.userId, row.taskId)"
                        >
                          执行记录
                        </el-button>
                      </div>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
          </template>
        </div>
      </div>
    </section>
    <SubmissionDetailDrawer
      v-if="selectedSubmission"
      v-model="submissionDrawerOpen"
      v-model:submitted-run-id="selectedSubmission.runId"
      :task-name="selectedSubmission.taskName"
      :student-name="selectedSubmission.studentName"
      @evaluation-change="updateSubmissionEvaluationStatus"
      @closed="selectedSubmission = null"
    />
  </div>
</template>

<script setup lang="ts">
import { User, Files, Finished, PieChart } from '@element-plus/icons-vue'
import TeacherMetricStrip from '@/components/teacher/TeacherMetricStrip.vue'
import { ref, reactive, computed, onMounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import executionTraceApi from '@/api/executionTraceApi'
import labApi from '@/api/labApi'
import taskManageApi from '@/api/taskManageApi'
import userApi from '@/api/userApi'
import { formatDateTime, traceStatusLabel } from '@/utils/executionTraceFormat'
import type { Task } from '@/api/types'
import type { EvaluationStatus, TeacherProgressItem, TeacherSubmission } from '@/api/labApi'
import { evaluationStatusLabels, evaluationTagType } from '@/components/workflow/composables/useEvaluationResult'
import type { StudentTaskSummaryItem } from '@/api/executionTraceApi'
import SubmissionDetailDrawer from './SubmissionDetailDrawer.vue'

type ProgressStatus = 'NOT_STARTED' | 'IN_PROGRESS' | 'SUBMITTED'

const PROGRESS_LABEL: Record<ProgressStatus, string> = {
  NOT_STARTED: '未开始',
  IN_PROGRESS: '进行中',
  SUBMITTED: '已提交'
}

const PROGRESS_TAG_TYPE: Record<ProgressStatus, 'info' | 'warning' | 'success'> = {
  NOT_STARTED: 'info',
  IN_PROGRESS: 'warning',
  SUBMITTED: 'success'
}

const PROGRESS_PRIORITY: Record<ProgressStatus, number> = {
  NOT_STARTED: 0,
  IN_PROGRESS: 1,
  SUBMITTED: 2
}

const router = useRouter()
const loading = ref(false)
const selectedUserId = ref<string | null>(null)
const taskList = ref<Task[]>([])
const userList = ref<{ id: string; username: string; email?: string }[]>([])
const progressList = ref<TeacherProgressItem[]>([])
const submissionList = ref<TeacherSubmission[]>([])
const summaryList = ref<StudentTaskSummaryItem[]>([])
const submissionDrawerOpen = ref(false)
const selectedSubmission = ref<{ runId: string; taskName: string; studentName: string } | null>(null)

const filters = reactive({
  taskId: '' as string,
  studentKeyword: '' as string,
  progressStatus: '' as string
})

// ---- 类型 ----

interface MergedRow {
  userId: string
  taskId: string
  progressStatus: string
  submissions: TeacherSubmission[]
  runCount: number
  succeededCount: number
  failedCount: number
  stoppedCount: number
  lastRunStatus: string | null
  lastRunAt: string | null
}

interface StudentGroup {
  userId: string
  userName: string
  email: string
  tasks: MergedRow[]
  submitted: number
  inProgress: number
  notStarted: number
  total: number
}

// ---- 计算属性 ----

const taskNameMap = computed(() => {
  const m = new Map<string, string>()
  taskList.value.forEach(t => m.set(t.id, t.name || t.id))
  return m
})

const userNameMap = computed(() => {
  const m = new Map<string, { name: string; email: string }>()
  userList.value.forEach(u => {
    m.set(u.id, { name: u.username || u.email || u.id, email: u.email || '' })
  })
  return m
})

const mergedRows = computed<MergedRow[]>(() => {
  // 每位学生的每项任务只显示一行，汇总两种模式的当前进度。
  const progressByKey = new Map<string, ProgressStatus>()
  for (const progress of progressList.value) {
    const key = `${progress.userId}:${progress.taskId}`
    const status = progress.status?.toUpperCase() as ProgressStatus
    const previous = progressByKey.get(key) ?? 'NOT_STARTED'
    if ((PROGRESS_PRIORITY[status] ?? 0) > PROGRESS_PRIORITY[previous]) {
      progressByKey.set(key, status)
    }
  }
  // 交卷独立于当前进度，重置后仍按学生、任务和模式提供原记录入口。
  const submissionsByKey = new Map<string, TeacherSubmission[]>()
  for (const submission of submissionList.value) {
    const key = `${submission.userId}:${submission.taskId}`
    const items = submissionsByKey.get(key) ?? []
    items.push(submission)
    submissionsByKey.set(key, items)
  }
  const summaryByKey = new Map<string, StudentTaskSummaryItem>()
  summaryList.value.forEach(s => {
    summaryByKey.set(`${s.userId}:${s.taskId}`, s)
  })

  // 完整笛卡尔积：每个用户 × 每个任务
  const rows: MergedRow[] = []
  for (const user of userList.value) {
    for (const task of taskList.value) {
      const key = `${user.id}:${task.id}`
      const summary = summaryByKey.get(key)
      rows.push({
        userId: user.id,
        taskId: task.id,
        progressStatus: progressByKey.get(key) ?? 'NOT_STARTED',
        submissions: submissionsByKey.get(key) ?? [],
        runCount: summary?.runCount ?? 0,
        succeededCount: summary?.succeededCount ?? 0,
        failedCount: summary?.failedCount ?? 0,
        stoppedCount: summary?.stoppedCount ?? 0,
        lastRunStatus: summary?.lastRunStatus ?? null,
        lastRunAt: summary?.lastRunAt ?? null
      })
    }
  }
  return rows
})

const filteredRows = computed(() => {
  let list = mergedRows.value
  if (filters.taskId) {
    list = list.filter(r => r.taskId === filters.taskId)
  }
  if (filters.studentKeyword?.trim()) {
    const kw = filters.studentKeyword.trim().toLowerCase()
    list = list.filter(r => {
      const info = userNameMap.value.get(r.userId)
      const name = (info?.name ?? '').toLowerCase()
      const email = (info?.email ?? '').toLowerCase()
      return name.includes(kw) || email.includes(kw) || r.userId.toLowerCase().includes(kw)
    })
  }
  if (filters.progressStatus === 'HAS_SUBMISSION') {
    list = list.filter(r => r.submissions.length > 0)
  } else if (filters.progressStatus) {
    list = list.filter(r => r.progressStatus === filters.progressStatus)
  }
  return list
})

const taskOrderMap = computed(() => {
  const m = new Map<string, number>()
  taskList.value.forEach((t, i) => {
    m.set(t.id, t.sortOrder ?? i)
  })
  return m
})

const groupedByStudent = computed<StudentGroup[]>(() => {
  const byUser = new Map<string, MergedRow[]>()
  for (const row of filteredRows.value) {
    const list = byUser.get(row.userId) ?? []
    list.push(row)
    byUser.set(row.userId, list)
  }
  const orderMap = taskOrderMap.value
  return Array.from(byUser.entries())
    .map(([userId, tasks]) => {
      const sorted = [...tasks].sort((a, b) => {
        return (orderMap.get(a.taskId) ?? 9999) - (orderMap.get(b.taskId) ?? 9999)
      })
      let submitted = 0, inProgress = 0, notStarted = 0
      for (const t of sorted) {
        const s = (t.progressStatus || '').toUpperCase()
        if (s === 'SUBMITTED') submitted++
        else if (s === 'IN_PROGRESS') inProgress++
        else notStarted++
      }
      const info = userNameMap.value.get(userId)
      return {
        userId,
        userName: info?.name ?? '',
        email: info?.email ?? '',
        tasks: sorted,
        submitted,
        inProgress,
        notStarted,
        total: sorted.length
      }
    })
    .sort((a, b) => {
      const rateA = a.total > 0 ? a.submitted / a.total : 0
      const rateB = b.total > 0 ? b.submitted / b.total : 0
      if (rateA !== rateB) return rateA - rateB
      return a.userName.localeCompare(b.userName)
    })
})

const overview = computed(() => {
  const students = new Set<string>()
  let submittedCount = 0
  let totalPairs = 0
  for (const row of mergedRows.value) {
    students.add(row.userId)
    totalPairs++
    if ((row.progressStatus || '').toUpperCase() === 'SUBMITTED') {
      submittedCount++
    }
  }
  return {
    studentCount: students.size,
    taskCount: taskList.value.length,
    submittedCount,
    completionRate: totalPairs > 0 ? Math.round((submittedCount / totalPairs) * 100) : 0
  }
})

const selectedGroup = computed(() => {
  if (!selectedUserId.value) return null
  return groupedByStudent.value.find(g => g.userId === selectedUserId.value) ?? null
})

const selectedCompletionRate = computed(() => {
  const g = selectedGroup.value
  if (!g || g.total === 0) return 0
  return Math.round((g.submitted / g.total) * 100)
})

function avatarChar(name: string): string {
  return (name || '?').charAt(0).toUpperCase()
}

function badgeClass(submitted: number, total: number, inProgress: number): string {
  if (total === 0) return ''
  const rate = submitted / total
  if (rate >= 1) return 'stp__student-badge--done'
  if (rate >= 0.5) return 'stp__student-badge--mid'
  if (inProgress > 0) return 'stp__student-badge--active'
  return 'stp__student-badge--new'
}

function progressStatusLabel(status: string): string {
  return PROGRESS_LABEL[status?.toUpperCase() as ProgressStatus] ?? PROGRESS_LABEL.NOT_STARTED
}

function statusTagType(status: string): 'info' | 'warning' | 'success' {
  return PROGRESS_TAG_TYPE[status?.toUpperCase() as ProgressStatus] ?? 'info'
}

function lastRunStatusLabel(status: string | null): string {
  if (!status) return '—'
  if (status === 'STOPPED') return '停止'
  return traceStatusLabel(status)
}

function lastBadgeClass(status: string | null): string {
  if (!status) return ''
  const s = status.toUpperCase()
  if (s === 'SUCCEEDED') return 'stp__last-badge--ok'
  if (s === 'FAILED') return 'stp__last-badge--fail'
  if (s === 'STOPPED') return 'stp__last-badge--stop'
  return ''
}

async function loadTasks() {
  try {
    const res = await taskManageApi.listAll()
    taskList.value = res || []
  } catch (e) {
    console.error('加载任务列表失败', e)
  }
}

async function loadUsers() {
  try {
    const students: { id: string; username: string; email?: string }[] = []
    let fetched = 0
    let page = 1
    const size = 100
    while (true) {
      const res = await userApi.listVisibleUsers({ page, size })
      const list = res?.items ?? []
      fetched += list.length
      // 教师和管理员可试用学生端，但不计入学生名册。保留旧版账号的角色值。
      students.push(...list.filter((user) => {
        const role = user.role?.toLowerCase()
        return role !== 'teacher' && role !== 'admin'
      }))
      if (list.length === 0 || fetched >= (res?.total ?? 0)) break
      page++
    }
    userList.value = students
  } catch (e) {
    console.error('加载用户列表失败', e)
  }
}

async function loadProgress() {
  try {
    const res = await labApi.getTeacherProgressList({
      taskId: filters.taskId || undefined
    })
    progressList.value = res ?? []
  } catch (e) {
    console.error('加载进度列表失败', e)
    progressList.value = []
  }
}

async function loadSummary() {
  try {
    const res = await executionTraceApi.getTeacherStudentTaskSummary({
      taskId: filters.taskId || undefined
    })
    summaryList.value = res ?? []
  } catch (e) {
    console.error('加载执行汇总失败', e)
    summaryList.value = []
  }
}

let submissionListRequestSequence = 0

async function loadSubmissions() {
  const requestSequence = ++submissionListRequestSequence
  try {
    const records = await labApi.getTeacherSubmissions({ taskId: filters.taskId || undefined })
    if (requestSequence === submissionListRequestSequence) submissionList.value = records ?? []
  } catch (e) {
    if (requestSequence === submissionListRequestSequence) submissionList.value = []
    console.error('加载提交记录失败', e)
  }
}

async function loadAll() {
  loading.value = true
  try {
    await Promise.all([loadTasks(), loadUsers(), loadProgress(), loadSummary(), loadSubmissions()])
  } finally {
    loading.value = false
  }
}

function onFilterChange() {
  loadAll()
}

function resetFilters() {
  filters.taskId = ''
  filters.studentKeyword = ''
  filters.progressStatus = ''
  loadAll()
}

function goToExecutionManage(userId: string, taskId: string) {
  router.push({
    name: 'workspace-execution-manage',
    query: { userId, taskId }
  })
}

function modeLabel(mode: TeacherSubmission['mode']) {
  return mode === 'standard' ? '标准演练' : '自由实验'
}

function openSubmission(row: MergedRow, submission: TeacherSubmission) {
  selectedSubmission.value = {
    runId: submission.submittedRunId,
    taskName: taskNameMap.value.get(row.taskId) || row.taskId,
    studentName: userNameMap.value.get(row.userId)?.name || row.userId
  }
  submissionDrawerOpen.value = true
}

function updateSubmissionEvaluationStatus(id: string, status: EvaluationStatus) {
  const submission = submissionList.value.find(item => item.submittedRunId === id)
  if (submission) submission.evaluationStatus = status === 'DISABLED' ? null : status
}

onMounted(() => {
  loadAll()
})

watch(groupedByStudent, (groups) => {
  if (groups.length === 0) {
    selectedUserId.value = null
    return
  }
  const ids = new Set(groups.map(g => g.userId))
  if (!selectedUserId.value || !ids.has(selectedUserId.value)) {
    selectedUserId.value = groups[0].userId
  }
}, { immediate: true })
</script>

<style scoped>
/* ===== 学生任务进度页 —— 教师端专业视图 ===== */
.stp {
  --stp-bg: var(--bg-color);
  --stp-surface: var(--student-surface);
  --stp-border: var(--student-border);
  --stp-text: var(--student-text);
  --stp-muted: var(--student-muted);
  --stp-primary: var(--student-accent);
  --stp-success: var(--status-success-color);
  --stp-warning: var(--el-color-warning);
  --stp-danger: var(--el-color-danger);
  --stp-primary-soft: var(--student-accent-soft);
  --stp-success-soft: color-mix(in srgb, var(--stp-success) 10%, var(--stp-surface));
  --stp-warning-soft: color-mix(in srgb, var(--stp-warning) 10%, var(--stp-surface));
  --stp-danger-soft: color-mix(in srgb, var(--stp-danger) 10%, var(--stp-surface));
  --stp-purple: var(--node-type-llm);
  --stp-purple-soft: color-mix(in srgb, var(--node-type-llm) 10%, var(--stp-surface));
  --stp-radius: var(--portal-radius);
  --stp-radius-sm: 6px;
  --stp-space: var(--portal-gap);
  --stp-space-sm: 14px;
  --stp-shadow: var(--portal-shadow);
  --stp-shadow-card: var(--portal-shadow);
  min-height: 100%;
  background: transparent;
  color: var(--stp-text);
  font-size: 14px;
  line-height: 1.6;
  box-sizing: border-box;
  padding: var(--portal-gutter);
}

.stp__toolbar {
  margin-top: var(--stp-space);
  margin-bottom: var(--stp-space);
}

.stp__filters {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: var(--stp-space-sm) 20px;
  padding: var(--stp-space-sm) 18px;
  background: var(--stp-surface);
  border-radius: var(--stp-radius);
  border: 1px solid var(--stp-border);
  box-shadow: var(--stp-shadow);
}

.stp__filter-group {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.stp__filter-label {
  font-size: 0.75rem;
  font-weight: 600;
  text-transform: uppercase;
  letter-spacing: 0.04em;
  color: var(--stp-muted);
}

.stp__select {
  min-width: 180px;
}

.stp__select--sm {
  min-width: 130px;
}

.stp__input {
  min-width: 200px;
}

.stp__filter-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}

/* ----- 主内容区 ----- */
.stp__main {
  background: var(--stp-surface);
  border-radius: var(--stp-radius);
  border: 1px solid var(--stp-border);
  box-shadow: var(--stp-shadow);
  min-height: 400px;
}

/* ----- 左右面板 ----- */
.stp__panels {
  display: flex;
  min-height: 420px;
}

/* ----- 左侧学生列表 ----- */
.stp__left {
  width: 252px;
  flex-shrink: 0;
  border-right: 1px solid var(--stp-border);
  background: var(--panel-bg);
  border-radius: var(--stp-radius) 0 0 var(--stp-radius);
  display: flex;
  flex-direction: column;
}

.stp__left-head {
  padding: 12px 16px;
  font-size: 0.75rem;
  font-weight: 600;
  text-transform: uppercase;
  letter-spacing: 0.05em;
  color: var(--stp-muted);
  border-bottom: 1px solid var(--stp-border);
}

.stp__student-list {
  list-style: none;
  margin: 0;
  padding: 4px 0;
  overscroll-behavior: contain;
  overflow-y: auto;
  flex: 1;
}

.stp__student-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  cursor: pointer;
  transition: background-color 0.15s ease;
}

.stp__student-item:hover {
  background: var(--student-hover);
}

.stp__student-item--active {
  background: var(--stp-primary-soft);
  border-right: 3px solid var(--stp-primary);
}

.stp__student-avatar {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  background: var(--panel-bg);
  color: var(--text-color-secondary);
  font-size: 0.8125rem;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.stp__student-item--active .stp__student-avatar {
  background: var(--stp-primary);
  color: var(--workbench-on-accent);
}

.stp__student-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.stp__student-name {
  font-size: 0.875rem;
  font-weight: 500;
  color: var(--stp-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.stp__student-meta {
  font-size: 0.75rem;
  color: var(--stp-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.stp__student-badge {
  font-size: 0.75rem;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 10px;
  background: var(--panel-bg);
  color: var(--stp-muted);
  flex-shrink: 0;
}

.stp__student-badge--done {
  background: var(--stp-success-soft);
  color: var(--stp-success);
}

.stp__student-badge--mid {
  background: var(--stp-warning-soft);
  color: var(--stp-warning);
}

.stp__student-badge--active {
  background: var(--stp-primary-soft);
  color: var(--stp-primary);
}

.stp__student-badge--new {
  background: var(--stp-danger-soft);
  color: var(--stp-danger);
}

/* ----- 右侧任务详情 ----- */
.stp__right {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.stp__right-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  flex: 1;
  min-height: 280px;
  font-size: 0.9375rem;
  color: var(--stp-muted);
}

.stp__right-empty-icon {
  font-size: 1.25rem;
}

.stp__right-head {
  padding: 16px 20px;
  border-bottom: 1px solid var(--stp-border);
}

.stp__right-head-top > div { min-width: 0; overflow-wrap: anywhere; }
.stp__right-head-top {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 14px;
}

.stp__right-avatar {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  background: var(--stp-primary);
  color: var(--workbench-on-accent);
  font-size: 1rem;
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.stp__right-title {
  font-size: 1.0625rem;
  font-weight: 600;
  color: var(--stp-text);
  display: block;
}

.stp__right-sub {
  font-size: 0.8125rem;
  color: var(--stp-muted);
  display: block;
  margin-top: 1px;
}

.stp__right-stats {
  display: flex;
  gap: 24px;
  align-items: center;
}

.stp__mini-stat {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
}

.stp__mini-stat-val {
  font-size: 1.125rem;
  font-weight: 700;
}

.stp__mini-stat-val--done { color: var(--stp-success); }
.stp__mini-stat-val--active { color: var(--stp-primary); }
.stp__mini-stat-val--wait { color: var(--stp-muted); }

.stp__mini-stat-lbl {
  font-size: 0.75rem;
  color: var(--stp-muted);
}

.stp__mini-bar {
  width: 80px;
  height: 6px;
  background: var(--panel-bg);
  border-radius: 3px;
  overflow: hidden;
  margin-bottom: 4px;
}

.stp__mini-bar-fill {
  height: 100%;
  background: var(--stp-success);
  border-radius: 3px;
  transition: width 0.3s ease;
}

/* ----- 任务表格 ----- */
.stp__right-table-wrap {
  container: progress-list / inline-size;
  flex: 1;
  overflow-x: auto;
  padding: 0 20px 16px;
}

.stp__task-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 0.875rem;
}

.stp__task-table th {
  text-align: left;
  padding: 10px 12px;
  font-weight: 600;
  font-size: 0.75rem;
  text-transform: uppercase;
  letter-spacing: 0.04em;
  color: var(--stp-muted);
  border-bottom: 2px solid var(--stp-border);
  white-space: nowrap;
  background: var(--panel-bg);
}

.stp__task-table td {
  padding: 12px;
  border-bottom: 1px solid var(--stp-border);
  vertical-align: middle;
}

.stp__task-tr:hover td {
  background: var(--panel-bg);
}

.stp__th--task { min-width: 160px; }
.stp__th--status { width: 100px; }
.stp__th--exec { min-width: 180px; }
.stp__th--time { min-width: 160px; }
.stp__th--action { min-width: 130px; text-align: right; }

.stp__task-name-cell {
  max-width: 200px;
}

.stp__task-name {
  font-weight: 500;
  color: var(--stp-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: block;
}

.stp__task-exec-cell {
  /* keep td as table-cell — inner div handles flex */
}

.stp__exec-stats {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.stp__exec-stat {
  font-size: 0.75rem;
  padding: 1px 8px;
  border-radius: 4px;
  font-weight: 500;
  white-space: nowrap;
}

.stp__exec-stat--ok {
  background: var(--stp-success-soft);
  color: var(--stp-success);
}

.stp__exec-stat--fail {
  background: var(--stp-danger-soft);
  color: var(--stp-danger);
}

.stp__exec-stat--stop {
  background: var(--panel-bg);
  color: var(--stp-muted);
}

.stp__exec-none {
  color: var(--placeholder-color);
}

.stp__task-time-cell {
  font-size: 0.8125rem;
  color: var(--stp-muted);
  white-space: nowrap;
}

.stp__last-badge {
  display: inline-block;
  margin-left: 6px;
  font-size: 0.6875rem;
  padding: 1px 6px;
  border-radius: 3px;
  font-weight: 600;
  vertical-align: 1px;
}

.stp__last-badge--ok {
  background: var(--stp-success-soft);
  color: var(--stp-success);
}

.stp__last-badge--fail {
  background: var(--stp-danger-soft);
  color: var(--stp-danger);
}

.stp__last-badge--stop {
  background: var(--panel-bg);
  color: var(--text-color-secondary);
}

.stp__task-action-cell {
  text-align: right;
}

.stp__task-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 6px 12px;
}

.stp__task-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

/* 右栏可用宽度取决于学生列表和门户侧栏，按实际容器切换排版。 */
@container progress-list (max-width: 798px) {
  .stp__task-table, .stp__task-table tbody { display: block; }
  .stp__task-table thead { position: absolute; clip-path: inset(50%); width: 1px; height: 1px; overflow: hidden; }
  .stp__task-tr {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto;
    align-items: center;
    gap: 8px;
    padding: 14px 0;
    border-bottom: 1px solid var(--portal-line);
  }
  .stp__task-tr:last-child { border: 0; }
  .stp__task-table td { padding: 0; border: 0; }
  .stp__task-table td:nth-child(2) { justify-self: end; }
  .stp__task-name-cell { max-width: none; }
  .stp__task-name { white-space: normal; overflow-wrap: anywhere; font-weight: 600; }
  .stp__task-exec-cell { grid-column: 1 / -1; }
  .stp__task-time-cell { font-size: 12px; white-space: normal; }
  .stp__task-action-cell { max-width: 140px; }
}
@container progress-list (max-width: 420px) {
  .stp__task-action-cell { grid-column: 1 / -1; max-width: none; }
  .stp__task-time-cell { grid-column: 1 / -1; }
  .stp__task-actions { justify-content: start; }
}

/* ----- 响应式 ----- */
@media (max-width: 820px) {
  .stp__panels { flex-direction: column; }
  .stp__left { width: 100%; max-height: 220px; border-right: 0; border-bottom: 1px solid var(--stp-border); }
  .stp__filters { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .stp__input, .stp__select, .stp__select--sm { width: 100%; min-width: 0; }
  .stp__filter-actions { margin-left: 0; align-items: end; }
  .stp__filter-actions :deep(.el-button) { margin: 0; flex: 1; padding-inline: 8px; }
  .stp__filters { gap: 12px; padding: 14px; }
  .stp__right-table-wrap { padding-inline: 16px; }
  .stp__right-head { padding: 16px; }
  .stp__right-head-top, .stp__right-stats { flex-wrap: wrap; }
}
.stp__left-head { display: flex; justify-content: space-between; font-size: 14px; color: var(--stp-text); }
.stp__left-head span { font-variant-numeric: tabular-nums; color: var(--stp-muted); }
</style>
