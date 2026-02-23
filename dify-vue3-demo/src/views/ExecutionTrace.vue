<template>
  <div class="execution-trace-container">
    <div class="trace-page-header glass-panel">
      <h2 class="trace-page-title">我的执行记录</h2>
      <p class="trace-page-desc">仅展示当前账号下的执行记录</p>
    </div>
    <!-- 筛选栏 -->
    <div class="filter-bar glass-panel">
      <el-input
        v-model="searchQuery"
        placeholder="搜索 Run ID..."
        class="custom-search"
        clearable
        @clear="onSearchOrFilterChange"
        @keyup.enter="onSearchOrFilterChange"
      >
        <template #prefix>
          <el-icon><Search /></el-icon>
        </template>
      </el-input>
      <el-select
        v-model="filters.taskId"
        placeholder="按任务筛选"
        class="custom-select task-select"
        clearable
        @change="onFilterChange"
      >
        <el-option label="全部任务" value="" />
        <el-option
          v-for="t in taskList"
          :key="t.id"
          :label="t.name"
          :value="t.id"
        />
      </el-select>
      <el-select
        v-model="filters.status"
        placeholder="状态筛选"
        class="custom-select"
        clearable
        @change="onFilterChange"
      >
        <el-option label="成功" value="SUCCEEDED" />
        <el-option label="失败" value="FAILED" />
        <el-option label="运行中" value="RUNNING" />
      </el-select>
      <el-button type="primary" class="refresh-btn" @click="loadTraces" circle :icon="Refresh" title="刷新当前页" />
      <div class="view-toggle">
        <el-radio-group v-model="viewMode" size="small">
          <el-radio-button value="card">
            <el-icon><Grid /></el-icon>
            <span>卡片</span>
          </el-radio-button>
          <el-radio-button value="table">
            <el-icon><List /></el-icon>
            <span>表格</span>
          </el-radio-button>
        </el-radio-group>
      </div>
    </div>

    <!-- 卡片视图 -->
    <div v-loading="loading" class="trace-grid-wrapper" v-show="viewMode === 'card'">
      <el-empty v-if="!currentUserId" description="请先登录后查看执行记录" :image-size="80" class="empty-state" />
      <el-empty v-else-if="!loading && traces.length === 0" :description="emptyDescription" :image-size="80" class="empty-state" />
      <div class="trace-grid" v-else-if="currentUserId && traces.length > 0">
        <div v-for="trace in traces" :key="trace.id" class="trace-card-wrapper">
          <div class="glass-card trace-card" @click="viewTrace(trace)">
            <div class="card-top">
              <div class="trace-id">
                <span class="hash">#</span>{{ runIdShort(trace) }}
              </div>
              <div class="status-badge" :class="getStatusClass(trace.status)">
                <span class="status-dot"></span>
                {{ statusLabel(trace.status) }}
              </div>
            </div>
            <div class="card-content">
              <div class="info-row">
                <span class="label">任务</span>
                <span class="value task-name" :title="taskName(trace.taskId)">{{ taskName(trace.taskId) }}</span>
              </div>
              <div class="info-row">
                <span class="label">耗时</span>
                <span class="value font-mono">{{ formatDuration(trace.durationMs) }}</span>
              </div>
            </div>
            <div class="card-footer">
              <span class="time">{{ formatDate(trace.createdAt) }}</span>
              <div class="action-icon">
                <el-icon><ArrowRight /></el-icon>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 表格视图 -->
    <div v-loading="loading" class="trace-table-wrapper" v-show="viewMode === 'table'">
      <el-empty v-if="!currentUserId" description="请先登录后查看执行记录" :image-size="80" class="empty-state" />
      <el-empty v-else-if="!loading && traces.length === 0" :description="emptyDescription" :image-size="80" class="empty-state" />
      <el-table
        v-else
        :data="sortedTraces"
        class="trace-table glass-panel"
        stripe
        @row-click="(row: ExecutionTrace) => viewTrace(row)"
      >
        <el-table-column prop="runId" label="Run ID" width="120">
          <template #default="{ row }">
            <span class="font-mono">#{{ runIdShort(row) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="taskId" label="任务" min-width="160">
          <template #default="{ row }">
            <span :title="taskName(row.taskId)">{{ taskName(row.taskId) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="getStatusType(row.status)" size="small">{{ statusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="耗时" width="100" sortable prop="durationMs">
          <template #default="{ row }">
            <span class="font-mono">{{ formatDuration(row.durationMs) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="执行时间" width="170">
          <template #default="{ row }">
            {{ formatDate(row.createdAt) }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right">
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

    <!-- 执行详情：右侧抽屉 -->
    <el-drawer
      v-model="showTraceDetail"
      title="执行详情"
      direction="rtl"
      size="520px"
      class="trace-drawer"
      destroy-on-close
    >
      <template #header>
        <div class="drawer-header-inner">
          <span class="detail-id">#{{ currentTrace ? (currentTrace.runId || currentTrace.executionId || currentTrace.id) : '' }}</span>
          <el-tag v-if="currentTrace" :type="getStatusType(currentTrace.status)">{{ statusLabel(currentTrace.status) }}</el-tag>
        </div>
      </template>
      <div v-if="currentTrace" class="trace-detail">
        <div class="detail-summary">
          <div class="summary-row">
            <span class="summary-label">任务</span>
            <span class="summary-value">{{ taskName(currentTrace.taskId) }}</span>
          </div>
          <div class="summary-row">
            <span class="summary-label">耗时</span>
            <span class="summary-value font-mono">{{ formatDuration(currentTrace.durationMs) }}</span>
          </div>
          <div class="summary-row">
            <span class="summary-label">执行时间</span>
            <span class="summary-value">{{ formatDate(currentTrace.createdAt) }}</span>
          </div>
        </div>
        <el-tabs v-model="detailTab" class="detail-tabs">
          <el-tab-pane label="输入参数" name="inputs">
            <div class="code-box">
              <pre>{{ formatJson(currentTrace.inputs) }}</pre>
            </div>
          </el-tab-pane>
          <el-tab-pane label="输出结果" name="outputs">
            <div class="code-box">
              <pre>{{ formatJson(currentTrace.outputs) }}</pre>
            </div>
          </el-tab-pane>
          <el-tab-pane label="解析日志" name="logs">
            <div v-if="parsedLogsWithSteps" class="parsed-logs-view">
              <div v-if="parsedLogsWithSteps.summary" class="logs-summary">
                <div class="logs-summary-row">
                  <span class="logs-summary-label">总步数</span>
                  <span class="logs-summary-value">{{ parsedLogsWithSteps.summary.total_steps ?? '-' }}</span>
                </div>
                <div class="logs-summary-row">
                  <span class="logs-summary-label">总 Tokens</span>
                  <span class="logs-summary-value">{{ parsedLogsWithSteps.summary.total_tokens ?? '-' }}</span>
                </div>
                <div class="logs-summary-row">
                  <span class="logs-summary-label">工作流状态</span>
                  <el-tag :type="getStatusType(parsedLogsWithSteps.summary.workflow_status || '')" size="small">
                    {{ statusLabel(parsedLogsWithSteps.summary.workflow_status || '') }}
                  </el-tag>
                </div>
                <div v-if="parsedLogsWithSteps.summary.workflow_error" class="logs-summary-row logs-summary-error">
                  <span class="logs-summary-label">错误</span>
                  <span class="logs-summary-value error-text">{{ parsedLogsWithSteps.summary.workflow_error }}</span>
                </div>
              </div>
              <div class="logs-timeline">
                <div
                  v-for="(step, idx) in parsedLogsWithSteps.steps"
                  :key="idx"
                  class="timeline-item"
                  :class="step.event"
                >
                  <div class="timeline-marker" :class="stepEventClass(step)"></div>
                  <div class="timeline-content">
                    <div class="timeline-header">
                      <span class="timeline-event-badge">{{ stepEventLabel(step) }}</span>
                      <span v-if="step.title" class="timeline-title">{{ step.title }}</span>
                      <el-tag v-if="step.status" :type="getStatusType(step.status)" size="small" class="timeline-status">
                        {{ statusLabel(step.status) }}
                      </el-tag>
                      <span v-if="step.elapsed_time != null" class="timeline-duration">{{ formatStepDuration(step.elapsed_time) }}</span>
                    </div>
                    <div v-if="step.error || step.message" class="timeline-error">{{ step.error || step.message }}</div>
                    <div v-if="step.outputs && Object.keys(step.outputs).length" class="timeline-outputs">
                      <pre class="timeline-pre">{{ formatJson(step.outputs) }}</pre>
                    </div>
                    <div v-if="step.inputs && Object.keys(step.inputs).length && step.event === 'node_started'" class="timeline-inputs">
                      <pre class="timeline-pre">{{ formatJson(step.inputs) }}</pre>
                    </div>
                  </div>
                </div>
              </div>
            </div>
            <div v-else class="code-box logs">
              <pre>{{ formatJson(currentTrace.parsedLogs) }}</pre>
            </div>
          </el-tab-pane>
        </el-tabs>
        <div class="drawer-footer">
          <el-button @click="copyRunId">复制 Run ID</el-button>
          <el-button type="primary" @click="goToTraining">去该任务实训</el-button>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, onMounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Search, Refresh, ArrowRight, Grid, List } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import useAuth from '@/composables/useAuth'
import executionTraceApi from '@/api/executionTraceApi'
import taskApi from '@/api/taskApi'
import type { ExecutionTrace } from '@/api/types'
import type { Task } from '@/api/types'
import Pagination from '@/components/common/Pagination.vue'

const router = useRouter()
const { user } = useAuth()
const currentUserId = computed(() => user.value?.id || '')

const loading = ref(false)
const traces = ref<ExecutionTrace[]>([])
const searchQuery = ref('')
const filters = ref({ status: '', taskId: '' })
const currentPage = ref(1)
const pageSize = ref(12)
const total = ref(0)
const viewMode = ref<'card' | 'table'>('card')
const detailTab = ref('inputs')

const taskList = ref<Task[]>([])
const taskMap = ref<Record<string, string>>({})

const showTraceDetail = ref(false)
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

const taskName = (taskId: string) => taskMap.value[taskId] ?? taskId ?? '-'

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
      ...(filters.value.taskId ? { taskId: filters.value.taskId } : {})
    }
    const res = await executionTraceApi.getExecutionTraceList(params)
    traces.value = res?.list ?? []
    total.value = typeof res?.total === 'number' && res.total >= 0 ? res.total : 0
  } catch (error) {
    console.error('加载执行记录失败', error)
    ElMessage.error('加载执行记录失败')
    traces.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

const onSearchOrFilterChange = () => {
  currentPage.value = 1
  loadTraces()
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
  !!(searchQuery.value?.trim() || filters.value.status || filters.value.taskId)
)

const emptyDescription = computed(() =>
  hasActiveFilters.value ? '未找到匹配的执行记录，可尝试调整筛选条件' : '暂无执行记录，完成一次实训运行后将显示在这里'
)

const viewTrace = (trace: ExecutionTrace) => {
  currentTrace.value = trace
  detailTab.value = 'inputs'
  showTraceDetail.value = true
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
  showTraceDetail.value = false
}

const formatDate = (dateStr?: string) => {
  if (!dateStr) return 'N/A'
  return new Date(dateStr).toLocaleString()
}

const unescapeUnicodeInStrings = (val: any): any => {
  if (typeof val === 'string') {
    return val.replace(/\\u([0-9a-fA-F]{4})/g, (_, hex) => String.fromCharCode(parseInt(hex, 16)))
  }
  if (Array.isArray(val)) return val.map(unescapeUnicodeInStrings)
  if (val && typeof val === 'object') {
    const out: Record<string, any> = {}
    for (const k of Object.keys(val)) out[k] = unescapeUnicodeInStrings(val[k])
    return out
  }
  return val
}

const formatJson = (data: any) => {
  if (!data) return 'None'
  try {
    let obj = data
    if (typeof data === 'string') {
      obj = JSON.parse(data)
    }
    return JSON.stringify(unescapeUnicodeInStrings(obj), null, 2)
  } catch (e) {
    return typeof data === 'string' ? data : String(data)
  }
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

/** 解析日志结构：{ steps: [], summary: {} }，无则 null */
const parsedLogsWithSteps = computed(() => {
  const raw = currentTrace.value?.parsedLogs
  if (!raw) return null
  try {
    const obj = typeof raw === 'string' ? JSON.parse(raw) : raw
    if (obj && Array.isArray(obj.steps) && obj.steps.length > 0) {
      return { steps: obj.steps, summary: obj.summary || null }
    }
  } catch {
    /* ignore */
  }
  return null
})

const stepEventLabel = (step: Record<string, any>) => {
  const e = step.event
  if (e === 'node_started') return '节点开始'
  if (e === 'node_finished') return '节点结束'
  if (e === 'workflow_finished') return '工作流结束'
  if (e === 'error') return '错误'
  return e || '-'
}

const stepEventClass = (step: Record<string, any>) => {
  const e = step.event
  if (e === 'error') return 'event-error'
  if (e === 'node_finished' && step.status) {
    const k = normalizeStatus(step.status)
    if (k === 'failed') return 'event-failed'
    if (k === 'success') return 'event-success'
  }
  if (e === 'workflow_finished') return 'event-workflow'
  return ''
}

const formatStepDuration = (seconds: number) => {
  if (seconds == null) return ''
  if (seconds < 1) return `${(seconds * 1000).toFixed(0)} ms`
  return `${seconds.toFixed(2)} s`
}

const onPageChange = (val: number) => {
  currentPage.value = val
  loadTraces()
}

onMounted(() => {
  loadTasks()
  loadTraces()
})

watch(currentUserId, () => {
  loadTraces()
})
</script>

<style scoped>
.execution-trace-container {
  padding: 18px;
  height: 100%;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  min-height: 0;
  background-color: #f5f7fa;
}

.trace-page-header {
  margin-bottom: 16px;
}

.trace-page-title {
  margin: 0 0 4px;
  font-size: 18px;
  font-weight: 700;
  color: #0f172a;
}

.trace-page-desc {
  margin: 0;
  font-size: 13px;
  color: #64748b;
}

.glass-panel {
  background: rgba(255, 255, 255, 0.7);
  backdrop-filter: blur(12px);
  border-radius: 12px;
  border: 1px solid rgba(255, 255, 255, 0.5);
  padding: 16px;
  display: flex;
  gap: 16px;
  align-items: center;
  margin-bottom: 24px;
}

.custom-search {
  width: 300px;
}

.custom-select {
  width: 150px;
}

.task-select {
  min-width: 160px;
}

.view-toggle {
  margin-left: auto;
}

.view-toggle .el-radio-group .el-radio-button span {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.trace-table-wrapper {
  flex: 1;
  min-height: 0;
  overflow: auto;
}

.trace-table-wrapper .trace-table {
  width: 100%;
}

.trace-table-wrapper :deep(.el-table) {
  background: rgba(255, 255, 255, 0.85);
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

.status-success { background: rgba(0, 181, 120, 0.1); color: #00B578; }
.status-failed { background: rgba(255, 77, 79, 0.1); color: #FF4D4F; }
.status-running { background: rgba(59, 130, 246, 0.1); color: #3B82F6; }

.card-content {
  margin-bottom: 16px;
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

.drawer-footer {
  display: flex;
  gap: 12px;
  justify-content: flex-end;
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
</style>
