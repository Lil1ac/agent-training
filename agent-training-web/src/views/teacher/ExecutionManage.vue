<!-- 教师端：执行记录与报表（合并原执行记录管理+数据报表）。列表、筛选、分页、详情、导出。 -->
<template>
  <div class="execution-manage" :class="{ 'has-selection': detailTrace }">
    <!-- Compact Header: stats inline + filter row + actions -->
    <TeacherMetricStrip label="执行记录汇总" :items="[
      { label: '匹配记录', value: total.toLocaleString() },
      { label: '本页记录', value: list.length },
      { label: '本页成功', value: currentPageSucceeded },
      { label: '本页失败', value: currentPageFailed },
      { label: '本页成功率', value: currentPageSuccessRateText }
    ]" />
    <div class="manage-header">
      <div class="manage-header__top">
        <h2>运行记录</h2>
        <div class="header-actions">
          <el-button :loading="loading" text aria-label="刷新执行记录" title="刷新执行记录" @click="loadList">
            <el-icon><Refresh /></el-icon>
          </el-button>
          <el-button :loading="exporting" :icon="Download" @click="doExport">
            导出 CSV
          </el-button>
        </div>
      </div>
      <div class="manage-header__filters">
        <el-select
          v-model="filters.taskId"
          placeholder="全部任务" aria-label="按任务筛选"
          clearable
          filterable
          class="header-filter"
        >
          <el-option v-for="t in taskList" :key="t.id" :label="t.name || '未命名任务'" :value="t.id" />
        </el-select>
        <el-select
          v-model="filters.userId"
          placeholder="全部学生" aria-label="按学生筛选"
          clearable
          filterable
          class="header-filter"
        >
          <el-option v-for="u in userList" :key="u.id" :label="userOptionLabel(u)" :value="u.id" />
        </el-select>
        <el-select v-model="filters.status" placeholder="全部状态" aria-label="按状态筛选" clearable class="header-filter header-filter--short">
          <el-option label="成功" value="SUCCEEDED" />
          <el-option label="失败" value="FAILED" />
          <el-option label="停止" value="STOPPED" />
          <el-option label="运行中" value="RUNNING" />
        </el-select>
        <el-select v-model="filters.executionMode" placeholder="全部模式" aria-label="按模式筛选" clearable class="header-filter header-filter--short">
          <el-option label="标准演练" value="STANDARD" />
          <el-option label="自由实验" value="EXPERIMENT" />
        </el-select>
        <el-input
          v-model="filters.keyword"
          placeholder="运行 ID 或输入内容" aria-label="按运行 ID 或输入内容搜索"
          clearable
          class="header-filter header-filter--search"
          @clear="applyFilters"
          @keyup.enter="applyFilters"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>
        <el-button type="primary" @click="applyFilters" class="header-filter--query">查询</el-button>
        <el-button text @click="resetFilters" class="header-filter--reset">重置</el-button>
      </div>
    </div>

    <!-- Main Content -->
    <div class="manage-main" :class="{ 'has-detail': detailTrace }">
      <!-- Left: Table -->
      <div class="manage-left">
        <div v-loading="loading" class="table-card">
          <CompactTraceList :rows="list" :selected="detailTrace?.id" @select="openDetail">
            <template #task="{ row }">{{ taskNameMap.get(row.taskId) || '—' }}</template>
            <template #summary="{ row }">
              {{ userDisplayName(row.userId) }}　{{ modeLabel(row.executionMode) }}
            </template>
            <template #metric="{ row }">{{ shortId(row.runId || row.executionId || row.id) }}</template>
          </CompactTraceList>
          <el-table
            :data="list"
            class="data-table"
            empty-text="暂无匹配的运行记录"
            row-key="id"
            :row-class-name="({ row }: { row: ExecutionTrace }) => detailTrace?.id === row.id ? 'is-selected-trace' : ''"
            @row-click="openDetail"
          >
            <el-table-column label="运行 ID" width="108">
              <template #default="{ row }">
                <button type="button" class="mono-text record-link" :aria-label="`查看运行 ${row.runId || row.executionId || row.id}`" @click.stop="openDetail(row)">{{ shortId(row.runId || row.executionId || row.id) }}</button>
              </template>
            </el-table-column>
            <el-table-column label="任务" min-width="140" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="cell-title">{{ taskNameMap.get(row.taskId) || '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="学生" min-width="90" show-overflow-tooltip>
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
                {{ modeLabel(row.executionMode) }}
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
            v-if="total > 0"
            :pager-count="5"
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
      <aside v-if="detailTrace" class="detail-panel" aria-label="运行详情">
        <button class="back-to-list" type="button" @click="detailTrace = null"><el-icon><ArrowLeft /></el-icon>返回记录列表</button>
        <div class="detail-panel__body">
          <ExecutionDetailPanel
            v-if="hasNodeSteps(detailTrace)"
            :trace="detailTrace"
            :task-name="taskNameMap.get(detailTrace.taskId) || undefined"
          />
          <TraceDetailFallback
            v-else
            :trace="detailTrace"
            :task-name="taskNameMap.get(detailTrace.taskId) || undefined"
          />
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup lang="ts">
import CompactTraceList from '@/components/execution-trace/CompactTraceList.vue'
import TeacherMetricStrip from '@/components/teacher/TeacherMetricStrip.vue'
import { ref, reactive, onMounted, computed } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Download, Refresh, Search, ArrowLeft } from '@element-plus/icons-vue'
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

function applyFilters() {
  page.value = 1
  loadList()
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

function modeLabel(mode?: string) {
  if (mode?.toUpperCase() === 'STANDARD') return '标准演练'
  if (mode?.toUpperCase() === 'EXPERIMENT') return '自由实验'
  return '—'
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

let detailRequest = 0
async function openDetail(row: ExecutionTrace) {
  const sequence = ++detailRequest
  // 先呈现选中行。若已返回列表或切换记录，忽略旧请求的响应。
  detailTrace.value = row
  try {
    const trace = await executionTraceApi.getExecutionTraceById(row.id)
    if (detailRequest === sequence && detailTrace.value?.id === row.id) detailTrace.value = trace
  } catch (e) {
    console.error('加载执行详情失败', e)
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
  --em-text: var(--student-text);
  --em-muted: var(--student-muted);
  --em-surface: var(--student-surface);
  --em-border: var(--student-border);
  --em-shadow: var(--portal-shadow);
  --em-hover: var(--student-hover);
  --em-primary: var(--student-accent);
  --em-primary-soft: var(--student-accent-soft);
  --em-danger: var(--status-fail-color);
  --em-success: var(--status-success-color);
  --em-radius: var(--portal-radius);
  --em-radius-sm: 8px;
  max-width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
  min-height: 0;
  gap: var(--portal-gap);
  box-sizing: border-box;
  padding: var(--portal-gutter);
}

/* 筛选和汇总共用同一块背景，列表保留独立滚动区。 */
.execution-manage > .teacher-metrics {
  margin-bottom: calc(-1 * var(--portal-gap));
  border-radius: var(--em-radius) var(--em-radius) 0 0;
  border-bottom: 0;
  box-shadow: none;
}

.manage-header {
  background: var(--em-surface);
  border: 1px solid var(--em-border);
  border-radius: 0 0 var(--em-radius) var(--em-radius);
  padding: 12px 20px 16px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.manage-header__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.manage-header__top h2 { margin: 0; font-size: 16px; }
.header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.manage-header__filters {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.header-actions :deep(.el-button + .el-button),
.manage-header__filters :deep(.el-button + .el-button) { margin-left: 0; }
.header-filter {
  flex: 1 1 130px;
  width: 140px;
}

.header-filter--short {
  flex: .7 1 96px;
  width: 100px;
}

.header-filter--search {
  flex: 1.3 1 175px;
  width: 180px;
}

.header-filter--query,
.header-filter--reset {
  flex-shrink: 0;
}

/* ═══ Main Layout ═══ */

.manage-main {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 14px;
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

.manage-main.has-detail { grid-template-columns: minmax(0, 1fr) minmax(365px, 44%); }
.manage-left {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
}

/* ═══ Table ═══ */

.table-card {
  container: records / inline-size;
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--em-surface);
  border-radius: var(--em-radius);
  border: 1px solid var(--em-border);
  box-shadow: var(--em-shadow);
  padding: 0 0 12px;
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
  font-size: 13px;
  color: var(--em-muted);
  background: var(--panel-bg);
  letter-spacing: 0.02em;
  border-bottom: 1px solid var(--em-border);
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

.table-card :deep(.is-selected-trace) {
  --el-table-tr-bg-color: var(--student-accent-soft);
}

/* Status badge */

.status-badge {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
}
.status-badge--success { color: var(--em-success); }
.status-badge--danger { color: var(--em-danger); }
.status-badge--primary { color: var(--status-running-color); }
.status-badge--info { color: var(--em-muted); }
.status-badge__dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: currentColor;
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
  font-family: var(--font-mono);
}

.mono-text--bold {
  font-weight: 600;
}

.pagination {
  margin: 12px 14px 0;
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

.back-to-list {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  align-self: start;
  padding: 14px;
  border: 0;
  background: transparent;
  color: var(--student-accent);
  cursor: pointer;
  font: 600 14px var(--font-body);
}
@container records (max-width: 790px) {
  .data-table { display: none; }
  .pagination { margin-inline: 0; flex-wrap: wrap; gap: 10px 0; justify-content: center; }
  .pagination :deep(.el-pagination__sizes) { margin-left: 0; }
}
@media (min-width: 861px) and (max-height: 720px) {
  .execution-manage:not(.has-selection) { min-height: 640px; }
}
@media (max-width: 1080px) {
  .manage-main.has-detail { grid-template-columns: minmax(0, 1fr); }
  .manage-main.has-detail .manage-left { display: none; }
}
@media (max-width: 860px) {
  .manage-main {
    grid-template-columns: 1fr;
    grid-template-rows: minmax(0, 1fr);
  }

  .manage-header__top { flex-direction: row; align-items: center; }
  .manage-header__filters { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .header-filter, .header-filter--short, .header-filter--search { width: 100%; min-width: 0; }
  .header-filter--search { grid-column: 1 / -1; }
  .pagination { overflow-x: auto; }
  .header-filter--reset { background: var(--student-hover); }
  .manage-header { padding: 14px; }
  .table-card { padding: 0 10px 12px; }
  .execution-manage.has-selection > :is(.manage-header, .teacher-metrics) { display: none; }
  .execution-manage.has-selection { height: 100%; }
  .execution-manage { height: auto; }
  .detail-panel { min-height: 0; }
  .manage-header__top { flex-wrap: wrap; }
}

.record-link { border: 0; background: transparent; min-height: 32px; color: var(--student-accent); cursor: pointer; text-align: left; padding: 0; }
</style>
