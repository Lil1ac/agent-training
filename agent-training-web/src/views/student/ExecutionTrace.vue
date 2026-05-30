<template>
  <div class="execution-trace">
    <!-- Compact Header -->
    <div class="trace-header">
      <div class="trace-header__top">
        <ExecutionTraceDashboard :stats="dashboardStats" />
        <div class="trace-header__actions">
          <el-button :loading="loading" size="small" text @click="loadTraces">
            <el-icon><Refresh /></el-icon>
          </el-button>
          <el-button
            :disabled="selectedTraces.length !== 2"
            size="small"
            plain
            @click="openCompareInPanel"
          >
            对比
          </el-button>
          <el-button
            :disabled="selectedTraces.length === 0"
            size="small"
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
          :feedback="filters.feedback"
          :execution-mode="filters.executionMode"
          @update:keyword="searchQuery = $event"
          @update:taskId="filters.taskId = $event"
          @update:status="filters.status = $event"
          @update:feedback="filters.feedback = $event"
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
          <el-empty v-else-if="!loading && traces.length === 0" :description="emptyDescription" :image-size="72" class="trace-table-panel__empty" />
          <template v-else>
            <div class="trace-table-panel__meta">
              <span>共 <strong>{{ total > 0 ? total : traces.length }}</strong> 条记录</span>
              <span v-if="selectedTraceIds.size > 0" class="trace-table-panel__selected">已选 <strong>{{ selectedTraceIds.size }}</strong> 条</span>
            </div>
            <el-table
              ref="traceTableRef"
              :data="sortedTraces"
              class="trace-table"
              stripe
              @row-click="(row: ExecutionTrace) => viewTrace(row)"
              @selection-change="onTableSelectionChange"
            >
              <el-table-column type="selection" width="44" :selectable="(row: ExecutionTrace) => selectedTraceIds.size < 2 || selectedTraceIds.has(row.id)" />
              <el-table-column label="任务 / 状态" min-width="148">
                <template #default="{ row }">
                  <div class="table-cell-task">
                    <span class="status-dot" :class="'status-dot--' + getStatusTagType(row.status)" />
                    <span class="table-cell-task__name">{{ getTaskDisplayName(row) }}</span>
                  </div>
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
              <el-table-column label="评价" width="72" align="center">
                <template #default="{ row }">
                  <span class="table-cell-feedback">{{ feedbackIcon(row.feedback) }}</span>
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

      <!-- Right: Detail / Compare Panel -->
      <aside class="trace-side-panel">
        <template v-if="selectedTraces.length === 2">
          <div class="trace-side-panel__body">
            <TraceComparePanels
              :traces="[selectedTraces[0], selectedTraces[1]]"
              :get-task-display-name="(t) => getTaskDisplayName(t)"
              :get-status-type="getStatusTagType"
              :status-label="traceStatusLabel"
              @export-report="exportReport"
            />
          </div>
        </template>
        <template v-else-if="currentTrace">
          <div class="trace-side-panel__body">
            <ExecutionDetailPanel
              v-if="hasNodeSteps(currentTrace)"
              :trace="currentTrace"
              :task-name="currentTrace ? getTaskDisplayName(currentTrace) : undefined"
              :feedback-loading="feedbackLoading"
              @fill-inputs-from-trace="reRunTrace"
              @set-feedback="(_id, fb) => setFeedback(fb)"
              @set-bad-case-tag="setBadCaseTag"
            />
            <TraceDetailFallback
              v-else
              :trace="currentTrace"
              :task-name="currentTrace ? getTaskDisplayName(currentTrace) : undefined"
              :feedback-loading="feedbackLoading"
              @fill-inputs-from-trace="reRunTrace"
              @set-feedback="(_id, fb) => setFeedback(fb)"
              @set-bad-case-tag="setBadCaseTag"
            />
          </div>
          <div class="trace-side-panel__footer">
            <el-button size="small" @click="copyRunId">复制运行 ID</el-button>
            <el-button size="small" type="primary" @click="goToTraining">去该任务实训</el-button>
          </div>
        </template>
        <div v-else class="trace-side-panel__empty">
          <div class="empty-icon-box">
            <el-icon :size="36"><Mouse /></el-icon>
          </div>
          <p class="empty-title">点击行查看详情</p>
          <p class="empty-hint">勾选两条记录可左右对比 Input / Output / Token 差异</p>
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, onMounted, watch, nextTick } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { Mouse, Refresh } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import useAuth from '@/composables/useAuth'
import executionTraceApi from '@/api/executionTraceApi'
import type { DashboardStatsResponse } from '@/api/executionTraceApi'
import taskApi from '@/api/taskApi'
import type { ExecutionTrace } from '@/api/types'
import type { Task } from '@/api/types'
import { formatDurationMs, formatDateTime, traceStatusLabel, traceInputPreview, getStatusTagType } from '@/utils/executionTraceFormat'
import { getSummaryFromParsedLogs, hasNodeSteps } from '@/utils/executionTraceParse'
import { exportReportToFile } from '@/components/experiment-analysis/shared/executionTraceExport'
import Pagination from '@/components/common/Pagination.vue'
import ExecutionTraceDashboard from '@/components/execution-trace/ExecutionTraceDashboard.vue'
import ExecutionTraceSidebar from '@/components/execution-trace/ExecutionTraceSidebar.vue'
import TraceComparePanels from '@/components/execution-trace/TraceComparePanels.vue'
import ExecutionDetailPanel from '@/components/experiment-analysis/ExecutionDetailPanel.vue'
import TraceDetailFallback from '@/components/experiment-analysis/TraceDetailFallback.vue'

