<template>
  <div class="execution-trace" :class="{ 'has-detail': currentTrace }">
    <!-- Compact Header -->
    <div class="trace-header">
      <div class="trace-header__top">
        <h1>运行记录</h1>
        <ExecutionTraceDashboard :stats="dashboardStats" />
        <div class="trace-header__actions">
          <el-button :loading="loading" text aria-label="刷新运行记录" title="刷新运行记录" @click="loadTraces">
            <el-icon><Refresh /></el-icon>
          </el-button>
          <el-button
            :disabled="!currentTrace"
            type="primary"
            @click="exportReport"
          >
            导出报告
          </el-button>
        </div>
      </div>
      <div class="trace-header__filters">
        <ExecutionTraceSidebar
          inline
          :task-list="taskList"
          :keyword="searchQuery"
          :task-id="filters.taskId"
          :status="filters.status"
          :execution-mode="filters.executionMode"
          @update:keyword="searchQuery = $event"
          @update:taskId="filters.taskId = $event"
          @update:status="filters.status = $event"
          @update:executionMode="filters.executionMode = $event"
          @filter="onFilterChange"
        />
      </div>
    </div>

    <!-- Main Content -->
    <div class="trace-main">
      <!-- Left: Table -->
      <div class="trace-main__left">
        <div v-loading="loading" class="trace-table-panel">
          <el-empty v-if="!currentUserId" description="请先登录后查看编排运行记录" :image-size="72" class="trace-table-panel__empty" />
          <el-empty v-else-if="loadFailed" description="暂时无法加载运行记录" :image-size="72" class="trace-table-panel__empty">
            <el-button @click="loadTraces">重新加载</el-button>
          </el-empty>
          <el-empty v-else-if="!loading && traces.length === 0" :description="emptyDescription" :image-size="72" class="trace-table-panel__empty" />
          <template v-else>
            <div class="trace-table-panel__meta">
              <span>共 <strong>{{ total > 0 ? total : traces.length }}</strong> 条记录</span>
            </div>
            <CompactTraceList :rows="sortedTraces" :selected="currentTrace?.id" @select="viewTrace">
              <template #task="{ row }">{{ getTaskDisplayName(row) }}</template>
              <template #summary="{ row }">{{ experimentSnippet(row) }}</template>
              <template #metric="{ row }">{{ totalTokens(row) }} Token</template>
            </CompactTraceList>
            <el-table
              :data="sortedTraces"
              class="trace-table"
              row-key="id"
              :row-class-name="({ row }: { row: ExecutionTrace }) => row.id === currentTrace?.id ? 'is-selected-trace' : ''"
              @row-click="(row: ExecutionTrace) => viewTrace(row)"
            >
              <el-table-column label="任务 / 状态" min-width="148">
                <template #default="{ row }">
                  <button type="button" class="table-cell-task" :aria-pressed="currentTrace?.id === row.id" @click.stop="viewTrace(row)">
                    <span class="table-cell-task__name">{{ getTaskDisplayName(row) }}</span>
                    <span class="trace-status" :class="'trace-status--' + getStatusTagType(row.status)">{{ traceStatusLabel(row.status) }}</span>
                  </button>
                </template>
              </el-table-column>
              <el-table-column label="输入摘要" min-width="160">
                <template #default="{ row }">
                  <span class="table-cell-snippet">{{ experimentSnippet(row) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="Token" width="104">
                <template #default="{ row }">
                  <div class="mini-bar-wrap">
                    <div class="mini-bar" :style="{ width: tokenBarWidth(row) + '%' }" />
                    <span class="mini-bar-label">{{ totalTokens(row) }}</span>
                  </div>
                </template>
              </el-table-column>
              <el-table-column label="耗时" width="104">
                <template #default="{ row }">
                  <div class="mini-bar-wrap mini-bar-wrap--duration">
                    <div class="mini-bar mini-bar--duration" :style="{ width: durationBarWidth(row) + '%' }" />
                    <span class="mini-bar-label">{{ formatDurationMs(row.durationMs) }}</span>
                  </div>
                </template>
              </el-table-column>
              <el-table-column label="时间" width="162">
                <template #default="{ row }">
                  {{ formatDateTime(row.createdAt) }}
                </template>
              </el-table-column>
              <el-table-column label="操作" width="70" fixed="right">
                <template #default="{ row }">
                  <el-button link type="primary" size="small" @click.stop="viewTrace(row)">查看</el-button>
                </template>
              </el-table-column>
            </el-table>
          </template>
        </div>
        <div class="trace-pagination" v-if="total > 0 || traces.length > 0">
          <Pagination
            :total="total > 0 ? total : traces.length"
            :current-page="currentPage"
            :page-size="pageSize"
            layout="prev, pager, next"
            @update:current-page="onPageChange"
          />
        </div>
      </div>

      <!-- Right: Detail Panel -->
      <aside v-if="currentTrace" class="trace-side-panel" aria-label="运行详情">
        <button class="trace-return" type="button" @click="closeDetail">
          <el-icon><ArrowLeft /></el-icon>返回运行记录
        </button>
        <div class="trace-side-panel__body">
          <ExecutionDetailPanel
            v-if="hasNodeSteps(currentTrace)"
            :trace="currentTrace"
            :task-name="getTaskDisplayName(currentTrace)"
          />
          <TraceDetailFallback
            v-else
            :trace="currentTrace"
            :task-name="getTaskDisplayName(currentTrace)"
          />
        </div>
        <div class="trace-side-panel__footer">
          <el-button class="mobile-export" @click="exportReport">导出报告</el-button>
          <el-button type="primary" @click="goToTraining">去该任务实训</el-button>
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, onMounted, watch, nextTick } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ArrowLeft, Refresh } from '@element-plus/icons-vue'
import useAuth from '@/composables/useAuth'
import executionTraceApi from '@/api/executionTraceApi'
import type { DashboardStatsResponse } from '@/api/executionTraceApi'
import taskApi from '@/api/taskApi'
import type { ExecutionTrace } from '@/api/types'
import type { Task } from '@/api/types'
import { formatDurationMs, formatDateTime, traceInputPreview, traceStatusLabel, getStatusTagType } from '@/utils/executionTraceFormat'
import { getSummaryFromParsedLogs, hasNodeSteps } from '@/utils/executionTraceParse'
import { exportReportToFile } from '@/components/experiment-analysis/shared/executionTraceExport'
import Pagination from '@/components/common/Pagination.vue'
import CompactTraceList from '@/components/execution-trace/CompactTraceList.vue'
import ExecutionTraceDashboard from '@/components/execution-trace/ExecutionTraceDashboard.vue'
import ExecutionTraceSidebar from '@/components/execution-trace/ExecutionTraceSidebar.vue'
import ExecutionDetailPanel from '@/components/experiment-analysis/ExecutionDetailPanel.vue'
import TraceDetailFallback from '@/components/experiment-analysis/TraceDetailFallback.vue'

