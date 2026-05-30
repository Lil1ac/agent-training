<!-- 教师端：执行记录与报表（合并原执行记录管理+数据报表）。列表、筛选、分页、详情、导出。 -->
<template>
  <div class="execution-manage">
    <!-- Compact Header: stats inline + filter row + actions -->
    <div class="manage-header">
      <div class="manage-header__top">
        <div class="header-stats">
          <span class="header-stat"><strong>{{ total.toLocaleString() }}</strong> 匹配</span>
          <span class="header-stat-sep">|</span>
          <span class="header-stat"><strong>{{ list.length }}</strong> 本页</span>
          <span class="header-stat-sep">|</span>
          <span class="header-stat header-stat--success"><strong>{{ currentPageSucceeded }}</strong> 成功</span>
          <span class="header-stat-sep">|</span>
          <span class="header-stat header-stat--danger"><strong>{{ currentPageFailed }}</strong> 失败</span>
          <span class="header-stat-sep">|</span>
          <span class="header-stat"><strong>{{ currentPageSuccessRateText }}</strong> 成功率</span>
        </div>
        <div class="header-actions">
          <el-button :loading="loading" size="small" text @click="loadList">
            <el-icon><Refresh /></el-icon>
          </el-button>
          <el-button :loading="exporting" size="small" type="primary" @click="doExport">
            <el-icon><Download /></el-icon>
            导出 CSV
          </el-button>
        </div>
      </div>
      <div class="manage-header__filters">
        <el-select
          v-model="filters.taskId"
          placeholder="全部任务"
          clearable
          filterable
          size="small"
          class="header-filter"
        >
          <el-option v-for="t in taskList" :key="t.id" :label="t.name || '未命名任务'" :value="t.id" />
        </el-select>
        <el-select
          v-model="filters.userId"
          placeholder="全部学生"
          clearable
          filterable
          size="small"
          class="header-filter"
        >
          <el-option v-for="u in userList" :key="u.id" :label="userOptionLabel(u)" :value="u.id" />
        </el-select>
        <el-select v-model="filters.status" placeholder="状态" clearable size="small" class="header-filter header-filter--short">
          <el-option label="成功" value="SUCCEEDED" />
          <el-option label="失败" value="FAILED" />
          <el-option label="停止" value="STOPPED" />
          <el-option label="运行中" value="RUNNING" />
        </el-select>
        <el-select v-model="filters.executionMode" placeholder="模式" clearable size="small" class="header-filter header-filter--short">
          <el-option label="标准演练" value="STANDARD" />
          <el-option label="自由实验" value="EXPERIMENT" />
        </el-select>
        <el-input
          v-model="filters.keyword"
          placeholder="运行 ID / 输入内容"
          clearable
          size="small"
          class="header-filter header-filter--search"
          @keyup.enter="loadList"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>
        <el-button size="small" @click="loadList" class="header-filter--query">查询</el-button>
        <el-button size="small" @click="resetFilters" class="header-filter--reset">重置</el-button>
      </div>
    </div>

    <!-- Main Content -->
    <div class="manage-main">
      <!-- Left: Table -->
      <div class="manage-left">
        <div v-loading="loading" class="table-card">
          <div class="table-card__header">
            <span class="table-card__summary">当前页 <strong>{{ list.length }}</strong> 条，共 <strong>{{ total }}</strong> 条</span>
            <span class="table-card__summary">成功率 <strong>{{ currentPageSuccessRateText }}</strong></span>
          </div>
          <el-table
            :data="list"
            stripe
            class="data-table"
            highlight-current-row
            @row-click="openDetail"
          >
            <el-table-column label="运行 ID" width="108">
              <template #default="{ row }">
                <span class="mono-text">{{ shortId(row.runId || row.executionId || row.id) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="任务" min-width="140">
              <template #default="{ row }">
                <span class="cell-title">{{ taskNameMap.get(row.taskId) || '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="学生" min-width="90">
              <template #default="{ row }">
                <span class="cell-subtitle">{{ userDisplayName(row.userId) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="status" label="状态" width="88">
              <template #default="{ row }">
                <span class="status-badge" :class="'status-badge--' + getStatusTagType(row.status)">
                  <span class="status-badge__dot" />
                  {{ traceStatusLabel(row.status) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="模式" width="94">
              <template #default="{ row }">
                <span class="mode-badge" :class="row.executionMode === 'STANDARD' ? 'mode-badge--standard' : 'mode-badge--experiment'">
                  {{ row.executionMode === 'STANDARD' ? '标准' : row.executionMode === 'EXPERIMENT' ? '自由' : '—' }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="耗时" width="82">
              <template #default="{ row }">
                <span class="mono-text mono-text--bold">{{ formatDurationMs(row.durationMs) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="创建时间" width="162">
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

      <!-- Right: Detail Panel -->
      <aside class="detail-panel">
        <template v-if="detailTrace">
          <div class="detail-panel__body">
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
        <div v-else class="detail-panel__empty">
          <div class="empty-illustration">
            <el-icon :size="44"><View /></el-icon>
          </div>
          <p class="empty-illustration__title">点击行查看详情</p>
          <p class="empty-illustration__hint">选中一条记录即可查看任务、耗时、Token、步骤、输入输出等详细数据</p>
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, computed } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Download, Refresh, Search, View } from '@element-plus/icons-vue'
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

const currentPageSuccessRateNum = computed(() => {
  const finished = list.value.filter(item => ['SUCCEEDED', 'FAILED', 'STOPPED'].includes((item.status || '').toUpperCase())).length
  if (finished === 0) return 0
  return (currentPageSucceeded.value / finished) * 100
})

const activeFilterCount = computed(() =>
  [filters.userId, filters.taskId, filters.status, filters.executionMode, filters.keyword?.trim()].filter(Boolean).length
)

const taskNameMap = computed(() => {
  const m = new Map<string, string>()
  taskList.value.forEach(t => m.set(t.id, t.name || '未命名任务'))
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
    const res = await userApi.listVisibleUsers({ page: 1, size: 1000 })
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
  return user?.username || user?.email || '未知用户'
}

function userOptionLabel(user: UserDTO) {
  const name = user.username || user.email || '未知用户'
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
  --em-text: var(--text-color);
  --em-muted: var(--text-color-secondary);
  --em-surface: var(--card-bg);
  --em-border: var(--card-border);
  --em-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
  --em-hover: var(--panel-hover);
  --em-primary: var(--el-color-primary);
  --em-primary-soft: var(--primary-light);
  --em-danger: var(--status-fail-color);
  --em-danger-soft: var(--status-fail-bg);
  --em-success: var(--status-success-color);
  --em-success-soft: var(--status-success-bg);
  --em-radius: 10px;
  --em-radius-sm: 8px;
  padding: 0;
  max-width: 100%;
  height: 100%;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  min-height: 0;
  gap: 14px;
}

/* ═══ Compact Header ═══ */

.manage-header {
  background: var(--em-surface);
  border: 1px solid var(--em-border);
  border-radius: var(--em-radius-sm);
  box-shadow: var(--em-shadow);
  padding: 8px 14px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.manage-header__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.header-stats {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 12px;
  color: var(--em-muted);
}

.header-stats strong {
  color: var(--em-text);
  font-weight: 650;
}

.header-stat--success strong {
  color: var(--em-success);
}

.header-stat--danger strong {
  color: var(--em-danger);
}

.header-stat-sep {
  color: var(--em-border);
  font-size: 14px;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.manage-header__filters {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.header-filter {
  width: 140px;
}

.header-filter--short {
  width: 100px;
}

.header-filter--search {
  width: 180px;
}

.header-filter--query,
.header-filter--reset {
  flex-shrink: 0;
}

/* ═══ Main Layout ═══ */

.manage-main {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(360px, 40%);
  gap: 14px;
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

/* ═══ Table ═══ */

.table-card {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--em-surface);
  border-radius: var(--em-radius);
  border: 1px solid var(--em-border);
  box-shadow: var(--em-shadow);
  padding: 16px 18px;
}

.table-card__header {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 14px;
  flex-shrink: 0;
}

.table-card__summary {
  font-size: 13px;
  color: var(--em-muted);
}

.table-card__summary strong {
  color: var(--em-text);
  font-weight: 650;
}

.data-table {
  width: 100%;
  flex: 1;
  min-height: 0;
}

.table-card :deep(.el-table) {
  --el-table-border-color: var(--em-border);
  height: 100%;
}

.table-card :deep(.el-table__inner-wrapper) {
  flex: 1;
  min-height: 0;
}

.table-card :deep(.el-table th.el-table__cell) {
  font-weight: 600;
  font-size: 12px;
  color: var(--em-muted);
  background: var(--panel-bg);
  letter-spacing: 0.02em;
  border-bottom: 2px solid var(--em-border);
}

.table-card :deep(.el-table td.el-table__cell) {
  border-bottom-color: var(--em-border);
}

.table-card :deep(.el-table__row) {
  cursor: pointer;
  transition: background-color 0.15s ease;
}

.table-card :deep(.el-table__row:hover > td.el-table__cell) {
  background: var(--em-hover);
}

.table-card :deep(.el-table .el-table__row--striped td.el-table__cell) {
  background: var(--panel-bg);
}

/* Status badge */

.status-badge {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  font-weight: 600;
  padding: 3px 10px;
  border-radius: 999px;
}

.status-badge--success {
  color: var(--em-success);
  background: var(--em-success-soft);
}

.status-badge--danger {
  color: var(--em-danger);
  background: var(--em-danger-soft);
}

.status-badge--primary {
  color: var(--status-running-color);
  background: var(--status-running-bg);
}

.status-badge--info {
  color: var(--status-default-color);
  background: var(--status-default-bg);
}

.status-badge__dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: currentColor;
}

/* Mode badge */

.mode-badge {
  display: inline-block;
  font-size: 12px;
  font-weight: 500;
  padding: 3px 10px;
  border-radius: 999px;
}

.mode-badge--standard {
  color: var(--panel-accent);
  background: var(--panel-accent-light);
}

.mode-badge--experiment {
  color: #0d9488;
  background: rgba(13, 148, 136, 0.1);
}

/* Cell text */

.cell-title {
  color: var(--em-text);
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: block;
}

.cell-subtitle {
  color: var(--em-text);
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: block;
}

.mono-text {
  color: var(--em-muted);
  font-size: 12px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
}

.mono-text--bold {
  font-weight: 600;
}

.pagination {
  margin-top: 14px;
  justify-content: flex-end;
  flex-shrink: 0;
}

/* ═══ Detail Panel ═══ */

.detail-panel {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
  background: var(--em-surface);
  border-radius: var(--em-radius);
  border: 1px solid var(--em-border);
  box-shadow: var(--em-shadow);
}

.detail-panel__body {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.detail-panel__body > :deep(*) {
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

/* Empty illustration */

.detail-panel__empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 40px 24px;
  text-align: center;
}

.empty-illustration {
  width: 80px;
  height: 80px;
  border-radius: 20px;
  background: var(--panel-bg);
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--em-muted);
  opacity: 0.5;
  margin-bottom: 4px;
}

.empty-illustration__title {
  margin: 0;
  font-size: 14px;
  color: var(--em-text);
  font-weight: 600;
}

.empty-illustration__hint {
  margin: 0;
  font-size: 12px;
  color: var(--em-muted);
  max-width: 260px;
  line-height: 1.5;
}

/* ═══ Responsive ═══ */

@media (max-width: 1180px) {
  .manage-main {
    grid-template-columns: minmax(0, 1fr) minmax(300px, 36%);
  }

  .manage-header__top {
    flex-direction: column;
    align-items: stretch;
  }
}

@media (max-width: 860px) {
  .manage-main {
    grid-template-columns: 1fr;
    grid-template-rows: 1fr auto;
  }

  .detail-panel {
    min-height: 380px;
    max-height: 55vh;
  }
}

</style>
