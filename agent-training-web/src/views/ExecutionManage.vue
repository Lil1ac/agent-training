<!-- 教师端：执行记录与报表（合并原执行记录管理+数据报表）。列表、筛选、分页、详情、导出。 -->
<template>
  <div class="execution-manage admin-page">
    <header class="page-header">
      <div class="stats-row">
        <article class="stat-card">
          <span class="stat-card__value">{{ total.toLocaleString() }}</span>
          <span class="stat-card__label">匹配记录</span>
        </article>
        <article class="stat-card">
          <span class="stat-card__value">{{ list.length }}</span>
          <span class="stat-card__label">当前页</span>
        </article>
        <article class="stat-card stat-card--success">
          <span class="stat-card__value">{{ currentPageSucceeded }}</span>
          <span class="stat-card__label">本页成功</span>
        </article>
        <article class="stat-card stat-card--danger">
          <span class="stat-card__value">{{ currentPageFailed }}</span>
          <span class="stat-card__label">本页失败</span>
        </article>
      </div>

      <div class="filter-card filter-bar">
        <el-form :model="filters" class="filter-form">
          <el-form-item label="任务">
            <el-select
              v-model="filters.taskId"
              placeholder="全部任务"
              clearable
              filterable
              class="filter-input filter-input--task"
            >
              <el-option
                v-for="t in taskList"
                :key="t.id"
                :label="t.name || t.id"
                :value="t.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="学生">
            <el-select
              v-model="filters.userId"
              placeholder="全部学生"
              clearable
              filterable
              class="filter-input"
            >
              <el-option
                v-for="u in userList"
                :key="u.id"
                :label="userOptionLabel(u)"
                :value="u.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="状态">
            <el-select v-model="filters.status" placeholder="全部" clearable class="filter-input filter-input--status">
              <el-option label="成功" value="SUCCEEDED" />
              <el-option label="失败" value="FAILED" />
              <el-option label="停止" value="STOPPED" />
              <el-option label="运行中" value="RUNNING" />
            </el-select>
          </el-form-item>
          <el-form-item label="模式">
            <el-select v-model="filters.executionMode" placeholder="全部" clearable class="filter-input filter-input--mode">
              <el-option label="标准演练" value="STANDARD" />
              <el-option label="自由实验" value="EXPERIMENT" />
            </el-select>
          </el-form-item>
          <el-form-item label="关键词">
            <el-input
              v-model="filters.keyword"
              placeholder="运行 ID / 输入内容"
              clearable
              class="filter-input filter-input--keyword"
              @keyup.enter="loadList"
            />
          </el-form-item>
        </el-form>
        <div class="filter-footer">
          <span class="filter-subtitle">{{ activeFilterCount ? `已启用 ${activeFilterCount} 个筛选条件` : '显示全部执行记录' }}</span>
          <div class="filter-actions">
            <el-button :loading="loading" @click="loadList">
              <el-icon class="btn-icon"><Refresh /></el-icon>
              刷新
            </el-button>
            <el-button :loading="exporting" type="primary" @click="doExport">
              <el-icon class="btn-icon"><Download /></el-icon>
              导出 CSV
            </el-button>
            <el-button type="primary" @click="loadList">查询</el-button>
            <el-button @click="resetFilters">重置</el-button>
          </div>
        </div>
      </div>
    </header>

    <div class="manage-main">
      <div class="manage-left">
        <div v-loading="loading" class="table-card table-wrap">
          <div class="table-meta">
            <span class="table-summary">当前页 <strong>{{ list.length }}</strong> 条，共 <strong>{{ total }}</strong> 条</span>
            <span class="table-summary">成功率 <strong>{{ currentPageSuccessRateText }}</strong></span>
          </div>
          <el-table
            :data="list"
            stripe
            class="data-table"
            highlight-current-row
            @row-click="openDetail"
          >
            <el-table-column label="运行 ID" width="100">
              <template #default="{ row }">
                <span class="mono-text">{{ shortId(row.runId || row.executionId || row.id) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="任务" min-width="140">
              <template #default="{ row }">
                <span class="task-name-text">{{ taskNameMap.get(row.taskId) || '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="学生" min-width="90">
              <template #default="{ row }">
                <span class="user-name-text">{{ userDisplayName(row.userId) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="status" label="状态" width="88">
              <template #default="{ row }">
                <el-tag :type="getStatusTagType(row.status)" size="small" class="status-tag">
                  {{ traceStatusLabel(row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="模式" width="90">
              <template #default="{ row }">
                {{ row.executionMode === 'STANDARD' ? '标准演练' : row.executionMode === 'EXPERIMENT' ? '自由实验' : '—' }}
              </template>
            </el-table-column>
            <el-table-column label="耗时" width="80">
              <template #default="{ row }">
                {{ formatDurationMs(row.durationMs) }}
              </template>
            </el-table-column>
            <el-table-column label="创建时间" width="160">
              <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
            </el-table-column>
          </el-table>
          <el-pagination
            v-model:current-page="page"
            v-model:page-size="pageSize"
            :total="total"
            :page-sizes="[10, 20, 50]"
            layout="total, sizes, prev, pager, next"
            class="pagination"
            @current-change="loadList"
            @size-change="loadList"
          />
        </div>
      </div>

      <aside class="manage-right-panel">
        <template v-if="detailTrace">
          <div class="right-panel-body">
            <ExecutionDetailPanel
              v-if="hasNodeSteps(detailTrace)"
              :trace="detailTrace"
              :task-name="taskNameMap.get(detailTrace.taskId) || undefined"
              :feedback-loading="feedbackLoading"
              @fill-inputs-from-trace="() => {}"
              @set-feedback="(_, fb) => setFeedback(fb)"
              @set-bad-case-tag="setBadCaseTag"
            />
            <TraceDetailFallback
              v-else
              :trace="detailTrace"
              :task-name="taskNameMap.get(detailTrace.taskId) || undefined"
              :feedback-loading="feedbackLoading"
              @fill-inputs-from-trace="() => {}"
              @set-feedback="(_, fb) => setFeedback(fb)"
              @set-bad-case-tag="setBadCaseTag"
            />
          </div>
        </template>
        <div v-else class="right-panel-empty">
          <el-icon :size="40" class="right-panel-empty__icon"><List /></el-icon>
          <p class="right-panel-empty__title">点击行查看详情</p>
          <p class="right-panel-empty__hint">选中一条记录即可查看任务、耗时、Token、步骤、输入输出等详细数据</p>
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, computed } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Download, List, Refresh } from '@element-plus/icons-vue'
import executionTraceApi from '@/api/executionTraceApi'
import taskManageApi from '@/api/taskManageApi'
import userApi from '@/api/userApi'
import type { ExecutionTrace } from '@/api/types'
import type { Task } from '@/api/types'
import type { UserDTO } from '@/api/userApi'
import { traceStatusLabel, getStatusTagType, formatDurationMs, formatDateTime } from '@/utils/executionTraceFormat'
import { hasNodeSteps } from '@/utils/executionTraceParse'
import ExecutionDetailPanel from '@/components/experiment-analysis/ExecutionDetailPanel.vue'
import TraceDetailFallback from '@/components/experiment-analysis/TraceDetailFallback.vue'

const loading = ref(false)
const detailTrace = ref<ExecutionTrace | null>(null)
const feedbackLoading = ref(false)
const list = ref<ExecutionTrace[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const taskList = ref<Task[]>([])
const userList = ref<UserDTO[]>([])
const exporting = ref(false)

const currentPageSucceeded = computed(() =>
  list.value.filter(item => (item.status || '').toUpperCase() === 'SUCCEEDED').length
)

const currentPageFailed = computed(() =>
  list.value.filter(item => (item.status || '').toUpperCase() === 'FAILED').length
)

const currentPageSuccessRateText = computed(() => {
  const finished = list.value.filter(item => ['SUCCEEDED', 'FAILED', 'STOPPED'].includes((item.status || '').toUpperCase())).length
  if (finished === 0) return '—'
  return `${((currentPageSucceeded.value / finished) * 100).toFixed(1)}%`
})

const activeFilterCount = computed(() =>
  [filters.userId, filters.taskId, filters.status, filters.executionMode, filters.keyword?.trim()].filter(Boolean).length
)

const taskNameMap = computed(() => {
  const m = new Map<string, string>()
  taskList.value.forEach(t => m.set(t.id, t.name || t.id))
  return m
})

const userMap = computed(() => {
  const m = new Map<string, UserDTO>()
  userList.value.forEach(u => m.set(u.id, u))
  return m
})

const filters = reactive({
  userId: '' as string,
  taskId: '' as string,
  status: '' as string,
  executionMode: '' as string,
  keyword: '' as string
})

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
    const res = await userApi.listUsers({ page: 1, size: 1000 })
    userList.value = res?.items ?? []
  } catch (e) {
    console.error('加载用户列表失败', e)
    userList.value = []
  }
}

async function loadList() {
  loading.value = true
  try {
    const res = await executionTraceApi.getTeacherExecutions({
      userId: filters.userId || undefined,
      taskId: filters.taskId || undefined,
      status: filters.status || undefined,
      executionMode: filters.executionMode || undefined,
      keyword: filters.keyword?.trim() || undefined,
      page: page.value,
      size: pageSize.value
    })
    list.value = res?.items ?? []
    total.value = res?.total ?? 0
  } catch (e) {
    console.error('加载执行记录失败', e)
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  filters.userId = ''
  filters.taskId = ''
  filters.status = ''
  filters.executionMode = ''
  filters.keyword = ''
  page.value = 1
  loadList()
}

function shortId(value: string | undefined) {
  if (!value) return '—'
  return value.length > 12 ? value.slice(0, 8) : value
}

function userDisplayName(userId: string | undefined) {
  if (!userId) return '—'
  const user = userMap.value.get(userId)
  return user?.username || user?.email || shortId(userId)
}

function userOptionLabel(user: UserDTO) {
  const name = user.username || user.email || shortId(user.id)
  return user.email && user.email !== name ? `${name}（${user.email}）` : name
}

async function openDetail(row: ExecutionTrace) {
  detailTrace.value = null
  try {
    const trace = await executionTraceApi.getExecutionTraceById(row.id)
    detailTrace.value = trace
  } catch (e) {
    console.error('加载执行详情失败', e)
    detailTrace.value = row
  }
}

async function setFeedback(feedback: 'satisfied' | 'unsatisfied') {
  if (!detailTrace.value?.id) return
  feedbackLoading.value = true
  try {
    await executionTraceApi.updateFeedback(detailTrace.value.id, feedback)
    if (detailTrace.value) detailTrace.value = { ...detailTrace.value, feedback }
    ElMessage.success('已更新')
  } catch (e) {
    ElMessage.error('更新失败')
  } finally {
    feedbackLoading.value = false
  }
}

async function setBadCaseTag(traceId: string, badCaseTag: string | null) {
  feedbackLoading.value = true
  try {
    await executionTraceApi.updateBadCaseTag(traceId, badCaseTag)
    if (detailTrace.value?.id === traceId) detailTrace.value = { ...detailTrace.value, badCaseTag: badCaseTag ?? undefined }
    ElMessage.success('已更新')
  } catch (e) {
    ElMessage.error('更新失败')
  } finally {
    feedbackLoading.value = false
  }
}

async function doExport() {
  exporting.value = true
  try {
    const res = await executionTraceApi.exportReport({
      userId: filters.userId || undefined,
      taskId: filters.taskId || undefined,
      status: filters.status || undefined,
      executionMode: filters.executionMode || undefined,
      keyword: filters.keyword?.trim() || undefined
    })
    const blob = res instanceof Blob ? res : (res as any)?.data
    if (!blob) {
      ElMessage.error('导出失败')
      return
    }
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `execution-report-${new Date().toISOString().slice(0, 10)}.csv`
    a.click()
    URL.revokeObjectURL(url)
    ElMessage.success('导出成功')
  } catch (e) {
    ElMessage.error('导出失败')
  } finally {
    exporting.value = false
  }
}

const route = useRoute()

onMounted(() => {
  Promise.all([loadTasks(), loadUsers()]).then(() => {
    const q = route.query
    if (q.userId && typeof q.userId === 'string') filters.userId = q.userId
    if (q.taskId && typeof q.taskId === 'string') filters.taskId = q.taskId
    loadList()
  })
})
</script>

<style scoped>
.execution-manage {
  --manage-text: var(--text-color);
  --manage-muted: var(--text-color-secondary);
  --manage-surface: var(--card-bg);
  --manage-border: var(--card-border);
  --manage-shadow: var(--card-shadow);
  --manage-hover: var(--panel-hover);
  --manage-primary: var(--el-color-primary);
  --manage-primary-soft: var(--primary-light);
  --manage-danger: var(--status-fail-color);
  --manage-danger-soft: var(--status-fail-bg);
  --manage-success: var(--status-success-color);
  --manage-success-soft: var(--status-success-bg);
  --manage-radius: 8px;
  padding: 0;
  max-width: 100%;
  height: 100%;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  min-height: 0;
}

/* ── Header ── */

.page-header {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin-bottom: 16px;
  flex-shrink: 0;
}

.btn-icon {
  margin-right: 4px;
  vertical-align: -0.12em;
}

/* ── Stats ── */

.stats-row {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 10px;
  min-width: 0;
}

.stat-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 10px 8px;
  background: var(--panel-bg);
  border-radius: var(--manage-radius);
  border: 1px solid transparent;
  transition: border-color 0.2s;
}

.stat-card:hover {
  border-color: var(--manage-border);
}

.stat-card--success {
  background: var(--manage-success-soft);
}

.stat-card--danger {
  background: var(--manage-danger-soft);
}

.stat-card__value {
  font-size: 22px;
  font-weight: 700;
  color: var(--manage-text);
  font-variant-numeric: tabular-nums;
  line-height: 1.1;
}

.stat-card--success .stat-card__value {
  color: var(--manage-success);
}

.stat-card--danger .stat-card__value {
  color: var(--manage-danger);
}

.stat-card__label {
  font-size: 12px;
  color: var(--manage-muted);
  line-height: 1.25;
}

/* ── Filters ── */

.filter-card {
  background: var(--manage-surface);
  border-radius: var(--manage-radius);
  padding: 12px 14px;
  margin-bottom: 14px;
  border: 1px solid var(--manage-border);
  box-shadow: var(--manage-shadow);
}

.filter-subtitle {
  color: var(--manage-muted);
  font-size: 12px;
}

.filter-form {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));
  gap: 10px 12px;
}

.filter-form :deep(.el-form-item) {
  margin-bottom: 0;
  margin-right: 0;
}

.filter-form :deep(.el-form-item__label) {
  font-size: 12px;
  color: var(--manage-muted);
  font-weight: 500;
}

.filter-input,
.filter-input--status,
.filter-input--mode,
.filter-input--keyword {
  width: 100%;
}

.filter-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  flex-shrink: 0;
}

.filter-actions :deep(.el-button) {
  margin-left: 0;
}

.filter-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-top: 6px;
  margin-top: 6px;
}

/* ── Main split layout ── */

.manage-main {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(340px, 40%);
  gap: 16px;
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

.manage-left {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
}

/* ── Table ── */

.table-card {
  background: var(--manage-surface);
  border-radius: var(--manage-radius);
  padding: 14px;
  border: 1px solid var(--manage-border);
  box-shadow: var(--manage-shadow);
}

.table-wrap {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.table-meta {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 12px;
  flex-shrink: 0;
}

.table-summary {
  font-size: 13px;
  color: var(--manage-muted);
}

.table-summary strong {
  color: var(--manage-text);
}

.data-table {
  width: 100%;
  flex: 1;
  min-height: 0;
}

.table-wrap :deep(.el-table) {
  --el-table-border-color: var(--manage-border);
  height: 100%;
}

.table-wrap :deep(.el-table__inner-wrapper) {
  flex: 1;
  min-height: 0;
}

.table-wrap :deep(.el-table th.el-table__cell) {
  font-weight: 600;
  font-size: 12px;
  color: var(--manage-muted);
  background: var(--panel-bg);
  letter-spacing: 0.02em;
}

.table-wrap :deep(.el-table td.el-table__cell) {
  border-bottom-color: var(--manage-border);
}

.table-wrap :deep(.el-table__row) {
  cursor: pointer;
  transition: background-color 0.15s ease;
}

.table-wrap :deep(.el-table__row:hover > td.el-table__cell) {
  background: var(--manage-hover);
}

.status-tag {
  font-weight: 500;
}

.pagination {
  margin-top: 12px;
  justify-content: flex-end;
  flex-shrink: 0;
}

.task-name-text,
.user-name-text {
  color: var(--manage-text);
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: block;
}

.user-name-text {
  font-weight: 500;
}

.mono-text {
  color: var(--manage-muted);
  font-size: 12px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
}

/* ── Right detail panel ── */

.manage-right-panel {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
  background: var(--manage-surface);
  border-radius: var(--manage-radius);
  border: 1px solid var(--manage-border);
  box-shadow: var(--manage-shadow);
}

.right-panel-body {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.right-panel-body > :deep(*) {
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

.right-panel-empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 32px 24px;
  text-align: center;
  color: var(--manage-muted);
}

.right-panel-empty__icon {
  opacity: 0.35;
  color: var(--manage-muted);
}

.right-panel-empty__title {
  margin: 0;
  font-size: 14px;
  color: var(--manage-text);
  font-weight: 500;
}

.right-panel-empty__hint {
  margin: 0;
  font-size: 12px;
  color: var(--manage-muted);
  max-width: 240px;
  line-height: 1.5;
}

/* ── Responsive ── */

@media (max-width: 1180px) {
  .stats-row,
  .filter-form {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .manage-main {
    grid-template-columns: minmax(0, 1fr) minmax(300px, 36%);
  }
}

@media (max-width: 860px) {
  .manage-main {
    grid-template-columns: 1fr;
    grid-template-rows: 1fr auto;
  }

  .manage-right-panel {
    min-height: 360px;
    max-height: 55vh;
  }
}

@media (max-width: 720px) {
  .filter-footer {
    flex-direction: column;
    align-items: stretch;
  }

  .stats-row,
  .filter-form {
    grid-template-columns: 1fr;
  }
}
</style>
