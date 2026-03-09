<!-- 教师端：学生×任务执行状态汇总。按学生分组，每位学生下展示其各任务状态。 -->
<template>
  <div class="stp">
    <header class="stp__header">
      <div class="stp__header-inner">
        <h1 class="stp__title">学生任务进度</h1>
        <p class="stp__desc">左侧选学生，右侧查看该生的各任务进度</p>
      </div>
    </header>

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
            @change="loadAll"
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
            placeholder="用户名 / 邮箱"
            clearable
            class="stp__input"
            @keyup.enter="applyFilters"
          />
        </div>
        <div class="stp__filter-actions">
          <el-button type="primary" @click="applyFilters">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
        </div>
      </div>
    </section>

    <section v-loading="loading" class="stp__main">
      <div class="stp__summary">
        <span class="stp__summary-item"><em>{{ groupedByStudent.length }}</em> 名学生</span>
        <span class="stp__summary-dot" aria-hidden="true" />
        <span class="stp__summary-item"><em>{{ filteredRows.length }}</em> 条任务</span>
      </div>

      <template v-if="!loading && groupedByStudent.length === 0">
        <div class="stp__empty"><el-empty description="暂无数据" :image-size="100" /></div>
      </template>

      <div v-else class="stp__panels">
        <aside class="stp__left">
          <ul class="stp__student-list" role="list">
            <li
              v-for="group in groupedByStudent"
              :key="group.userId"
              class="stp__student-item"
              :class="{ 'stp__student-item--active': selectedUserId === group.userId }"
              role="button"
              tabindex="0"
              @click="selectedUserId = group.userId"
              @keydown.enter.space.prevent="selectedUserId = group.userId"
            >
              <span class="stp__student-avatar">{{ (group.userName || '?').charAt(0).toUpperCase() }}</span>
              <span class="stp__student-name">{{ group.userName || group.userId || '—' }}</span>
              <span class="stp__student-ratio">{{ ratioText(studentProgressSummary.get(group.userId)) }}</span>
            </li>
          </ul>
        </aside>
        <div class="stp__right">
          <template v-if="!selectedUserId">
            <div class="stp__right-empty">请从左侧选择学生</div>
          </template>
          <template v-else>
            <div class="stp__right-head">
              <span class="stp__right-title">{{ userNameMap.get(selectedUserId) || selectedUserId }}</span>
              <span class="stp__right-sub">{{ progressSummaryLine(studentProgressSummary.get(selectedUserId)) }}</span>
            </div>
            <div class="stp__right-table-wrap">
              <table class="stp__task-table">
                <thead>
                  <tr>
                    <th>任务</th>
                    <th>进度</th>
                    <th>执行情况</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  <tr
                    v-for="row in sortedTasksByStudent.get(selectedUserId) ?? []"
                    :key="row.taskId"
                    class="stp__task-tr"
                  >
                    <td class="stp__task-name-cell">{{ taskNameMap.get(row.taskId) || row.taskId || '—' }}</td>
                    <td>
                      <span
                        class="stp__task-dot"
                        :class="`stp__task-dot--${progressTagType(row.progressStatus)}`"
                        aria-hidden="true"
                      />
                      {{ progressStatusLabel(row.progressStatus) }}
                    </td>
                    <td class="stp__task-detail-cell">{{ taskExecutionDetail(row) }}</td>
                    <td class="stp__task-action-cell">
                      <a href="#" class="stp__task-link" @click.prevent="goToExecutionManage(row)">执行记录</a>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
          </template>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import executionTraceApi from '@/api/executionTraceApi'
import studentWorkflowApi from '@/api/studentWorkflowApi'
import taskManageApi from '@/api/taskManageApi'
import userApi from '@/api/userApi'
import type { Task } from '@/api/types'
import type { TeacherProgressItem } from '@/api/studentWorkflowApi'
import type { StudentTaskSummaryItem } from '@/api/executionTraceApi'

const router = useRouter()
const loading = ref(false)
const selectedUserId = ref<string | null>(null)
const taskList = ref<Task[]>([])
const userList = ref<{ id: string; username: string; email?: string }[]>([])
const progressList = ref<TeacherProgressItem[]>([])
const summaryList = ref<StudentTaskSummaryItem[]>([])

const filters = reactive({
  taskId: '' as string,
  studentKeyword: '' as string
})

interface MergedRow {
  userId: string
  taskId: string
  progressStatus: string
  runCount: number
  succeededCount: number
  failedCount: number
  stoppedCount: number
  lastRunStatus: string | null
  lastRunAt: string | null
}

