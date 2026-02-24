<template>
  <div class="execution-trace-container">
    <div class="trace-page-header">
      <div class="header-top">
        <h2 class="trace-page-title">我的执行记录</h2>
        <p class="trace-page-desc">仅展示当前账号下的执行记录</p>
      </div>
      <ExecutionTraceDashboard :stats="dashboardStats" />
    </div>

    <div class="trace-main">
      <aside class="trace-sidebar-wrap">
        <ExecutionTraceSidebar
          :task-list="taskList"
          :keyword="searchQuery"
          :task-id="filters.taskId"
          :status="filters.status"
          :feedback="filters.feedback"
          @update:keyword="searchQuery = $event"
          @update:taskId="filters.taskId = $event"
          @update:status="filters.status = $event"
          @update:feedback="filters.feedback = $event"
          @filter="onFilterChange"
        />
        <el-button type="primary" circle :icon="Refresh" size="small" class="sidebar-refresh" @click="loadTraces" title="刷新" />
        <el-button :disabled="selectedTraces.length !== 2" size="small" @click="openCompareInPanel">对比</el-button>
        <el-button :disabled="selectedTraces.length === 0" size="small" @click="exportReport">导出报告</el-button>
      </aside>

      <div class="trace-center">
        <div v-loading="loading" class="trace-table-wrapper">
      <el-empty v-if="!currentUserId" description="请先登录后查看执行记录" :image-size="80" class="empty-state" />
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
        <el-table-column label="Run ID / 状态" width="130">
          <template #default="{ row }">
            <span class="run-id-cell">
              <span class="status-dot" :class="getStatusClass(row.status)" />
              <span class="font-mono">#{{ runIdShort(row) }}</span>
            </span>
          </template>
        </el-table-column>
        <el-table-column label="实验摘要" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span :title="inputPreviewFull(row)">{{ experimentSnippet(row) }}</span>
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
              <span class="mini-bar-label">{{ formatDuration(row.durationMs) }}</span>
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
            {{ formatDate(row.createdAt) }}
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
          <TraceComparePanels
            :traces="[selectedTraces[0], selectedTraces[1]]"
            :run-id-short="runIdShort"
            :get-status-type="getStatusType"
            :status-label="statusLabel"
            @export-report="exportReport"
          />
        </template>
        <template v-else-if="currentTrace">
          <div class="right-panel-header">
            <span class="detail-id font-mono">#{{ runIdShort(currentTrace) }}</span>
            <el-tag :type="getStatusType(currentTrace.status)" size="small">{{ statusLabel(currentTrace.status) }}</el-tag>
          </div>
          <div class="right-panel-body">
            <TraceDetailWaterfall
              :trace="currentTrace"
              :task-name="taskName(currentTrace.taskId)"
              :feedback-loading="feedbackLoading"
              @set-feedback="setFeedback"
              @copy-run-id="copyRunId"
              @re-run-trace="reRunTrace"
              @go-to-training="goToTraining"
            />
          </div>
        </template>
        <div v-else class="right-panel-empty">
          <p>点击行查看详情</p>
          <p class="hint">或勾选两条记录进行对比</p>
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, onMounted, watch, nextTick } from 'vue'
import { useRouter } from 'vue-router'
import { Refresh } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import useAuth from '@/composables/useAuth'
import executionTraceApi from '@/api/executionTraceApi'
import type { DashboardStatsResponse } from '@/api/executionTraceApi'
import taskApi from '@/api/taskApi'
import type { ExecutionTrace } from '@/api/types'
import type { Task } from '@/api/types'
import Pagination from '@/components/common/Pagination.vue'
import ExecutionTraceDashboard from '@/components/execution-trace/ExecutionTraceDashboard.vue'
import ExecutionTraceSidebar from '@/components/execution-trace/ExecutionTraceSidebar.vue'
import TraceDetailWaterfall from '@/components/execution-trace/TraceDetailWaterfall.vue'
import TraceComparePanels from '@/components/execution-trace/TraceComparePanels.vue'

const router = useRouter()
const { user } = useAuth()
const currentUserId = computed(() => user.value?.id || '')

const loading = ref(false)
const traces = ref<ExecutionTrace[]>([])
const searchQuery = ref('')
const filters = ref({ status: '', taskId: '', feedback: '' })
const currentPage = ref(1)
const pageSize = ref(12)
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