const router = useRouter()
const route = useRoute()
const { user } = useAuth()
const currentUserId = computed(() => user.value?.id || '')

const loading = ref(false)
const loadFailed = ref(false)
const traces = ref<ExecutionTrace[]>([])
const searchQuery = ref('')
const filters = ref({ status: '', taskId: '', executionMode: '' })
const currentPage = ref(1)
const pageSize = ref(16)
const total = ref(0)
const dashboardStats = ref<DashboardStatsResponse | null>(null)

const taskList = ref<Task[]>([])
const taskMap = ref<Record<string, string>>({})

const currentTrace = ref<ExecutionTrace | null>(null)

const loadTasks = async () => {
  try {
    const list = await taskApi.getAllTasks()
    taskList.value = list ?? []
    const map: Record<string, string> = {}
    for (const t of taskList.value) {
      map[t.id] = t.name ?? t.id
    }
    taskMap.value = map
  } catch (e) {
    console.error('加载任务列表失败', e)
  }
}

function totalTokens(trace: ExecutionTrace): string {
  const n = totalTokensNumber(trace)
  return n >= 0 ? String(n) : '-'
}

function totalTokensNumber(trace: ExecutionTrace): number {
  if (trace.totalTokens != null) return trace.totalTokens
  const summary = getSummaryFromParsedLogs(trace.parsedLogs)
  const t = summary?.total_tokens
  return t != null ? Number(t) : -1
}

function experimentSnippet(trace: ExecutionTrace): string {
  if (trace.inputPreview) return trace.inputPreview.length <= 50 ? trace.inputPreview : trace.inputPreview.slice(0, 50) + '…'
  return traceInputPreview(trace, 50)
}