const taskNameMap = computed(() => {
  const m = new Map<string, string>()
  taskList.value.forEach(t => m.set(t.id, t.name || t.id))
  return m
})

const userNameMap = computed(() => {
  const m = new Map<string, string>()
  userList.value.forEach(u => {
    const name = u.username || u.email || u.id
    m.set(u.id, name)
  })
  return m
})

const mergedRows = computed<MergedRow[]>(() => {
  const progressByKey = new Map<string, TeacherProgressItem>()
  progressList.value.forEach(p => {
    const key = `${p.userId}:${p.taskId}`
    progressByKey.set(key, p)
  })
  const summaryByKey = new Map<string, StudentTaskSummaryItem>()
  summaryList.value.forEach(s => {
    const key = `${s.userId}:${s.taskId}`
    summaryByKey.set(key, s)
  })
  const keySet = new Set<string>([...progressByKey.keys(), ...summaryByKey.keys()])
  const rows: MergedRow[] = []
  keySet.forEach(key => {
    const [userId, taskId] = key.split(':')
    const progress = progressByKey.get(key)
    const summary = summaryByKey.get(key)
    rows.push({
      userId,
      taskId,
      progressStatus: progress?.progressStatus ?? 'NOT_STARTED',
      runCount: summary?.runCount ?? 0,
      succeededCount: summary?.succeededCount ?? 0,
      failedCount: summary?.failedCount ?? 0,
      stoppedCount: summary?.stoppedCount ?? 0,
      lastRunStatus: summary?.lastRunStatus ?? null,
      lastRunAt: summary?.lastRunAt ?? null
    })
  })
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
      const name = userNameMap.value.get(r.userId) ?? ''
      return name.toLowerCase().includes(kw) || r.userId.toLowerCase().includes(kw)
    })
  }
  return list
})

/** 任务显示顺序：taskId -> sortOrder（数值越小越靠前），无则用索引 */
const taskOrderMap = computed(() => {
  const m = new Map<string, number>()
  const list = taskList.value
  list.forEach((t, i) => {
    const order = t.sortOrder ?? i
    m.set(t.id, order)
  })
  return m
})

/** 按学生分组；每个学生的任务按 task order 排序 */
interface StudentGroup {
  userId: string
  userName: string
  tasks: MergedRow[]
}
const groupedByStudent = computed<StudentGroup[]>(() => {
  const byUser = new Map<string, MergedRow[]>()
  for (const row of filteredRows.value) {
    const list = byUser.get(row.userId) ?? []
    list.push(row)
    byUser.set(row.userId, list)
  }
  return Array.from(byUser.entries()).map(([userId, tasks]) => ({
    userId,
    userName: userNameMap.value.get(userId) ?? '',
    tasks
  }))
})

/** 每个学生的任务列表，按任务 sortOrder 排序 */
const sortedTasksByStudent = computed(() => {
  const orderMap = taskOrderMap.value
  const out = new Map<string, MergedRow[]>()
  for (const group of groupedByStudent.value) {
    const sorted = [...group.tasks].sort((a, b) => {
      const oa = orderMap.get(a.taskId) ?? 9999
      const ob = orderMap.get(b.taskId) ?? 9999
      return oa - ob
    })
    out.set(group.userId, sorted)
  }
  return out
})

/** 每个学生的进度统计，用于列表行一眼看清 */
interface StudentProgressSummary {
  submitted: number
  inProgress: number
  notStarted: number
  total: number
}
const studentProgressSummary = computed(() => {
  const out = new Map<string, StudentProgressSummary>()
  for (const group of groupedByStudent.value) {
    let submitted = 0
    let inProgress = 0
    let notStarted = 0
    for (const t of group.tasks) {
      const s = (t.progressStatus || '').toUpperCase()
      if (s === 'SUBMITTED') submitted++
      else if (s === 'IN_PROGRESS') inProgress++
      else notStarted++
    }
    out.set(group.userId, {
      submitted,
      inProgress,
      notStarted,
      total: group.tasks.length
    })
  }
  return out
})

function progressSummaryLine(s: StudentProgressSummary | undefined): string {
  if (!s || s.total === 0) return '—'
  const parts: string[] = []
  if (s.submitted > 0) parts.push(`${s.submitted} 已提交`)
  if (s.inProgress > 0) parts.push(`${s.inProgress} 进行中`)
  if (s.notStarted > 0) parts.push(`${s.notStarted} 未开始`)
  return parts.join(' · ') || '—'
}