const taskName = (taskId: string) => taskMap.value[taskId] ?? taskId ?? '-'

function inputPreviewFull(trace: ExecutionTrace): string {
  const inp = trace.inputs
  if (!inp || typeof inp !== 'object') return ''
  const q = inp.query
  if (typeof q === 'string') return q.trim()
  for (const v of Object.values(inp)) {
    if (typeof v === 'string') return (v as string).trim()
  }
  return ''
}

function totalTokens(trace: ExecutionTrace): string {
  const n = totalTokensNumber(trace)
  return n >= 0 ? String(n) : '-'
}

function totalTokensNumber(trace: ExecutionTrace): number {
  const raw = trace.parsedLogs
  if (!raw) return -1
  try {
    const obj = typeof raw === 'string' ? JSON.parse(raw) : raw
    const t = obj?.summary?.total_tokens
    return t != null ? Number(t) : -1
  } catch {
    return -1
  }
}

function experimentSnippet(trace: ExecutionTrace): string {
  const full = inputPreviewFull(trace)
  if (!full) return '-'
  const max = 50
  return full.length <= max ? full : full.slice(0, max) + '…'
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
  if (feedback === 'satisfied') return '👍'
  if (feedback === 'unsatisfied') return '👎'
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
  const sel = selectedTraces.value
  if (sel.length === 0) return
  const lines: string[] = ['# 实验报告', '', `导出时间：${new Date().toLocaleString()}`, `记录数：${sel.length}`, '']
  sel.forEach((t, i) => {
    const inp = inputPreviewFull(t)
    const outText = getOutputText(t)
    const think = extractThinkBlock(outText)
    const body = outText.replace(/<think>[\s\S]*?<\/think>/gi, '').trim()
    lines.push(`## 记录 ${i + 1} #${runIdShort(t)}`, '')
    lines.push('### 输入', '', inp || '(无)', '')
    lines.push('### 状态与耗时', '', `- 状态：${statusLabel(t.status)}`, `- 耗时：${formatDuration(t.durationMs)}`, `- 执行时间：${formatDate(t.createdAt)}`, '')
    if (think) {
      lines.push('### 思考过程', '', think, '')
    }
    lines.push('### 输出', '', body || '(无)', '')
    lines.push('---', '')
  })
  const blob = new Blob([lines.join('\n')], { type: 'text/markdown;charset=utf-8' })
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = `实验报告_${new Date().toISOString().slice(0, 10)}.md`
  a.click()
  URL.revokeObjectURL(a.href)
  ElMessage.success('已导出实验报告')
}

function getOutputText(trace: ExecutionTrace): string {
  const o = trace.outputs
  if (!o) return ''
  if (typeof o === 'string') return o
  if (typeof (o as any).text === 'string') return (o as any).text
  return ''
}

/** 提取 <think>...</think> 块内容 */
function extractThinkBlock(text: string): string {
  if (!text) return ''
  const m = text.match(/<think>([\s\S]*?)<\/think>/i)
  return m ? m[1].trim() : ''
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
      ...(filters.value.feedback ? { feedback: filters.value.feedback } : {})
    }
    const res = await executionTraceApi.getExecutionTraceList(params)
    traces.value = res?.list ?? []
    total.value = typeof res?.total === 'number' && res.total >= 0 ? res.total : 0
    selectedTraceIds.value = new Set()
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

const normalizeStatus = (status: string): 'success' | 'failed' | 'running' | null => {
  const s = status?.toUpperCase()
  if (s === 'SUCCESS' || s === 'SUCCEEDED' || s === 'COMPLETED') return 'success'
  if (s === 'FAILED' || s === 'ERROR') return 'failed'
  if (s === 'RUNNING' || s === 'PROCESSING') return 'running'
  return null
}

const runIdShort = (trace: ExecutionTrace) =>
  (trace.runId || trace.executionId || trace.id || '').toString().substring(0, 8) || 'N/A'

const formatDuration = (ms?: number | null) => {
  if (ms == null) return '-'
  if (ms < 1000) return `${Math.round(ms)} ms`
  return `${(ms / 1000).toFixed(2)} s`
}