const router = useRouter()
const route = useRoute()
const { user } = useAuth()
const currentUserId = computed(() => user.value?.id || '')

const loading = ref(false)
const traces = ref<ExecutionTrace[]>([])
const searchQuery = ref('')
const filters = ref({ status: '', taskId: '', feedback: '', executionMode: '' })
const currentPage = ref(1)
const pageSize = ref(16)
const total = ref(0)
const dashboardStats = ref<DashboardStatsResponse | null>(null)

const taskList = ref<Task[]>([])
const taskMap = ref<Record<string, string>>({})

const currentTrace = ref<ExecutionTrace | null>(null)
const traceTableRef = ref<InstanceType<typeof import('element-plus').ElTable> | null>(null)
const selectedTraceIds = ref<Set<string>>(new Set())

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

function feedbackIcon(feedback: string | undefined | null): string {
  if (feedback === 'satisfied') return '满意'
  if (feedback === 'unsatisfied') return '不满意'
  return '-'
}

const selectedTraces = computed(() => {
  const ids = selectedTraceIds.value
  if (ids.size === 0) return []
  return traces.value.filter((t) => ids.has(t.id))
})

function onTableSelectionChange(rows: ExecutionTrace[]) {
  if (rows.length > 2) {
    const keep = rows.slice(0, 2)
    nextTick(() => {
      traceTableRef.value?.toggleRowSelection(keep[0], true)
      traceTableRef.value?.toggleRowSelection(keep[1], true)
    })
    selectedTraceIds.value = new Set(keep.map((r) => r.id))
  } else {
    selectedTraceIds.value = new Set(rows.map((r) => r.id))
  }
}

function syncTableSelection() {
  nextTick(() => {
    const table = traceTableRef.value
    if (!table) return
    const ids = selectedTraceIds.value
    const list = sortedTraces.value
    list.forEach((row) => {
      table.toggleRowSelection(row, ids.has(row.id))
    })
  })
}

function openCompareInPanel() {
  if (selectedTraces.value.length !== 2) return
  currentTrace.value = null
}

function exportReport() {
  exportReportToFile(selectedTraces.value, runIdShort)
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
      ...(filters.value.feedback ? { feedback: filters.value.feedback } : {}),
      ...(filters.value.executionMode ? { executionMode: filters.value.executionMode } : {})
    }
    const res = await executionTraceApi.getExecutionTraceList(params)
    traces.value = res?.items ?? []
    total.value = typeof res?.total === 'number' && res.total >= 0 ? res.total : 0
    selectedTraceIds.value = new Set()
    nextTick(() => applyTraceIdFromQuery())
  } catch (error) {
    console.error('加载执行记录失败', error)
    ElMessage.error('加载执行记录失败')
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
  !!(searchQuery.value?.trim() || filters.value.status || filters.value.taskId || filters.value.feedback || filters.value.executionMode)
)

const emptyDescription = computed(() =>
  hasActiveFilters.value ? '未找到匹配的记录，可尝试调整筛选条件' : '完成一次编排运行后，记录会出现在这里'
)

const viewTrace = async (trace: ExecutionTrace) => {
  selectedTraceIds.value = new Set()
  syncTableSelection()
  try {
    const fullTrace = await executionTraceApi.getExecutionTraceById(trace.id)
    currentTrace.value = fullTrace
  } catch {
    currentTrace.value = trace
  }
}

const copyRunId = async () => {
  if (!currentTrace.value) return
  const id = currentTrace.value.runId || currentTrace.value.executionId || currentTrace.value.id || ''
  try {
    await navigator.clipboard.writeText(String(id))
    ElMessage.success('已复制 Run ID')
  } catch {
    ElMessage.error('复制失败')
  }
}

const goToTraining = () => {
  if (!currentTrace.value?.taskId) return
  router.push({ name: 'learning-training-mode', params: { taskId: currentTrace.value.taskId } })
  currentTrace.value = null
}

const feedbackLoading = ref(false)
async function setFeedback(value: 'satisfied' | 'unsatisfied') {
  if (!currentTrace.value?.id) return
  feedbackLoading.value = true
  try {
    const next = currentTrace.value.feedback === value ? null : value
    await executionTraceApi.updateFeedback(currentTrace.value.id, next)
    if (currentTrace.value) currentTrace.value.feedback = next ?? undefined
    ElMessage.success(next ? '已记录评价' : '已取消评价')
  } catch (e) {
    ElMessage.error('评价失败')
  } finally {
    feedbackLoading.value = false
  }
}