function ratioText(s: StudentProgressSummary | undefined): string {
  if (!s || s.total === 0) return '—'
  return `${s.submitted}/${s.total}`
}

/** 单行任务摘要：进度 + 执行次数 + 最近一次（用于无单独进度列的场景） */
function taskSummaryText(row: MergedRow): string {
  const progress = progressStatusLabel(row.progressStatus)
  const runCount = row.runCount ?? 0
  if (runCount === 0) return progress
  const last = row.lastRunStatus ? lastRunStatusLabel(row.lastRunStatus) : null
  const parts = [progress, `执行 ${runCount} 次`]
  if (last) parts.push(`最近 ${last}`)
  return parts.join(' · ')
}

/** 仅执行情况（表格中进度已单独成列，此处不再重复进度文案） */
function taskExecutionDetail(row: MergedRow): string {
  const runCount = row.runCount ?? 0
  if (runCount === 0) return '—'
  const last = row.lastRunStatus ? lastRunStatusLabel(row.lastRunStatus) : null
  const parts = [`执行 ${runCount} 次`]
  if (last) parts.push(`最近 ${last}`)
  return parts.join(' · ')
}

function progressStatusLabel(status: string): string {
  const s = (status || '').toUpperCase()
  if (s === 'NOT_STARTED' || s === 'DRAFT' || s === '') return '未开始'
  if (s === 'IN_PROGRESS') return '进行中'
  if (s === 'SUBMITTED') return '已提交'
  return '未开始'
}

function progressTagType(status: string): 'info' | 'primary' | 'success' {
  const s = (status || '').toUpperCase()
  if (s === 'NOT_STARTED' || s === 'DRAFT' || s === '') return 'info'
  if (s === 'IN_PROGRESS') return 'primary'
  if (s === 'SUBMITTED') return 'success'
  return 'info'
}

function lastRunStatusLabel(status: string): string {
  const s = (status || '').toUpperCase()
  if (s === 'SUCCEEDED') return '成功'
  if (s === 'FAILED') return '失败'
  if (s === 'STOPPED') return '停止'
  if (s === 'RUNNING') return '运行中'
  return status || '—'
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
    const res = await userApi.listUsers({ page: 1, size: 500 })
    userList.value = res?.list ?? []
  } catch (e) {
    console.error('加载用户列表失败', e)
  }
}