const statusLabel = (status: string) => {
  const kind = normalizeStatus(status)
  if (kind === 'success') return '成功'
  if (kind === 'failed') return '失败'
  if (kind === 'running') return '运行中'
  return status || '-'
}

const sortedTraces = computed(() => [...traces.value])

const hasActiveFilters = computed(() =>
  !!(searchQuery.value?.trim() || filters.value.status || filters.value.taskId || filters.value.feedback)
)

const emptyDescription = computed(() =>
  hasActiveFilters.value ? '未找到匹配的执行记录，可尝试调整筛选条件' : '暂无执行记录，完成一次实训运行后将显示在这里'
)

const viewTrace = (trace: ExecutionTrace) => {
  selectedTraceIds.value = new Set()
  syncTableSelection()
  currentTrace.value = trace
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
  router.push({ name: 'training-mode', params: { taskId: currentTrace.value.taskId } })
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

function reRunTrace() {
  const t = currentTrace.value
  if (!t?.taskId) return
  const mode = (t.executionMode || '').toUpperCase()
  const state = { reRunInputs: t.inputs }
  if (mode === 'STANDARD') {
    router.push({ name: 'training-standard', params: { taskId: t.taskId }, state })
  } else {
    router.push({ name: 'training-experiment', params: { taskId: t.taskId }, state })
  }
  currentTrace.value = null
}

const formatDate = (dateStr?: string) => {
  if (!dateStr) return 'N/A'
  return new Date(dateStr).toLocaleString()
}

const getStatusClass = (status: string) => {
  const kind = normalizeStatus(status)
  return {
    'status-success': kind === 'success',
    'status-failed': kind === 'failed',
    'status-running': kind === 'running'
  }
}

const getStatusType = (status: string) => {
  const kind = normalizeStatus(status)
  if (kind === 'success') return 'success'
  if (kind === 'failed') return 'danger'
  if (kind === 'running') return 'primary'
  return 'info'
}

const onPageChange = (val: number) => {
  currentPage.value = val
  loadTraces()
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
</script>

<style scoped>
.execution-trace-container {
  height: 100%;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  min-height: 0;
  background-color: #f1f5f9;
}

.trace-page-header {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin-bottom: 16px;
  padding: 16px;
  background: rgba(255, 255, 255, 0.85);
  border-radius: 12px;
  border: 1px solid rgba(0, 0, 0, 0.06);
}

.header-top {
  display: flex;
  align-items: baseline;
  gap: 12px;
}

.trace-page-title {
  margin: 0;
  font-size: 18px;
  font-weight: 700;
  color: #0f172a;
}

.trace-page-desc {
  margin: 0;
  font-size: 13px;
  color: #64748b;
}

.trace-main {
  display: grid;
  grid-template-columns: 220px 1fr 420px;
  grid-template-rows: minmax(0, 1fr);
  gap: 16px;
  flex: 1;
  min-height: 0;
}

.trace-sidebar-wrap {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}

.sidebar-refresh {
  align-self: flex-start;
}

.trace-center {
  display: flex;
  flex-direction: column;
  min-height: 0;
  min-width: 0;
}

.trace-table-wrapper {
  flex: 1;
  min-height: 0;
  overflow: auto;
  background: rgba(255, 255, 255, 0.9);
  border-radius: 8px;
  border: 1px solid rgba(0, 0, 0, 0.06);
}

.trace-table-wrapper .trace-table {
  width: 100%;
}

.trace-table-wrapper :deep(.el-table) {
  background: transparent;
}

.trace-table-wrapper :deep(.el-table__row:hover) {
  background: #f0f9ff !important;
}

.run-id-cell {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.run-id-cell .status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.run-id-cell .status-dot.status-success { background: #00B578; }
.run-id-cell .status-dot.status-failed { background: #FF4D4F; }
.run-id-cell .status-dot.status-running { background: #3B82F6; }

.mini-bar-wrap {
  position: relative;
  height: 20px;
  background: #e2e8f0;
  border-radius: 4px;
  overflow: hidden;
}

.mini-bar {
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  background: #94a3b8;
  border-radius: 4px;
  min-width: 2px;
}

.mini-bar.duration-bar {
  background: #64748b;
}

.mini-bar-label {
  position: relative;
  z-index: 1;
  font-size: 12px;
  font-family: 'JetBrains Mono', ui-monospace, monospace;
  padding: 0 6px;
  line-height: 20px;
  color: #334155;
}

.feedback-cell {
  font-size: 14px;
}

.trace-right-panel {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
  background: rgba(255, 255, 255, 0.95);
  border-radius: 8px;
  border: 1px solid #e2e8f0;
}

.right-panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
  border-bottom: 1px solid #e2e8f0;
  background: #f8fafc;
  flex-shrink: 0;
}

.right-panel-header .detail-id {
  font-weight: 600;
  font-size: 14px;
}

.right-panel-body {
  flex: 1;
  overflow-y: auto;
  padding: 12px;
}

.right-panel-empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  color: #64748b;
  font-size: 14px;
}

.right-panel-empty .hint {
  font-size: 12px;
  color: #94a3b8;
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
  background: rgba(255, 255, 255, 0.85);
  backdrop-filter: blur(12px);
  border-radius: 16px;
  border: 1px solid rgba(255, 255, 255, 0.5);
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.05);
  padding: 20px;
  transition: all 0.3s ease;
  cursor: pointer;
  position: relative;
  overflow: hidden;
}

.glass-card:hover {
  transform: translateY(-4px);
  box-shadow: 0 12px 30px rgba(0, 0, 0, 0.08);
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
  color: #333;
}

.hash {
  color: #999;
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

.status-success { background: rgba(0, 181, 120, 0.12); color: #00B578; }
.status-failed { background: rgba(255, 77, 79, 0.12); color: #FF4D4F; }
.status-running { background: rgba(59, 130, 246, 0.12); color: #3B82F6; }

.trace-table-wrapper :deep(.el-tag.status-success) { background: rgba(0, 181, 120, 0.12); }
.trace-table-wrapper :deep(.el-tag.status-failed) { background: rgba(255, 77, 79, 0.12); }
.trace-table-wrapper :deep(.el-tag.status-running) { background: rgba(59, 130, 246, 0.12); }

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
  color: #FF4D4F;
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
  color: #64748b;
}

.footer-sep {
  color: #cbd5e1;
}

.card-footer .footer-tokens {
  font-size: 12px;
  color: #64748b;
  margin-right: 8px;
}

.table-error {
  font-size: 11px;
  color: #FF4D4F;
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
  color: #666;
}

.value {
  color: #333;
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
  color: #999;
}

.action-icon {
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background: rgba(0,0,0,0.05);
  display: flex;
  align-items: center;
  justify-content: center;
  color: #666;
  transition: all 0.2s;
}

.glass-card:hover .action-icon {
  background: #00B578;
  color: white;
}

.compare-drawer .compare-panels {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 24px;
  height: 100%;
  overflow: auto;
}

.compare-panel {
  border: 1px solid #e2e8f0;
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
  border-bottom: 1px solid #e2e8f0;
}

.compare-section {
  margin-bottom: 16px;
}

.compare-section h4 {
  margin: 0 0 8px;
  font-size: 13px;
  color: #64748b;
}

.compare-content {
  font-size: 13px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
  background: #f8fafc;
  padding: 12px;
  border-radius: 8px;
  border: 1px solid #e2e8f0;
}

.compare-content.think-block {
  background: #f1f5f9;
  color: #475569;
}

.pagination-container {
  flex-shrink: 0;
  margin-top: 16px;
  padding: 12px 0;
  display: flex;
  justify-content: center;
  align-items: center;
  background: rgba(255, 255, 255, 0.7);
  backdrop-filter: blur(8px);
  border-radius: 12px;
  border: 1px solid rgba(0, 0, 0, 0.06);
}

/* 详情抽屉 */
.trace-drawer :deep(.el-drawer__header) {
  margin-bottom: 16px;
  padding-bottom: 16px;
  border-bottom: 1px solid #eef0f5;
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
  color: #1a1a1a;
}

.trace-detail {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.detail-summary {
  background: #f8fafc;
  border-radius: 8px;
  padding: 12px 16px;
  margin-bottom: 16px;
  border: 1px solid #e2e8f0;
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
  color: #b91c1c;
  margin-bottom: 4px;
}

.detail-error-value {
  font-size: 13px;
  color: #991b1b;
  word-break: break-word;
}

.detail-section-label {
  font-size: 12px;
  font-weight: 600;
  color: #64748b;
  margin-bottom: 8px;
}

.detail-thinking-block {
  background: #f1f5f9;
  color: #475569;
  padding: 12px;
  border-radius: 8px;
  font-size: 13px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
  margin-bottom: 16px;
  border: 1px solid #e2e8f0;
}

.detail-input-structured .detail-input-row {
  margin-bottom: 14px;
}

.detail-input-label {
  display: block;
  font-size: 12px;
  font-weight: 600;
  color: #64748b;
  margin-bottom: 6px;
}

.detail-input-vars .var-row {
  font-size: 13px;
  margin-bottom: 4px;
}

.detail-input-vars .var-key {
  color: #475569;
  margin-right: 8px;
}

.detail-input-vars .var-value {
  word-break: break-word;
}

.detail-input-vars .var-empty,
.detail-input-body {
  font-size: 13px;
  color: #334155;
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
  background: #f1f5f9;
  border-radius: 4px;
  font-family: ui-monospace, monospace;
}
.detail-output-markdown :deep(pre) { padding: 10px; overflow-x: auto; }
.detail-output-markdown :deep(p) { margin: 6px 0; }

.summary-label {
  color: #64748b;
}

.summary-value {
  color: #0f172a;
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
  border-top: 1px solid #eef0f5;
}

.detail-feedback .feedback-label {
  display: block;
  font-size: 12px;
  color: #64748b;
  margin-bottom: 8px;
}

.drawer-footer {
  display: flex;
  gap: 12px;
  justify-content: flex-end;
  flex-wrap: wrap;
  padding-top: 16px;
  margin-top: 16px;
  border-top: 1px solid #eef0f5;
}

.code-box {
  background: #f8fafc;
  border-radius: 8px;
  padding: 12px;
  font-family: 'JetBrains Mono', monospace;
  font-size: 13px;
  overflow-x: auto;
  border: 1px solid #e2e8f0;
}

.code-box.logs {
  background: #1e293b;
  color: #e2e8f0;
  border: none;
}

/* 解析日志：时间线视图 */
.parsed-logs-view {
  max-height: 380px;
  overflow-y: auto;
}

.logs-summary {
  background: #f0f9ff;
  border: 1px solid #bae6fd;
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
  color: #64748b;
}

.logs-summary-value {
  color: #0f172a;
  font-weight: 500;
}

.logs-summary-error .logs-summary-value.error-text {
  color: #dc2626;
  font-size: 12px;
  max-width: 260px;
  word-break: break-all;
}

.logs-timeline {
  position: relative;
  padding-left: 20px;
  border-left: 2px solid #e2e8f0;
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
  background: #94a3b8;
}

.timeline-item.event-success .timeline-marker { background: #22c55e; }
.timeline-item.event-failed .timeline-marker { background: #ef4444; }
.timeline-item.event-error .timeline-marker { background: #dc2626; }
.timeline-item.event-workflow .timeline-marker { background: #3b82f6; }

.timeline-content {
  background: #f8fafc;
  border-radius: 8px;
  padding: 10px 12px;
  border: 1px solid #e2e8f0;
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
  color: #64748b;
  background: #e2e8f0;
  padding: 2px 6px;
  border-radius: 4px;
}

.timeline-title {
  font-weight: 500;
  color: #0f172a;
}

.timeline-status {
  margin-left: auto;
}

.timeline-duration {
  font-size: 12px;
  color: #64748b;
  font-family: 'JetBrains Mono', monospace;
}

.timeline-error {
  font-size: 12px;
  color: #dc2626;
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
  background: #1e293b;
  color: #e2e8f0;
  border-radius: 6px;
  overflow-x: auto;
  font-family: 'JetBrains Mono', monospace;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 120px;
  overflow-y: auto;
}

@media (max-width: 1200px) {
  .trace-main {
    grid-template-columns: 200px 1fr 380px;
  }
}

@media (max-width: 960px) {
  .trace-main {
    grid-template-columns: 1fr;
    grid-template-rows: auto 1fr auto;
  }

  .trace-sidebar-wrap {
    flex-direction: row;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
  }

  .trace-right-panel {
    min-height: 280px;
    max-height: 50vh;
  }
}
</style>
