<!-- 教师端：执行记录与报表（合并原执行记录管理+数据报表）。列表、筛选、分页、详情、导出。 -->
<template>
  <div class="execution-manage admin-page">
    <header class="page-header">
      <div class="header-content">
        <h1 class="page-title">执行记录与报表</h1>
        <p class="page-desc">查看与筛选全部执行记录，支持详情查看和导出 CSV 报表（最多 5000 条）。</p>
      </div>
      <div class="stats-row">
        <div class="stat-card">
          <span class="stat-value">{{ total.toLocaleString() }}</span>
          <span class="stat-label">总记录数</span>
        </div>
        <div class="stat-card stat-card--hint">
          <span class="stat-value">CSV</span>
          <span class="stat-label">导出格式</span>
        </div>
      </div>
    </header>

    <div class="filter-card filter-bar">
      <el-form :inline="true" :model="filters" class="filter-form">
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
            placeholder="runId / 输入内容"
            clearable
            class="filter-input filter-input--keyword"
            @keyup.enter="loadList"
          />
        </el-form-item>
        <el-form-item class="filter-actions">
          <el-button type="primary" @click="loadList">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
          <el-button :loading="exporting" @click="doExport">
            <el-icon class="btn-icon"><Download /></el-icon>
            导出 CSV
          </el-button>
        </el-form-item>
      </el-form>
    </div>

    <div v-loading="loading" class="table-card table-wrap">
      <div class="table-meta">
        <span class="table-summary">当前页 <strong>{{ list.length }}</strong> 条，共 <strong>{{ total }}</strong> 条</span>
      </div>
      <el-table :data="list" stripe class="data-table">
        <el-table-column prop="taskId" label="任务ID" min-width="100" show-overflow-tooltip />
        <el-table-column label="任务名称" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">
            {{ taskNameMap.get(row.taskId) || '—' }}
          </template>
        </el-table-column>
        <el-table-column prop="userId" label="用户ID" min-width="100" show-overflow-tooltip />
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
        <el-table-column prop="createdAt" label="创建时间" min-width="172" show-overflow-tooltip />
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

    <!-- 详情抽屉：卡片式分区、易读排版 -->
    <el-drawer
      v-model="detailVisible"
      title="执行记录详情"
      size="520px"
      destroy-on-close
      class="detail-drawer"
      @close="detailTrace = null"
    >
      <div v-if="detailTrace" class="detail-body">
        <section class="detail-section">
          <h3 class="detail-section-title">基本信息</h3>
          <div class="detail-grid">
            <div class="detail-item">
              <span class="detail-item-label">记录ID</span>
              <span class="detail-item-value mono">{{ detailTrace.id }}</span>
            </div>
            <div class="detail-item">
              <span class="detail-item-label">Run ID</span>
              <span class="detail-item-value mono">{{ detailTrace.runId || '—' }}</span>
            </div>
            <div class="detail-item">
              <span class="detail-item-label">任务ID</span>
              <span class="detail-item-value mono">{{ detailTrace.taskId }}</span>
            </div>
            <div class="detail-item">
              <span class="detail-item-label">任务名称</span>
              <span class="detail-item-value">{{ taskNameMap.get(detailTrace.taskId) || '—' }}</span>
            </div>
            <div class="detail-item">
              <span class="detail-item-label">用户ID</span>
              <span class="detail-item-value mono">{{ detailTrace.userId }}</span>
            </div>
            <div class="detail-item">
              <span class="detail-item-label">状态</span>
              <span class="detail-item-value">
                <el-tag :type="getStatusTagType(detailTrace.status)" size="small">
                  {{ traceStatusLabel(detailTrace.status) }}
                </el-tag>
              </span>
            </div>
            <div class="detail-item">
              <span class="detail-item-label">模式</span>
              <span class="detail-item-value">{{ detailTrace.executionMode === 'STANDARD' ? '标准演练' : detailTrace.executionMode === 'EXPERIMENT' ? '自由实验' : '—' }}</span>
            </div>
            <div class="detail-item">
              <span class="detail-item-label">耗时</span>
              <span class="detail-item-value">{{ formatDurationMs(detailTrace.durationMs) }}</span>
            </div>
            <div class="detail-item detail-item--full">
              <span class="detail-item-label">创建时间</span>
              <span class="detail-item-value">{{ detailTrace.createdAt }}</span>
            </div>
          </div>
        </section>

        <section v-if="detailTrace.inputs && Object.keys(detailTrace.inputs).length" class="detail-section">
          <h3 class="detail-section-title">输入</h3>
          <pre class="detail-pre">{{ JSON.stringify(detailTrace.inputs, null, 2) }}</pre>
        </section>

        <section v-if="detailTrace.outputs && Object.keys(detailTrace.outputs).length" class="detail-section">
          <h3 class="detail-section-title">输出</h3>
          <pre class="detail-pre">{{ JSON.stringify(detailTrace.outputs, null, 2) }}</pre>
        </section>
      </div>
      <el-skeleton v-else :rows="6" animated class="detail-skeleton" />
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { Download } from '@element-plus/icons-vue'
import executionTraceApi from '@/api/executionTraceApi'
import taskManageApi from '@/api/taskManageApi'
import type { ExecutionTrace } from '@/api/types'
import type { Task } from '@/api/types'
import { traceStatusLabel, getStatusTagType, formatDurationMs } from '@/utils/executionTraceFormat'