const maxTokensOnPage = computed(() => {
  if (traces.value.length === 0) return 1
  const nums = traces.value.map(totalTokensNumber).filter((n) => n >= 0)
  return Math.max(1, ...nums)
})

const maxDurationOnPage = computed(() => {
  if (traces.value.length === 0) return 1
  const nums = traces.value.map((t) => t.durationMs ?? 0).filter((n) => n > 0)
  return Math.max(1, ...nums)
})

function tokenBarWidth(trace: ExecutionTrace): number {
  const n = totalTokensNumber(trace)
  if (n < 0) return 0
  return Math.min(100, (n / maxTokensOnPage.value) * 100)
}

function durationBarWidth(trace: ExecutionTrace): number {
  const ms = trace.durationMs ?? 0
  if (ms <= 0) return 0
  return Math.min(100, (ms / maxDurationOnPage.value) * 100)
}

function exportReport() {
  if (!currentTrace.value) return
  exportReportToFile([currentTrace.value], runIdShort)
}

const loadDashboardStats = async () => {
  if (!currentUserId.value) {
    dashboardStats.value = null
    return
  }
  try {
    const res = await executionTraceApi.getDashboardStats({
      userId: currentUserId.value,
      ...(filters.value.taskId ? { taskId: filters.value.taskId } : {})
    })
    dashboardStats.value = res
  } catch (e) {
    console.error('加载 Dashboard 统计失败', e)
    dashboardStats.value = null
  }
}