async function setBadCaseTag(_traceId: string, badCaseTag: string | null) {
  if (!currentTrace.value?.id) return
  try {
    await executionTraceApi.updateBadCaseTag(currentTrace.value.id, badCaseTag)
    if (currentTrace.value) currentTrace.value.badCaseTag = badCaseTag ?? undefined
    ElMessage.success(badCaseTag ? '已记录失败原因' : '已清除失败原因')
  } catch (e) {
    ElMessage.error('更新失败')
  }
}

function reRunTrace() {
  const t = currentTrace.value
  if (!t?.taskId) return
  const mode = (t.executionMode || '').toUpperCase()
  const state = { reRunInputs: t.inputs }
  if (mode === 'STANDARD') {
    router.push({ name: 'learning-training-standard', params: { taskId: t.taskId }, state })
  } else {
    router.push({ name: 'learning-training-experiment', params: { taskId: t.taskId }, state })
  }
  currentTrace.value = null
}

const onPageChange = (val: number) => {
  currentPage.value = val
  loadTraces()
}

async function applyTraceIdFromQuery() {
  const traceId = route.query.traceId as string | undefined
  if (!traceId) return
  const found = traces.value.find((t) => t.id === traceId)
  if (found) {
    if (found.taskId) await ensureTaskNameInMap(found.taskId)
    currentTrace.value = found
    selectedTraceIds.value = new Set()
    syncTableSelection()
    nextTick(() => {
      const idx = sortedTraces.value.findIndex((t) => t.id === traceId)
      if (idx >= 0 && traceTableRef.value?.$el) {
        const row = traceTableRef.value.$el.querySelectorAll('tbody tr')[idx] as HTMLElement | undefined
        row?.scrollIntoView({ block: 'nearest', behavior: 'smooth' })
      }
    })
    return
  }
  try {
    const t = await executionTraceApi.getExecutionTraceById(traceId)
    if (t) {
      if (t.taskId) await ensureTaskNameInMap(t.taskId)
      currentTrace.value = t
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
  () => {
    void applyTraceIdFromQuery()
  }
)
</script>

<style scoped>
.execution-trace {
  --et-text: var(--text-color);
  --et-muted: var(--text-color-secondary);
  --et-surface: var(--card-bg);
  --et-border: var(--card-border);
  --et-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
  --et-hover: var(--panel-hover);
  --et-primary: var(--el-color-primary);
  --et-primary-soft: var(--primary-light);
  --et-radius: 10px;
  --et-radius-sm: 8px;
  height: 100%;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  min-height: 0;
  gap: 12px;
}

/* ═══ Header ═══ */

.trace-header {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 8px 14px;
  background: var(--et-surface);
  border-radius: var(--et-radius-sm);
  border: 1px solid var(--et-border);
  box-shadow: var(--et-shadow);
  flex-shrink: 0;
}

.trace-header__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.trace-header__actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

/* ═══ Main Layout ═══ */

.trace-main {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(350px, 38%);
  gap: 14px;
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

.trace-main__left {
  display: flex;
  flex-direction: column;
  min-height: 0;
  min-width: 0;
}

/* ═══ Table Panel ═══ */

.trace-table-panel {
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

/* Status dot */

.status-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex-shrink: 0;
}

.status-dot--success { background: var(--status-success-color); }
.status-dot--danger { background: var(--status-fail-color); }
.status-dot--primary { background: var(--status-running-color); }
.status-dot--info { background: var(--status-default-color); }

/* Table cell: task */

.table-cell-task {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.table-cell-task__name {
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
  background: var(--status-running-bg);
}

.mini-bar {
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  background: var(--et-primary);
  border-radius: 6px;
  min-width: 2px;
  transition: width 0.3s ease;
}

.mini-bar--duration {
  background: var(--panel-accent);
}

.mini-bar-label {
  position: relative;
  z-index: 1;
  font-size: 12px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  padding: 0 7px;
  line-height: 22px;
  font-weight: 600;
  color: var(--et-text);
}

/* Feedback */

.table-cell-feedback {
  font-size: 12px;
  color: var(--et-muted);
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

/* Empty state */

.trace-side-panel__empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 40px 24px;
  text-align: center;
}

.empty-icon-box {
  width: 72px;
  height: 72px;
  border-radius: 16px;
  background: var(--panel-bg);
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--et-muted);
  opacity: 0.45;
  margin-bottom: 4px;
}

.empty-title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--et-text);
}

.empty-hint {
  margin: 0;
  font-size: 12px;
  color: var(--et-muted);
  max-width: 240px;
  line-height: 1.5;
}

/* ═══ Responsive ═══ */

@media (max-width: 1200px) {
  .trace-main {
    grid-template-columns: minmax(0, 1fr) minmax(320px, 36%);
  }
}

@media (max-width: 960px) {
  .trace-main {
    grid-template-columns: 1fr;
    grid-template-rows: 1fr auto;
  }

  .trace-side-panel {
    min-height: 340px;
    max-height: 55vh;
  }
}
</style>
