<!-- 教师端：执行记录与报表（合并原执行记录管理+数据报表）。列表、筛选、分页、详情、导出。 -->
<template>
  <div class="execution-manage admin-page">
    <header class="page-header">
      <div class="page-header__top">
        <div class="header-content">
          <h1 class="page-title">执行记录与报表</h1>
          <p class="page-desc">按条件定位学生运行记录，查看详情或导出当前结果。</p>
        </div>
        <div class="header-actions">
          <el-button :loading="loading" @click="loadList">
            <el-icon class="btn-icon"><Refresh /></el-icon>
            刷新
          </el-button>
          <el-button :loading="exporting" type="primary" @click="doExport">
            <el-icon class="btn-icon"><Download /></el-icon>
            导出 CSV
          </el-button>
        </div>
      </div>
      <div class="page-header__tools">
        <div class="stats-row">
          <article class="stat-card">
            <span class="stat-icon"><el-icon><Document /></el-icon></span>
            <span class="stat-value">{{ total.toLocaleString() }}</span>
            <span class="stat-label">匹配记录</span>
          </article>
          <article class="stat-card">
            <span class="stat-icon"><el-icon><List /></el-icon></span>
            <span class="stat-value">{{ list.length }}</span>
            <span class="stat-label">当前页</span>
          </article>
          <article class="stat-card stat-card--success">
            <span class="stat-icon"><el-icon><CircleCheck /></el-icon></span>
            <span class="stat-value">{{ currentPageSucceeded }}</span>
            <span class="stat-label">本页成功</span>
          </article>
          <article class="stat-card stat-card--danger">
            <span class="stat-icon"><el-icon><Warning /></el-icon></span>
            <span class="stat-value">{{ currentPageFailed }}</span>
            <span class="stat-label">本页失败</span>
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
              <el-button type="primary" @click="loadList">查询</el-button>
              <el-button @click="resetFilters">重置</el-button>
            </div>
          </div>
        </div>
      </div>
    </header>

    <div v-loading="loading" class="table-card table-wrap">
      <div class="table-meta">
        <span class="table-summary">当前页 <strong>{{ list.length }}</strong> 条，共 <strong>{{ total }}</strong> 条</span>
        <span class="table-summary">成功率 <strong>{{ currentPageSuccessRateText }}</strong></span>
      </div>
      <el-table :data="list" stripe class="data-table">
        <el-table-column label="运行 ID" width="108">
          <template #default="{ row }">
            <span class="mono-text">{{ shortId(row.runId || row.executionId || row.id) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="任务" min-width="180">
          <template #default="{ row }">
            <div class="task-cell">
              <span class="task-cell__name">{{ taskNameMap.get(row.taskId) || '—' }}</span>
              <span class="task-cell__id">{{ shortId(row.taskId) }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="学生" min-width="112">
          <template #default="{ row }">
            <div class="user-cell">
              <span class="user-cell__name">{{ userDisplayName(row.userId) }}</span>
              <span class="user-cell__id">{{ shortId(row.userId) }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="96">
          <template #default="{ row }">
            <el-tag :type="getStatusTagType(row.status)" size="small" class="status-tag">
              {{ traceStatusLabel(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="模式" width="100">
          <template #default="{ row }">
            {{ row.executionMode === 'STANDARD' ? '标准演练' : row.executionMode === 'EXPERIMENT' ? '自由实验' : '—' }}
          </template>
        </el-table-column>
        <el-table-column label="耗时" width="88">
          <template #default="{ row }">
            {{ formatDurationMs(row.durationMs) }}
          </template>
        </el-table-column>
        <el-table-column label="创建时间" min-width="172">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" fixed="right" width="88" align="center">
          <template #default="{ row }">
            <el-button type="primary" link size="small" @click="openDetail(row)">详情</el-button>
          </template>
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

    <!-- 详情抽屉：复用执行记录详情组件 -->
    <el-drawer
      v-model="detailVisible"
      title="执行记录详情"
      size="560px"
      destroy-on-close
      class="detail-drawer"
      @close="detailTrace = null"
    >
      <div v-if="detailTrace" class="detail-body">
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
      <el-skeleton v-else :rows="6" animated class="detail-skeleton" />
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, computed } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { CircleCheck, Document, Download, List, Refresh, Warning } from '@element-plus/icons-vue'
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
const detailVisible = ref(false)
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
    userList.value = res?.list ?? []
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
    list.value = res?.list ?? []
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
  detailVisible.value = true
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
}

.page-header {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 10px;
  padding: 10px 14px;
  background: var(--manage-surface);
  border: 1px solid var(--manage-border);
  border-radius: var(--manage-radius);
  box-shadow: var(--manage-shadow);
}

.page-header__top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.header-content {
  flex: 1;
  min-width: 0;
}

.page-title {
  font-size: 20px;
  font-weight: 700;
  color: var(--manage-text);
  margin: 0 0 2px 0;
  line-height: 1.25;
}

.page-desc {
  font-size: 12px;
  color: var(--manage-muted);
  margin: 0;
  line-height: 1.4;
}

.page-header__tools {
  display: grid;
  grid-template-columns: minmax(360px, 0.75fr) minmax(640px, 1.25fr);
  align-items: stretch;
  gap: 14px;
  padding-top: 8px;
  border-top: 1px solid var(--manage-border);
}

.stats-row {
  display: grid;
  grid-template-columns: repeat(4, minmax(96px, 1fr));
  gap: 0;
  background: var(--panel-bg);
  border-radius: 8px;
  overflow: hidden;
  min-width: 0;
}

.stat-card {
  display: grid;
  grid-template-columns: 22px minmax(0, 1fr);
  column-gap: 6px;
  align-items: center;
  padding: 7px 10px;
  background: transparent;
  border: 0;
  border-right: 1px solid var(--manage-border);
  border-radius: 0;
  min-width: 100px;
  box-shadow: none;
}

.stat-card:last-child {
  border-right: 0;
}

.stat-icon {
  grid-row: 1 / span 2;
  width: 22px;
  height: 22px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--manage-radius);
  color: var(--manage-primary);
  background: var(--manage-primary-soft);
}

.stat-card--success .stat-icon {
  color: var(--manage-success);
  background: var(--manage-success-soft);
}

.stat-card--danger .stat-icon {
  color: var(--manage-danger);
  background: var(--manage-danger-soft);
}

.stat-value {
  display: block;
  font-size: 16px;
  font-weight: 700;
  color: var(--manage-text);
  font-variant-numeric: tabular-nums;
  line-height: 1.1;
}

.stat-label {
  font-size: 11px;
  color: var(--manage-muted);
  display: block;
  line-height: 1.25;
}

.filter-card {
  background: var(--manage-surface);
  border-radius: var(--manage-radius);
  padding: 12px 14px;
  margin-bottom: 14px;
  border: 1px solid var(--manage-border);
  box-shadow: var(--manage-shadow);
}

.page-header__tools .filter-card {
  align-self: center;
  padding: 0;
  margin-bottom: 0;
  background: transparent;
  border: 0;
  box-shadow: none;
  min-width: 0;
}

.filter-subtitle {
  color: var(--manage-muted);
  font-size: 12px;
}

.filter-form {
  display: grid;
  grid-template-columns: minmax(160px, 1.2fr) minmax(128px, 0.85fr) minmax(92px, 0.65fr) minmax(104px, 0.72fr) minmax(160px, 1fr);
  gap: 8px;
}

.filter-form :deep(.el-form-item) {
  margin-bottom: 0;
  margin-right: 0;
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

.header-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  flex-wrap: wrap;
  flex-shrink: 0;
}

.filter-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-top: 6px;
  margin-top: 6px;
}

.filter-actions :deep(.el-button) {
  margin-left: 0;
}

.btn-icon {
  margin-right: 4px;
  vertical-align: -0.12em;
}

.table-card {
  background: var(--manage-surface);
  border-radius: var(--manage-radius);
  padding: 14px;
  border: 1px solid var(--manage-border);
  box-shadow: var(--manage-shadow);
}

.table-wrap {
  min-height: 200px;
}

.table-meta {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 12px;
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
}

.table-wrap :deep(.el-table) {
  --el-table-border-color: var(--manage-border);
}

.table-wrap :deep(.el-table th.el-table__cell) {
  font-weight: 600;
  color: var(--manage-text);
  background: var(--panel-bg);
}

.table-wrap :deep(.el-table__row:hover > td.el-table__cell) {
  background: var(--manage-hover);
}

.status-tag {
  font-weight: 500;
}

.pagination {
  margin-top: 16px;
  justify-content: flex-end;
}

.task-cell {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.task-cell__name {
  color: var(--manage-text);
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.task-cell__id,
.mono-text,
.user-cell__id {
  color: var(--manage-muted);
  font-size: 12px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
}

.user-cell {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.user-cell__name {
  color: var(--manage-text);
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.detail-drawer :deep(.el-drawer__header) {
  margin-bottom: 16px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--manage-border);
  font-weight: 600;
  font-size: 16px;
}

.detail-body {
  padding: 0 4px;
  overflow: auto;
  max-height: calc(100vh - 80px);
}

.detail-skeleton {
  padding: 8px 0;
}

@media (max-width: 1180px) {
  .page-header__tools {
    grid-template-columns: 1fr;
  }

  .stats-row,
  .filter-form {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 720px) {
  .page-header__top,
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