const loadTraces = async () => {
  loadFailed.value = false
  if (!currentUserId.value) {
    traces.value = []
    total.value = 0
    return
  }
  loading.value = true
  try {
    const params = {
      userId: currentUserId.value,
      page: currentPage.value,
      size: pageSize.value,
      ...(searchQuery.value?.trim() ? { keyword: searchQuery.value.trim() } : {}),
      ...(filters.value.status ? { status: filters.value.status } : {}),
      ...(filters.value.taskId ? { taskId: filters.value.taskId } : {}),
      ...(filters.value.executionMode ? { executionMode: filters.value.executionMode } : {})
    }
    const res = await executionTraceApi.getExecutionTraceList(params)
    traces.value = res?.items ?? []
    total.value = typeof res?.total === 'number' && res.total >= 0 ? res.total : 0
    nextTick(() => applyTraceIdFromQuery())
  } catch (error) {
    console.error('加载执行记录失败', error)
    loadFailed.value = true
    traces.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

const onFilterChange = () => {
  currentPage.value = 1
  loadTraces()
}

const runIdShort = (trace: ExecutionTrace) =>
  trace.runIdShort || (trace.runId || trace.executionId || trace.id || '').toString().substring(0, 8) || 'N/A'

async function ensureTaskNameInMap(taskId: string | undefined) {
  if (!taskId || taskMap.value[taskId]) return
  try {
    const task = await taskApi.getTaskById(taskId)
    if (task?.name) taskMap.value = { ...taskMap.value, [taskId]: task.name }
  } catch {
    /* ignore */
  }
}

function getTaskDisplayName(trace: ExecutionTrace): string {
  const name = trace?.taskId ? taskMap.value[trace.taskId] : undefined
  return name || '未知任务'
}

const sortedTraces = computed(() => [...traces.value])

const hasActiveFilters = computed(() =>
  !!(searchQuery.value?.trim() || filters.value.status || filters.value.taskId || filters.value.executionMode)
)

const emptyDescription = computed(() =>
  hasActiveFilters.value ? '未找到匹配的记录，可尝试调整筛选条件' : '完成一次编排运行后，记录会出现在这里'
)

// 详情栏切换速度可能快于接口响应，旧请求不能覆盖用户最后一次选择。
let detailRequest = 0
const viewTrace = async (trace: ExecutionTrace) => {
  const request = ++detailRequest
  try {
    const fullTrace = await executionTraceApi.getExecutionTraceById(trace.id)
    if (request === detailRequest) currentTrace.value = fullTrace
  } catch {
    if (request === detailRequest) currentTrace.value = trace
  }
}

function closeDetail() {
  detailRequest++
  currentTrace.value = null
  if (route.query.traceId) {
    void router.replace({ query: { ...route.query, traceId: undefined } })
  }
}

const goToTraining = () => {
  if (!currentTrace.value?.taskId) return
  router.push({ name: 'learning-training-mode', params: { taskId: currentTrace.value.taskId } })
  currentTrace.value = null
}

const onPageChange = (val: number) => {
  currentPage.value = val
  loadTraces()
}

async function applyTraceIdFromQuery() {
  const traceId = route.query.traceId as string | undefined
  if (!traceId) return
  const request = ++detailRequest
  const found = traces.value.find((t) => t.id === traceId)
  if (found) {
    if (found.taskId) await ensureTaskNameInMap(found.taskId)
    // 补查任务名时可能已关闭详情，或切换到另一条通知。
    if (request !== detailRequest || route.query.traceId !== traceId) return
    // 分页列表只有摘要，从通知进入时同样读取节点输入输出和完整轨迹。
    await viewTrace(found)
    nextTick(() => {
      if (currentTrace.value?.id !== traceId) return
      const idx = sortedTraces.value.findIndex((t) => t.id === traceId)
      const table = document.querySelector('.trace-table') as HTMLElement | null
      if (idx >= 0 && table) {
        const row = table.querySelectorAll('tbody tr')[idx] as HTMLElement | undefined
        row?.scrollIntoView({ block: 'nearest', behavior: 'smooth' })
      }
    })
    return
  }
  try {
    const t = await executionTraceApi.getExecutionTraceById(traceId)
    if (t) {
      if (t.taskId) await ensureTaskNameInMap(t.taskId)
      if (request === detailRequest && route.query.traceId === traceId) currentTrace.value = t
    }
  } catch {
    /* ignore */
  }
}

onMounted(() => {
  loadTasks()
  loadTraces()
  loadDashboardStats()
})

watch(currentUserId, () => {
  loadTraces()
  loadDashboardStats()
})

watch(
  () => [filters.value.taskId],
  () => {
    loadDashboardStats()
  }
)

watch(
  () => route.query.traceId as string | undefined,
  (traceId) => {
    if (traceId) void applyTraceIdFromQuery()
    else closeDetail()
  }
)
</script>

<style scoped>
.execution-trace {
  --et-text: var(--student-text);
  --et-muted: var(--student-muted);
  --et-surface: var(--student-surface);
  --et-border: var(--student-border);
  --et-shadow: var(--portal-shadow);
  --et-hover: var(--panel-hover);
  --et-primary: var(--student-accent);
  --et-primary-soft: var(--student-accent-soft);
  --et-radius: var(--portal-radius);
  --et-radius-sm: 8px;
  height: 100%;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  min-height: 0;
  gap: var(--portal-gap);
}

/* ═══ Header ═══ */

.trace-header {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 18px 22px;
  background: var(--et-surface);
  border-radius: var(--et-radius);
  border: 1px solid var(--et-border);
  box-shadow: var(--et-shadow);
  flex-shrink: 0;
}

.trace-header__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: clamp(16px, 2.6vw, 46px);
  flex-wrap: wrap;
}

.trace-header__top h1 { margin: 0; font-size: clamp(20px,2vw,26px); color: var(--et-text); }
.trace-header__actions { margin-left: auto; }
.trace-header__filters { padding-top: 14px; border-top: 1px solid var(--portal-line); }
.trace-return { display: inline-flex; align-items: center; gap: 6px; align-self: flex-start; margin: 6px; padding: 8px; border: 0; border-radius: 8px; background: transparent; color: var(--student-accent); font: 600 14px var(--font-body); cursor: pointer; }
.mobile-export { display: none; }

.trace-header__actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

/* ═══ Main Layout ═══ */

.trace-main {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 14px;
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

.has-detail .trace-main { grid-template-columns: minmax(0, 1fr) minmax(365px, 44%); }
.trace-main__left {
  display: flex;
  flex-direction: column;
  min-height: 0;
  min-width: 0;
}

/* ═══ Table Panel ═══ */

.trace-table-panel {
  container: records / inline-size;
  flex: 1;
  min-height: 0;
  overflow: auto;
  background: var(--et-surface);
  border-radius: var(--et-radius);
  border: 1px solid var(--et-border);
  box-shadow: var(--et-shadow);
  padding: 14px 18px;
}

.trace-table-panel__empty {
  padding: 48px 0;
}

.trace-table-panel__meta {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
  font-size: 13px;
  color: var(--et-muted);
}

.trace-table-panel__meta strong {
  color: var(--et-text);
  font-weight: 650;
}

.trace-table-panel__selected {
  color: var(--et-primary);
}

.trace-table {
  width: 100%;
}

.trace-table-panel :deep(.el-table) {
  background: transparent;
}

.trace-table-panel :deep(.el-table__row) {
  cursor: pointer;
  transition: background-color 0.15s ease;
}

.trace-table-panel :deep(.el-table__row:hover > td.el-table__cell) {
  background: var(--et-hover);
}

.trace-table-panel :deep(.el-table th.el-table__cell) {
  background: var(--panel-bg);
  color: var(--et-muted);
  font-weight: 650;
  font-size: 12px;
  border-bottom: 2px solid var(--et-border);
}

.trace-table-panel :deep(.el-table td.el-table__cell) {
  border-bottom-color: var(--et-border);
}

.table-cell-task {
  display: grid; grid-template-columns: minmax(0,1fr); justify-items: start; gap: 4px; max-width: 100%; min-width: 0;
  padding: 2px 0; background: transparent; border: 0; text-align: start; cursor: pointer; font: inherit;
}
.trace-status { display: inline-flex; padding: 1px 6px; border-radius: 5px; font-size: 11px; line-height: 1.5; color: var(--student-muted); background: var(--status-default-bg); }
.trace-status--success { color: var(--status-success-color); background: var(--status-success-bg); }
.trace-status--danger { color: var(--status-fail-color); background: var(--status-fail-bg); }
.trace-status--primary { color: var(--status-running-color); background: var(--status-running-bg); }
.trace-table-panel :deep(.is-selected-trace) { --el-table-tr-bg-color: var(--student-accent-soft); }
.table-cell-task__name {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 600;
  color: var(--et-text);
}

/* Table cell: snippet */

.table-cell-snippet {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
  color: var(--et-muted);
}

/* Mini bar */

.mini-bar-wrap {
  position: relative;
  height: 22px;
  background: var(--et-primary-soft);
  border-radius: 6px;
  overflow: hidden;
}

.mini-bar-wrap--duration {
  background: var(--status-success-bg);
}

.mini-bar {
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  background: var(--et-primary);
  border-radius: 6px;
  opacity: 0.22;
  transition: width 0.3s ease;
}

.mini-bar--duration {
  background: var(--portal-mint);
}

.mini-bar-label {
  position: relative;
  z-index: 1;
  font-size: 12px;
  font-family: var(--font-mono);
  padding: 0 7px;
  line-height: 22px;
  font-weight: 600;
  color: var(--et-text);
}

/* Pagination */

.trace-pagination {
  flex-shrink: 0;
  margin-top: 12px;
  padding: 10px 0 6px;
  display: flex;
  justify-content: center;
}

/* ═══ Side Panel ═══ */

.trace-side-panel {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
  background: var(--et-surface);
  border-radius: var(--et-radius);
  border: 1px solid var(--et-border);
  box-shadow: var(--et-shadow);
}

.trace-side-panel__body {
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

.trace-side-panel__body > :deep(*) {
  height: 100%;
  overflow: hidden;
}

.trace-side-panel__footer {
  flex-shrink: 0;
  padding: 12px 16px;
  border-top: 1px solid var(--et-border);
  background: var(--panel-bg);
  display: flex;
  gap: 10px;
  align-items: center;
}

@container records (max-width: 790px) {
  .trace-table { display: none; }
}
@media (max-width: 1080px) {
  .execution-trace.has-detail .trace-main { grid-template-columns: minmax(0, 1fr); }
  .execution-trace.has-detail .trace-main__left { display: none; }
}

@media (max-width: 660px) {
  .trace-header { padding: 14px; gap: 10px; }
  .trace-header__filters { padding-top: 10px; }
  .trace-table-panel { padding: 12px; }
  .trace-table-panel__meta { margin: 2px 6px 10px; }
  .mobile-export { display: inline-flex; }
  .trace-side-panel__footer { justify-content: space-between; }
  .trace-pagination { margin-top: 4px; }
  .trace-header__top { flex-wrap: wrap; gap: 10px; }
  .trace-header__top h1 { order: 0; }
  .trace-header__actions { order: 1; }
  .trace-header__top :deep(.dashboard-bar) { flex-basis: 100%; order: 2; }
  .execution-trace.has-detail .trace-header { display: none; }
}
</style>
