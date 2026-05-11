<template>
  <div class="execution-trace-container">
    <header class="trace-page-header">
      <div class="trace-header-top">
        <div class="header-actions">
          <el-button type="primary" :icon="Refresh" size="small" class="btn-icon" @click="loadTraces">刷新</el-button>
          <el-button
            :disabled="selectedTraces.length !== 2"
            size="small"
            class="btn-compare"
            @click="openCompareInPanel"
          >
            对比
          </el-button>
          <el-button
            :disabled="selectedTraces.length === 0"
            size="small"
            type="primary"
            plain
            class="btn-export"
            @click="exportReport"
          >
            导出报告
          </el-button>
        </div>
      </div>

      <div class="trace-header-compact-row">
        <div class="trace-header-stats">
          <ExecutionTraceDashboard :stats="dashboardStats" />
        </div>

        <div class="trace-header-filter">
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
    </header>

    <div class="trace-main">
      <div class="trace-center">
        <div v-loading="loading" class="trace-table-wrapper">
      <el-empty v-if="!currentUserId" description="请先登录后查看编排运行记录" :image-size="80" class="empty-state" />
      <el-empty v-else-if="!loading && traces.length === 0" :description="emptyDescription" :image-size="80" class="empty-state" />
      <el-table
        v-else
        ref="traceTableRef"
        :data="sortedTraces"
        class="trace-table"
        stripe
        @row-click="(row: ExecutionTrace) => viewTrace(row)"
        @selection-change="onTableSelectionChange"
      >
        <el-table-column type="selection" width="44" :reserve-selection="false" :selectable="(row: ExecutionTrace) => selectedTraceIds.size < 2 || selectedTraceIds.has(row.id)" />
        <el-table-column label="任务 / 状态" min-width="140">
          <template #default="{ row }">
            <span class="task-status-cell">
              <span class="status-dot" :class="getStatusClass(row.status)" />
              <span class="task-name-text">{{ getTaskDisplayName(row) }}</span>
            </span>
          </template>
        </el-table-column>
        <el-table-column label="输入摘要" min-width="160">
          <template #default="{ row }">
            <span class="snippet-text">{{ experimentSnippet(row) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="Token" width="100">
          <template #default="{ row }">
            <div class="mini-bar-wrap">
              <div class="mini-bar" :style="{ width: tokenBarWidth(row) + '%' }" />
              <span class="mini-bar-label">{{ totalTokens(row) }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="响应时间" width="100">
          <template #default="{ row }">
            <div class="mini-bar-wrap">
              <div class="mini-bar duration-bar" :style="{ width: durationBarWidth(row) + '%' }" />
              <span class="mini-bar-label">{{ formatDurationMs(row.durationMs) }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="评价" width="72">
          <template #default="{ row }">
            <span class="feedback-cell">{{ feedbackIcon(row.feedback) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="执行时间" width="168">
          <template #default="{ row }">
            {{ formatDateTime(row.createdAt) }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click.stop="viewTrace(row)">查看</el-button>
          </template>
        </el-table-column>
      </el-table>
        </div>
        <div class="pagination-container" v-if="total > 0 || traces.length > 0">
      <Pagination
        :total="total > 0 ? total : traces.length"
        :current-page="currentPage"
        :page-size="pageSize"
        layout="prev, pager, next"
        @update:current-page="onPageChange"
      />
        </div>
      </div>

      <aside class="trace-right-panel">
        <template v-if="selectedTraces.length === 2">
          <div class="right-panel-body right-panel-body--compare">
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
          <div class="right-panel-body">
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
          <div class="right-panel-footer">
            <el-button size="small" @click="copyRunId">复制运行 ID</el-button>
            <el-button size="small" type="primary" @click="goToTraining">去该任务实训</el-button>
          </div>
        </template>
        <div v-else class="right-panel-empty">
          <p>点击行查看详情</p>
          <p class="hint">勾选两条记录可左右对比 Input/Output/Token 差异</p>
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, onMounted, watch, nextTick } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { Refresh } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import useAuth from '@/composables/useAuth'
import executionTraceApi from '@/api/executionTraceApi'
import type { DashboardStatsResponse } from '@/api/executionTraceApi'
import taskApi from '@/api/taskApi'
import type { ExecutionTrace } from '@/api/types'
import type { Task } from '@/api/types'
import { formatDurationMs, formatDateTime, traceStatusLabel, traceInputPreview, getStatusTagType } from '@/utils/executionTraceFormat'
import { getSummaryFromParsedLogs, hasNodeSteps } from '@/utils/executionTraceParse'
import { exportReportToFile } from '@/composables/useExecutionTraceExport'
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
    /* 忽略单任务拉取失败 */
  }
}

/** 列表与详情展示用：优先任务名，无则显示「未知任务」 */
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

const getStatusClass = (status: string) => {
  const type = getStatusTagType(status)
  return {
    'status-success': type === 'success',
    'status-failed': type === 'danger',
    'status-running': type === 'primary'
  }
}

const onPageChange = (val: number) => {
  currentPage.value = val
  loadTraces()
}

/** 从 URL ?traceId= 定位到该条并自动展开详情（首页 / 我的统计跳转） */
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
    // 记录可能不存在或不在当前页，忽略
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
.execution-trace-container {
  --trace-text: var(--text-color);
  --trace-muted: var(--text-color-secondary);
  --trace-bg: var(--bg-color);
  --trace-surface: var(--card-bg);
  --trace-border: var(--card-border);
  --trace-shadow: var(--card-shadow);
  --trace-hover: var(--panel-hover);
  --trace-primary: var(--el-color-primary);
  --trace-primary-soft: var(--primary-light);
  --trace-accent: var(--panel-accent);
  --trace-accent-soft: var(--panel-accent-light);
  --trace-danger: var(--status-fail-color);
  --trace-danger-soft: var(--status-fail-bg);
  --trace-running: var(--status-running-color);
  --trace-radius: 8px;
  height: 100%;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  min-height: 0;
  background: var(--trace-bg);
}

.trace-page-header {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 8px;
  margin-bottom: 10px;
  padding: 10px 14px;
  background: var(--trace-surface);
  border-radius: var(--trace-radius);
  border: 1px solid var(--trace-border);
  box-shadow: var(--trace-shadow);
}

.trace-header-top {
  display: flex;
  align-items: flex-start;
  justify-content: flex-start;
  gap: 16px;
}

.trace-header-compact-row {
  display: grid;
  grid-template-columns: minmax(280px, 0.72fr) minmax(460px, 1.28fr);
  align-items: center;
  gap: 14px;
  padding-top: 8px;
  border-top: 1px solid var(--trace-border);
}

.trace-header-stats {
  min-width: 0;
}

.trace-header-filter {
  min-width: 0;
}

.header-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
  flex-shrink: 0;
}

.header-actions .btn-icon {
  flex-shrink: 0;
}

.header-actions .btn-compare,
.header-actions .btn-export {
  font-weight: 500;
}

.trace-main {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(340px, 38%);
  grid-template-rows: minmax(0, 1fr);
  gap: 20px;
  flex: 1;
  min-height: 0;
  align-content: start;
}

.trace-center {
  display: flex;
  flex-direction: column;
  min-height: 0;
  min-width: 0;
  align-self: start;
}

/* 表格区域按内容高度展示，一页未满时不再撑满产生大块空白 */
.trace-table-wrapper {
  flex: 0 0 auto;
  overflow: auto;
  max-height: min(70vh, 800px);
  background: var(--trace-surface);
  border-radius: var(--trace-radius);
  border: 1px solid var(--trace-border);
  box-shadow: var(--trace-shadow);
}

.trace-table-wrapper .trace-table {
  width: 100%;
}

.trace-table-wrapper :deep(.el-table) {
  background: transparent;
}

.trace-table-wrapper :deep(.el-table__row) {
  cursor: pointer;
  transition: background-color 0.2s ease;
}

.trace-table-wrapper :deep(.el-table__row:hover) {
  background: var(--trace-hover) !important;
}

.trace-table-wrapper :deep(.el-table th.el-table__cell) {
  background: var(--panel-bg);
  color: var(--trace-muted);
  font-weight: 650;
}

.task-status-cell {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.task-status-cell .status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.task-name-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 500;
  color: var(--trace-text);
}

.snippet-text {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.run-id-cell .status-dot.status-success { background: var(--trace-primary); }
.run-id-cell .status-dot.status-failed { background: var(--trace-danger); }
.run-id-cell .status-dot.status-running { background: var(--trace-running); }

.mini-bar-wrap {
  position: relative;
  height: 20px;
  background: var(--trace-primary-soft);
  border-radius: 6px;
  overflow: hidden;
}

.mini-bar {
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  background: var(--trace-primary);
  border-radius: 6px;
  min-width: 2px;
  transition: width 0.2s ease;
}

.mini-bar-wrap:has(.duration-bar) {
  background: var(--status-running-bg);
}

.mini-bar.duration-bar {
  background: var(--trace-accent);
}

.mini-bar-label {
  position: relative;
  z-index: 1;
  font-size: 12px;
  font-family: 'JetBrains Mono', ui-monospace, monospace;
  padding: 0 6px;
  line-height: 20px;
  font-weight: 500;
  color: var(--trace-text);
}

.feedback-cell {
  display: inline-flex;
  min-width: 42px;
  justify-content: center;
  color: var(--trace-muted);
  font-size: 12px;
}

.trace-right-panel {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
  background: var(--trace-surface);
  border-radius: var(--trace-radius);
  border: 1px solid var(--trace-border);
  box-shadow: var(--trace-shadow);
}

.right-panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 16px;
  border-bottom: 1px solid var(--panel-border, #e8e4dd);
  background: var(--panel-bg, #f5f2ed);
  flex-shrink: 0;
}

.right-panel-header .detail-id {
  font-weight: 600;
  font-size: 13px;
  color: var(--panel-text, #1c1917);
}

.right-panel-body {
  flex: 1;
  overflow-y: auto;
  padding: 0;
  min-height: 0;
}

.right-panel-footer {
  flex-shrink: 0;
  padding: 12px 16px;
  border-top: 1px solid var(--trace-border);
  background: var(--panel-bg);
  display: flex;
  gap: 10px;
  align-items: center;
}

.right-panel-empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  color: var(--trace-muted);
  font-size: 14px;
  padding: 32px 24px;
  text-align: center;
}

.right-panel-empty p {
  margin: 0;
  line-height: 1.5;
}

.right-panel-empty .hint {
  font-size: 12px;
  color: var(--trace-muted);
  opacity: 0.85;
  max-width: 240px;
}

.empty-state {
  padding: 40px 0;
}

.task-name {
  max-width: 180px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: inline-block;
  vertical-align: bottom;
}

.trace-grid-wrapper {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}

.trace-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 20px;
}

.glass-card {
  background: var(--trace-surface);
  border-radius: var(--trace-radius);
  border: 1px solid var(--trace-border);
  box-shadow: 0 1px 3px rgba(28, 25, 23, 0.04);
  padding: 20px;
  transition: box-shadow 0.2s ease;
  cursor: pointer;
  position: relative;
  overflow: hidden;
}

.glass-card:hover {
  box-shadow: 0 2px 8px rgba(28, 25, 23, 0.08);
}

.card-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}

.trace-id {
  font-family: 'JetBrains Mono', monospace;
  font-weight: 600;
  color: var(--text-color);
}

.hash {
  color: var(--text-color-secondary);
  margin-right: 2px;
}

.status-badge {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 600;
  padding: 4px 8px;
  border-radius: 20px;
}

.status-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: currentColor;
}

.status-success { background: var(--status-success-bg); color: var(--status-success-color); }
.status-failed { background: var(--status-fail-bg); color: var(--status-fail-color); }
.status-running { background: var(--status-running-bg); color: var(--status-running-color); }

.trace-table-wrapper :deep(.el-tag.status-success) { background: var(--status-success-bg); }
.trace-table-wrapper :deep(.el-tag.status-failed) { background: var(--status-fail-bg); }
.trace-table-wrapper :deep(.el-tag.status-running) { background: var(--status-running-bg); }

.card-check {
  position: absolute;
  top: 12px;
  left: 12px;
  z-index: 1;
}

.trace-card {
  position: relative;
  padding-left: 40px;
}

.trace-card.is-selected {
  box-shadow: 0 0 0 2px rgba(0, 181, 120, 0.5);
}

.card-content {
  margin-bottom: 12px;
}

.input-preview-row .value.input-preview {
  max-width: 160px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: inline-block;
}

.card-error {
  font-size: 12px;
  color: var(--el-color-danger);
  margin-top: 6px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.card-footer .footer-meta {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--text-color-secondary);
}

.footer-sep {
  color: var(--text-color-secondary);
}

.card-footer .footer-tokens {
  font-size: 12px;
  color: var(--text-color-secondary);
  margin-right: 8px;
}

.table-error {
  font-size: 11px;
  color: var(--el-color-danger);
  margin-top: 2px;
  max-width: 180px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.info-row {
  display: flex;
  justify-content: space-between;
  margin-bottom: 8px;
  font-size: 13px;
}

.label {
  color: var(--text-color-secondary);
}

.value {
  color: var(--text-color);
  font-weight: 500;
}

.font-mono {
  font-family: 'JetBrains Mono', monospace;
}

.card-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-top: 12px;
  border-top: 1px solid rgba(0,0,0,0.05);
}

.time {
  font-size: 12px;
  color: var(--text-color-secondary);
}

.action-icon {
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background: rgba(0,0,0,0.05);
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--text-color-secondary);
  transition: background 0.2s, color 0.2s;
}

.glass-card:hover .action-icon {
  background: var(--student-accent, #0d5c54);
  color: #fff;
}

.compare-drawer .compare-panels {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 24px;
  height: 100%;
  overflow: auto;
}

.compare-panel {
  border: 1px solid var(--trace-border);
  border-radius: 12px;
  padding: 16px;
  overflow-y: auto;
}

.compare-panel-header {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--trace-border);
}

.compare-section {
  margin-bottom: 16px;
}

.compare-section h4 {
  margin: 0 0 8px;
  font-size: 13px;
  color: var(--text-color-secondary);
}

.compare-content {
  font-size: 13px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
  background: var(--panel-bg);
  padding: 12px;
  border-radius: 8px;
  border: 1px solid var(--trace-border);
}

.compare-content.think-block {
  background: var(--panel-bg);
  color: var(--text-color-secondary);
}

.pagination-container {
  flex-shrink: 0;
  margin-top: 16px;
  padding: 12px 0 8px;
  background: var(--panel-surface, #fdfcfa);
  border-radius: 12px;
  display: flex;
  justify-content: center;
  align-items: center;
  border: 1px solid var(--panel-border, #e8e4dd);
}

/* 详情抽屉 */
.trace-drawer :deep(.el-drawer__header) {
  margin-bottom: 16px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--trace-border);
}

.drawer-header-inner {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
}

.detail-id {
  font-size: 18px;
  font-weight: 600;
  font-family: 'JetBrains Mono', monospace;
  color: var(--text-color);
}

.trace-detail {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.detail-summary {
  background: var(--panel-bg);
  border-radius: 8px;
  padding: 12px 16px;
  margin-bottom: 16px;
  border: 1px solid var(--trace-border);
}

.summary-row {
  display: flex;
  justify-content: space-between;
  margin-bottom: 6px;
  font-size: 13px;
}

.summary-row:last-child {
  margin-bottom: 0;
}

.detail-error-block {
  background: rgba(255, 77, 79, 0.08);
  border: 1px solid rgba(255, 77, 79, 0.3);
  border-radius: 8px;
  padding: 12px;
  margin-bottom: 16px;
}

.detail-error-label {
  display: block;
  font-size: 12px;
  color: var(--status-fail-color);
  margin-bottom: 4px;
}

.detail-error-value {
  font-size: 13px;
  color: var(--status-fail-color);
  word-break: break-word;
}

.detail-section-label {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-color-secondary);
  margin-bottom: 8px;
}

.detail-thinking-block {
  background: var(--panel-bg);
  color: var(--text-color-secondary);
  padding: 12px;
  border-radius: 8px;
  font-size: 13px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
  margin-bottom: 16px;
  border: 1px solid var(--trace-border);
}

.detail-input-structured .detail-input-row {
  margin-bottom: 14px;
}

.detail-input-label {
  display: block;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-color-secondary);
  margin-bottom: 6px;
}

.detail-input-vars .var-row {
  font-size: 13px;
  margin-bottom: 4px;
}

.detail-input-vars .var-key {
  color: var(--text-color-secondary);
  margin-right: 8px;
}

.detail-input-vars .var-value {
  word-break: break-word;
}

.detail-input-vars .var-empty,
.detail-input-body {
  font-size: 13px;
  color: var(--text-color-secondary);
  white-space: pre-wrap;
  word-break: break-word;
}

.detail-output-wrap {
  margin-bottom: 12px;
}

.detail-output-markdown {
  font-size: 13px;
  line-height: 1.6;
}

.detail-output-markdown :deep(h1) { font-size: 1.25rem; margin: 12px 0 8px; }
.detail-output-markdown :deep(h2) { font-size: 1.1rem; margin: 10px 0 6px; }
.detail-output-markdown :deep(h3) { font-size: 1rem; margin: 8px 0 4px; }
.detail-output-markdown :deep(ul), .detail-output-markdown :deep(ol) { margin: 6px 0; padding-left: 1.5em; }
.detail-output-markdown :deep(pre), .detail-output-markdown :deep(code) {
  background: var(--panel-bg);
  border-radius: 4px;
  font-family: ui-monospace, monospace;
}
.detail-output-markdown :deep(pre) { padding: 10px; overflow-x: auto; }
.detail-output-markdown :deep(p) { margin: 6px 0; }

.summary-label {
  color: var(--text-color-secondary);
}

.summary-value {
  color: var(--text-color);
  font-weight: 500;
}

.detail-tabs {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.detail-tabs :deep(.el-tabs__content) {
  flex: 1;
  overflow: auto;
}

.detail-tabs :deep(.el-tab-pane) {
  height: 100%;
}

.detail-tabs .code-box {
  max-height: 320px;
  overflow: auto;
}

.detail-feedback {
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px solid var(--trace-border);
}

.detail-feedback .feedback-label {
  display: block;
  font-size: 12px;
  color: var(--text-color-secondary);
  margin-bottom: 8px;
}

.drawer-footer {
  display: flex;
  gap: 12px;
  justify-content: flex-end;
  flex-wrap: wrap;
  padding-top: 16px;
  margin-top: 16px;
  border-top: 1px solid var(--trace-border);
}

.code-box {
  background: var(--panel-bg);
  border-radius: 8px;
  padding: 12px;
  font-family: 'JetBrains Mono', monospace;
  font-size: 13px;
  overflow-x: auto;
  border: 1px solid var(--trace-border);
}

.code-box.logs {
  background: var(--code-bg-dark, #1e293b);
  color: var(--code-text-dark, #e2e8f0);
  border: none;
}

/* 解析日志：时间线视图 */
.parsed-logs-view {
  max-height: 380px;
  overflow-y: auto;
}

.logs-summary {
  background: var(--panel-bg);
  border: 1px solid var(--trace-border);
  border-radius: 8px;
  padding: 10px 14px;
  margin-bottom: 16px;
}

.logs-summary-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 6px;
  font-size: 13px;
}

.logs-summary-row:last-child {
  margin-bottom: 0;
}

.logs-summary-label {
  color: var(--text-color-secondary);
}

.logs-summary-value {
  color: var(--text-color);
  font-weight: 500;
}

.logs-summary-error .logs-summary-value.error-text {
  color: var(--status-fail-color);
  font-size: 12px;
  max-width: 260px;
  word-break: break-all;
}

.logs-timeline {
  position: relative;
  padding-left: 20px;
  border-left: 2px solid var(--trace-border);
  margin-left: 6px;
}

.timeline-item {
  position: relative;
  padding-bottom: 14px;
}

.timeline-item:last-child {
  padding-bottom: 0;
}

.timeline-marker {
  position: absolute;
  left: -26px;
  top: 4px;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: var(--text-color-secondary);
}

.timeline-item.event-success .timeline-marker { background: #22c55e; }
.timeline-item.event-failed .timeline-marker { background: #ef4444; }
.timeline-item.event-error .timeline-marker { background: #dc2626; }
.timeline-item.event-workflow .timeline-marker { background: #3b82f6; }

.timeline-content {
  background: var(--panel-bg);
  border-radius: 8px;
  padding: 10px 12px;
  border: 1px solid var(--trace-border);
}

.timeline-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 4px;
}

.timeline-event-badge {
  font-size: 11px;
  font-weight: 600;
  color: var(--text-color-secondary);
  background: var(--trace-border);
  padding: 2px 6px;
  border-radius: 4px;
}

.timeline-title {
  font-weight: 500;
  color: var(--text-color);
}

.timeline-status {
  margin-left: auto;
}

.timeline-duration {
  font-size: 12px;
  color: var(--text-color-secondary);
  font-family: 'JetBrains Mono', monospace;
}

.timeline-error {
  font-size: 12px;
  color: var(--status-fail-color);
  margin-top: 6px;
  word-break: break-word;
}

.timeline-outputs,
.timeline-inputs {
  margin-top: 8px;
  font-size: 12px;
}

.timeline-pre {
  margin: 0;
  padding: 8px;
  background: var(--code-bg-dark, #1e293b);
  color: var(--code-text-dark, #e2e8f0);
  border-radius: 6px;
  overflow-x: auto;
  font-family: 'JetBrains Mono', monospace;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 120px;
  overflow-y: auto;
}

@media (max-width: 1200px) {
  .trace-header-compact-row {
    grid-template-columns: 1fr;
  }

  .trace-main {
    grid-template-columns: minmax(0, 1fr) minmax(320px, 36%);
  }
}

@media (max-width: 960px) {
  .trace-header-top {
    flex-direction: column;
    align-items: stretch;
  }

  .header-actions {
    justify-content: flex-start;
  }

  .trace-main {
    grid-template-columns: 1fr;
    grid-template-rows: 1fr auto;
  }

  .trace-right-panel {
    min-height: 320px;
    max-height: 55vh;
  }
}
</style>