async function loadProgress() {
  try {
    const res = await studentWorkflowApi.getTeacherProgressList({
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

async function loadAll() {
  loading.value = true
  try {
    await Promise.all([loadTasks(), loadUsers(), loadProgress(), loadSummary()])
  } finally {
    loading.value = false
  }
}

function applyFilters() {
  loadAll()
}

function resetFilters() {
  filters.taskId = ''
  filters.studentKeyword = ''
  loadAll()
}

function goToExecutionManage(row: MergedRow) {
  router.push({
    name: 'workspace-execution-manage',
    query: { userId: row.userId, taskId: row.taskId }
  })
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
/* 学生任务进度页：排版与样式（对齐教师端设计系统 + 适度层次与动效） */
.stp {
  --stp-bg: var(--teacher-bg, #f5f7fa);
  --stp-surface: var(--teacher-card, #fff);
  --stp-border: var(--teacher-border, #eef0f5);
  --stp-text: var(--teacher-text, #1a1a1a);
  --stp-muted: var(--teacher-muted, #606266);
  --stp-primary: var(--teacher-primary, #00b578);
  --stp-radius: 12px;
  --stp-radius-sm: 8px;
  --stp-space: 24px;
  --stp-space-sm: 16px;
  --stp-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
  --stp-shadow-hover: 0 4px 12px rgba(0, 0, 0, 0.08);
  min-height: 100%;
  padding: var(--stp-space);
  background: var(--stp-bg);
  color: var(--stp-text);
}

/* ----- 页面标题 ----- */
.stp__header {
  margin-bottom: var(--stp-space);
}

.stp__header-inner {
  max-width: 720px;
}

.stp__title {
  font-size: 1.5rem;
  font-weight: 700;
  letter-spacing: -0.02em;
  margin: 0 0 6px 0;
  color: var(--stp-text);
  line-height: 1.3;
}

.stp__desc {
  font-size: 0.875rem;
  color: var(--stp-muted);
  margin: 0;
  line-height: 1.5;
}

/* ----- 筛选栏 ----- */
.stp__toolbar {
  margin-bottom: var(--stp-space-sm);
}

.stp__filters {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: var(--stp-space-sm) 20px;
  padding: var(--stp-space-sm) 20px;
  background: var(--stp-surface);
  border-radius: var(--stp-radius);
  border: 1px solid var(--stp-border);
  box-shadow: var(--stp-shadow);
}

.stp__filter-group {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.stp__filter-label {
  font-size: 0.75rem;
  font-weight: 600;
  text-transform: uppercase;
  letter-spacing: 0.04em;
  color: var(--stp-muted);
}

.stp__select,
.stp__input {
  min-width: 200px;
}

.stp__filter-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-left: 8px;
}

/* ----- 主内容区 ----- */
.stp__main {
  background: var(--stp-surface);
  border-radius: var(--stp-radius);
  border: 1px solid var(--stp-border);
  padding: var(--stp-space);
  box-shadow: var(--stp-shadow);
}

.stp__summary {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: var(--stp-space);
  font-size: 0.8125rem;
  color: var(--stp-muted);
}

.stp__summary-dot {
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: var(--stp-muted);
  opacity: 0.6;
}

.stp__summary-item em {
  font-style: normal;
  font-weight: 700;
  color: var(--stp-text);
}

.stp__empty {
  padding: 48px 24px;
  text-align: center;
}

/* ----- 左右分栏：左侧学生列表 + 右侧任务表 ----- */
.stp__panels {
  display: flex;
  gap: 0;
  min-height: 360px;
}

.stp__left {
  width: 220px;
  flex-shrink: 0;
  border-right: 1px solid var(--stp-border);
  background: #fafafa;
}

.stp__student-list {
  list-style: none;
  margin: 0;
  padding: 8px 0;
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
  background: #f0f0f0;
}

.stp__student-item--active {
  background: #e8f5e9;
  border-right: 3px solid var(--stp-primary);
}

.stp__student-avatar {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: #e0e0e0;
  color: #616161;
  font-size: 0.8125rem;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.stp__student-item--active .stp__student-avatar {
  background: var(--stp-primary);
  color: #fff;
}

.stp__student-name {
  flex: 1;
  font-size: 0.9375rem;
  font-weight: 500;
  color: var(--stp-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.stp__student-ratio {
  font-size: 0.8125rem;
  font-weight: 600;
  color: var(--stp-muted);
  flex-shrink: 0;
}

.stp__right {
  flex: 1;
  min-width: 0;
  padding: 0 20px 20px 20px;
}

.stp__right-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 280px;
  font-size: 0.9375rem;
  color: var(--stp-muted);
}

.stp__right-head {
  padding: 12px 0 14px;
  border-bottom: 1px solid var(--stp-border);
  margin-bottom: 12px;
}

.stp__right-title {
  font-size: 1rem;
  font-weight: 600;
  color: var(--stp-text);
  display: block;
}

.stp__right-sub {
  font-size: 0.8125rem;
  color: var(--stp-muted);
  margin-top: 2px;
  display: block;
}

.stp__right-table-wrap {
  overflow-x: auto;
}

.stp__task-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 0.875rem;
}

.stp__task-table th {
  text-align: left;
  padding: 8px 12px;
  font-weight: 600;
  color: var(--stp-muted);
  border-bottom: 1px solid var(--stp-border);
  white-space: nowrap;
}

.stp__task-table td {
  padding: 10px 12px;
  border-bottom: 1px solid var(--stp-border);
  vertical-align: middle;
}

.stp__task-tr:hover td {
  background: #fafafa;
}

.stp__task-name-cell {
  font-weight: 500;
  color: var(--stp-text);
  max-width: 240px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.stp__task-detail-cell {
  color: var(--stp-muted);
  font-size: 0.8125rem;
  max-width: 280px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.stp__task-action-cell {
  text-align: right;
  white-space: nowrap;
}

.stp__task-table .stp__task-dot {
  display: inline-block;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  margin-right: 6px;
  vertical-align: 0.15em;
}

.stp__task-dot--info {
  background: var(--stp-muted);
  opacity: 0.7;
}

.stp__task-dot--primary {
  background: #0ea5e9;
}

.stp__task-dot--success {
  background: #059669;
}

.stp__task-link {
  font-size: 0.8125rem;
  color: var(--stp-primary);
  text-decoration: none;
  cursor: pointer;
  transition: color 0.15s ease;
}

.stp__task-link:hover {
  text-decoration: underline;
}

.stp__task-link:focus-visible {
  outline: 2px solid var(--stp-primary);
  outline-offset: 2px;
}

@media (prefers-reduced-motion: reduce) {
  .stp__student-item,
  .stp__task-link {
    transition: none;
  }
}
</style>