const loading = ref(false)
const detailVisible = ref(false)
const detailTrace = ref<ExecutionTrace | null>(null)
const list = ref<ExecutionTrace[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const taskList = ref<Task[]>([])
const exporting = ref(false)

const taskNameMap = computed(() => {
  const m = new Map<string, string>()
  taskList.value.forEach(t => m.set(t.id, t.name || t.id))
  return m
})

const filters = reactive({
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

async function loadList() {
  loading.value = true
  try {
    const res = await executionTraceApi.getTeacherExecutions({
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
  filters.taskId = ''
  filters.status = ''
  filters.executionMode = ''
  filters.keyword = ''
  page.value = 1
  loadList()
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

async function doExport() {
  exporting.value = true
  try {
    const res = await executionTraceApi.exportReport({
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

onMounted(() => {
  loadTasks()
  loadList()
})
</script>

<style scoped>
.execution-manage {
  padding: 0;
  max-width: 100%;
}

.page-header {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 24px;
}

.header-content {
  flex: 1;
  min-width: 0;
}

.page-title {
  font-size: 22px;
  font-weight: 700;
  color: var(--teacher-text, #1a1a1a);
  margin: 0 0 6px 0;
  letter-spacing: -0.03em;
  line-height: 1.25;
}

.page-desc {
  font-size: 14px;
  color: var(--teacher-muted, #606266);
  margin: 0;
  line-height: 1.5;
}

.stats-row {
  display: flex;
  gap: 12px;
  flex-shrink: 0;
}

.stat-card {
  background: linear-gradient(135deg, rgba(0, 181, 120, 0.08) 0%, rgba(0, 181, 120, 0.02) 100%);
  border: 1px solid rgba(0, 181, 120, 0.2);
  border-radius: 10px;
  padding: 12px 18px;
  min-width: 90px;
  text-align: center;
}

.stat-card--hint {
  background: var(--teacher-bg, #f5f7fa);
  border-color: var(--teacher-border, #eef0f5);
}

.stat-value {
  display: block;
  font-size: 18px;
  font-weight: 700;
  color: var(--teacher-primary, #00B578);
  letter-spacing: -0.02em;
}

.stat-card--hint .stat-value {
  color: var(--teacher-text, #1a1a1a);
  font-size: 14px;
}

.stat-label {
  font-size: 12px;
  color: var(--teacher-muted, #606266);
  margin-top: 2px;
  display: block;
}

/* Filter bar */
.filter-card {
  background: var(--teacher-card, #fff);
  border-radius: var(--teacher-radius, 8px);
  padding: 18px 20px;
  margin-bottom: 20px;
  border: 1px solid var(--teacher-border, #eef0f5);
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
}

.filter-form :deep(.el-form-item) {
  margin-bottom: 0;
  margin-right: 16px;
}

.filter-form :deep(.el-form-item:last-child) {
  margin-right: 0;
}

.filter-input { width: 200px; }
.filter-input--status,
.filter-input--mode { width: 120px; }
.filter-input--keyword { width: 180px; }

.filter-actions :deep(.el-button) {
  margin-left: 0;
}

.btn-icon {
  margin-right: 4px;
  vertical-align: -0.12em;
}

/* Table */
.table-card {
  background: var(--teacher-card, #fff);
  border-radius: var(--teacher-radius, 8px);
  padding: 20px;
  border: 1px solid var(--teacher-border, #eef0f5);
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
}

.table-wrap {
  min-height: 200px;
}

.table-meta {
  margin-bottom: 12px;
}

.table-summary {
  font-size: 13px;
  color: var(--teacher-muted, #606266);
}

.table-summary strong {
  color: var(--teacher-text, #1a1a1a);
}

.data-table {
  width: 100%;
}

.table-wrap :deep(.el-table) {
  --el-table-border-color: var(--teacher-border, #eef0f5);
}

.table-wrap :deep(.el-table th.el-table__cell) {
  font-weight: 600;
  color: var(--teacher-text, #1a1a1a);
}

.status-tag {
  font-weight: 500;
}

.pagination {
  margin-top: 16px;
  justify-content: flex-end;
}

/* Detail drawer */
.detail-drawer :deep(.el-drawer__header) {
  margin-bottom: 16px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--teacher-border, #eef0f5);
  font-weight: 600;
  font-size: 16px;
}

.detail-body {
  padding: 0 4px;
}

.detail-section {
  margin-bottom: 24px;
}

.detail-section:last-child {
  margin-bottom: 0;
}

.detail-section-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--teacher-muted, #606266);
  margin: 0 0 12px 0;
  text-transform: uppercase;
  letter-spacing: 0.04em;
}

.detail-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px 20px;
}

.detail-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.detail-item--full {
  grid-column: 1 / -1;
}

.detail-item-label {
  font-size: 12px;
  color: var(--teacher-muted, #606266);
  font-weight: 500;
}

.detail-item-value {
  font-size: 14px;
  color: var(--teacher-text, #1a1a1a);
  word-break: break-all;
}

.detail-item-value.mono {
  font-family: ui-monospace, 'SF Mono', Monaco, 'Cascadia Code', monospace;
  font-size: 13px;
}

.detail-pre {
  font-size: 12px;
  font-family: ui-monospace, 'SF Mono', Monaco, 'Cascadia Code', monospace;
  background: var(--teacher-bg, #f5f7fa);
  padding: 14px;
  border-radius: 8px;
  overflow: auto;
  max-height: 280px;
  margin: 0;
  border: 1px solid var(--teacher-border, #eef0f5);
  line-height: 1.5;
  color: var(--teacher-text, #1a1a1a);
}

.detail-skeleton {
  padding: 8px 0;
}
</style>
