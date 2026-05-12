<template>
  <div class="admin-data-page">
    <section class="data-toolbar">
      <div class="toolbar-main">
        <el-input v-model="filters.keyword" clearable placeholder="关键词搜索" :prefix-icon="Search" class="filter-input" @keyup.enter="loadList" />
        <template v-for="filter in config.filters" :key="filter.key">
          <el-select v-if="filter.key === 'userId'" v-model="filters[filter.key]" clearable filterable placeholder="用户" class="filter-input filter-input--aux">
            <el-option v-for="option in userOptions" :key="option.value" :label="option.label" :value="option.value" />
          </el-select>
          <el-select v-else-if="filter.key === 'taskId'" v-model="filters[filter.key]" clearable filterable placeholder="任务" class="filter-input filter-input--aux">
            <el-option v-for="option in taskOptions" :key="option.value" :label="option.label" :value="option.value" />
          </el-select>
          <el-input
            v-else
            v-model="filters[filter.key]"
            clearable
            :placeholder="filter.label"
            class="filter-input filter-input--aux"
            @keyup.enter="loadList"
          />
        </template>
      </div>
      <div class="toolbar-actions">
        <el-button type="primary" :icon="Search" @click="loadList">查询</el-button>
        <el-button @click="resetFilters">重置</el-button>
        <el-button v-if="config.canCreate" type="success" :icon="Plus" @click="openCreate">新增</el-button>
        <el-button
          v-if="config.canDelete"
          type="danger"
          plain
          :icon="Delete"
          :disabled="selectedIds.length === 0"
          @click="confirmBatchDelete"
        >
          批量删除
        </el-button>
      </div>
    </section>

    <section v-loading="loading" class="data-panel">
      <div class="panel-head">
        <div class="panel-head__left">
          <span class="head-accent"></span>
          <div>
            <h2>{{ config.title }}</h2>
            <p>{{ config.description }}</p>
          </div>
        </div>
        <span class="panel-count">共 <strong>{{ total }}</strong> 条</span>
      </div>
      <el-table :data="list" stripe class="data-table" empty-text="暂无数据" @selection-change="handleSelectionChange">
        <el-table-column v-if="config.canDelete" type="selection" width="48" />
        <el-table-column
          v-for="col in config.columns"
          :key="col.key"
          :prop="col.key"
          :label="col.label"
          :min-width="col.width || 140"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            <span :class="cellClass(col.key, row[col.key])">{{ displayCell(row, col.key) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" fixed="right" width="190" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" :icon="config.readonly ? View : Edit" @click="openEdit(row)">
              {{ config.readonly ? '查看' : '查看/编辑' }}
            </el-button>
            <el-button v-if="config.canDelete" link type="danger" size="small" :icon="Delete" @click="confirmDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        v-model:current-page="page"
        v-model:page-size="pageSize"
        :page-sizes="[10, 20, 50, 100]"
        :total="total"
        layout="total, sizes, prev, pager, next"
        class="pagination"
        @current-change="loadList"
        @size-change="handleSizeChange"
      />
    </section>

    <el-drawer v-model="drawerVisible" :title="drawerTitle" size="560px" destroy-on-close class="data-drawer">
      <div v-if="config.readonly" class="readonly-banner">
        <el-icon><InfoFilled /></el-icon>
        <span>该数据类型为只读策略，管理端仅允许查询和查看详情。</span>
      </div>
      <el-form label-position="top" class="edit-form">
        <el-form-item v-for="field in config.fields" :key="field.key" :label="field.label">
          <el-select v-if="field.key === 'userId'" v-model="form[field.key]" filterable clearable :disabled="config.readonly" class="full-control">
            <el-option v-for="option in userOptions" :key="option.value" :label="option.label" :value="option.value" />
          </el-select>
          <el-select v-else-if="field.key === 'taskId'" v-model="form[field.key]" filterable clearable :disabled="config.readonly" class="full-control">
            <el-option v-for="option in taskOptions" :key="option.value" :label="option.label" :value="option.value" />
          </el-select>
          <el-input v-else-if="field.type === 'json'" v-model="form[field.key]" type="textarea" :rows="9" :readonly="config.readonly" class="json-editor" />
          <el-input-number v-else-if="field.type === 'number'" v-model="form[field.key]" :disabled="config.readonly" controls-position="right" class="number-input" />
          <el-select v-else-if="field.options" v-model="form[field.key]" clearable :disabled="config.readonly" class="full-control">
            <el-option v-for="option in field.options" :key="option" :label="option" :value="option" />
          </el-select>
          <el-input v-else v-model="form[field.key]" :readonly="config.readonly" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="drawerVisible = false">关闭</el-button>
        <el-button v-if="!config.readonly" type="primary" :loading="saving" @click="saveForm">保存</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete, Edit, InfoFilled, Plus, Search, View } from '@element-plus/icons-vue'
import adminApi from '@/api/adminApi'
import { formatDateTime } from '@/utils/executionTraceFormat'

type FieldType = 'text' | 'json' | 'number'

interface FieldConfig {
  key: string
  label: string
  type?: FieldType
  options?: string[]
}

interface ResourceConfig {
  title: string
  description: string
  api: any
  columns: Array<{ key: string; label: string; width?: number }>
  fields: FieldConfig[]
  filters: Array<{ key: string; label: string }>
  jsonFields?: string[]
  readonly?: boolean
  canCreate?: boolean
  canDelete?: boolean
}

const route = useRoute()
const resource = computed(() => route.meta.resource as string)

const configs: Record<string, ResourceConfig> = {
  tasks: {
    title: '任务数据',
    description: '维护任务仓库、发布状态、测试用例和模板图配置。',
    api: adminApi.tasks,
    columns: [
      { key: 'name', label: '任务名称' },
      { key: 'taskType', label: '类型', width: 120 },
      { key: 'publishStatus', label: '发布状态', width: 120 },
      { key: 'difyAppId', label: 'Dify App', width: 180 }
    ],
    fields: [
      { key: 'name', label: '任务名称' },
      { key: 'description', label: '描述' },
      { key: 'difyAppId', label: 'Dify App ID' },
      { key: 'difyApiKey', label: 'Dify API Key' },
      { key: 'taskType', label: '任务类型' },
      { key: 'difficulty', label: '难度' },
      { key: 'publishStatus', label: '发布状态', options: ['DRAFT', 'PUBLISHED'] },
      { key: 'sortOrder', label: '排序', type: 'number' },
      { key: 'templateGraph', label: '模板图 JSON', type: 'json' },
      { key: 'standardStepProtocol', label: '标准演练协议 JSON', type: 'json' },
      { key: 'testCases', label: '测试用例 JSON', type: 'json' }
    ],
    filters: [],
    jsonFields: ['templateGraph', 'standardStepProtocol', 'testCases'],
    canCreate: true,
    canDelete: true
  },
  studentWorkflows: {
    title: '学生工作流',
    description: '按用户、任务和模式查询，维护学生工作流 JSON 与进度状态。',
    api: adminApi.studentWorkflows,
    columns: [
      { key: 'userId', label: '用户' },
      { key: 'taskId', label: '任务' },
      { key: 'mode', label: '模式', width: 120 },
      { key: 'status', label: '状态', width: 120 },
      { key: 'updatedAt', label: '更新时间', width: 180 }
    ],
    fields: [
      { key: 'userId', label: '用户' },
      { key: 'taskId', label: '任务' },
      { key: 'mode', label: '模式', options: ['standard', 'experiment'] },
      { key: 'name', label: '名称' },
      { key: 'status', label: '状态' },
      { key: 'currentStepIndex', label: '当前步骤', type: 'number' },
      { key: 'protocolVersion', label: '协议版本' },
      { key: 'graphData', label: '工作流 JSON 字符串', type: 'json' },
      { key: 'completedSteps', label: '已完成步骤 JSON 字符串', type: 'json' }
    ],
    filters: [
      { key: 'userId', label: '用户' },
      { key: 'taskId', label: '任务' },
      { key: 'mode', label: '模式' }
    ],
    canCreate: true,
    canDelete: true
  },
  executionTraces: {
    title: '执行轨迹',
    description: '维护执行状态、反馈和 Bad Case 标签。删除轨迹时会同步删除对应节点快照。',
    api: adminApi.executionTraces,
    columns: [
      { key: 'userId', label: '用户' },
      { key: 'taskId', label: '任务' },
      { key: 'status', label: '状态', width: 120 },
      { key: 'executionMode', label: '模式', width: 120 },
      { key: 'createdAt', label: '创建时间', width: 180 }
    ],
    fields: [
      { key: 'userId', label: '用户' },
      { key: 'taskId', label: '任务' },
      { key: 'workflowId', label: '工作流 ID' },
      { key: 'runId', label: '运行 ID' },
      { key: 'executionMode', label: '模式', options: ['STANDARD', 'EXPERIMENT'] },
      { key: 'status', label: '状态' },
      { key: 'feedback', label: '反馈', options: ['satisfied', 'unsatisfied'] },
      { key: 'badCaseTag', label: 'Bad Case 标签' },
      { key: 'durationMs', label: '耗时 ms', type: 'number' },
      { key: 'inputs', label: '输入 JSON', type: 'json' },
      { key: 'outputs', label: '输出 JSON', type: 'json' },
      { key: 'parsedLogs', label: '解析日志 JSON', type: 'json' }
    ],
    filters: [
      { key: 'userId', label: '用户' },
      { key: 'taskId', label: '任务' },
      { key: 'status', label: '状态' },
      { key: 'executionMode', label: '模式' }
    ],
    jsonFields: ['inputs', 'outputs', 'parsedLogs'],
    canCreate: true,
    canDelete: true
  },
  executionSnapshots: {
    title: '执行快照',
    description: '执行快照为只读数据，支持按轨迹、用户和任务查询。',
    api: adminApi.executionSnapshots,
    columns: [
      { key: 'executionTraceId', label: '轨迹 ID' },
      { key: 'nodeId', label: '节点' },
      { key: 'nodeIndex', label: '序号', width: 100 },
      { key: 'createdAt', label: '创建时间', width: 180 }
    ],
    fields: [
      { key: 'executionTraceId', label: '轨迹 ID' },
      { key: 'userId', label: '用户' },
      { key: 'taskId', label: '任务' },
      { key: 'nodeId', label: '节点 ID' },
      { key: 'nodeIndex', label: '节点序号', type: 'number' },
      { key: 'snapshotData', label: '快照 JSON', type: 'json' }
    ],
    filters: [
      { key: 'executionTraceId', label: '轨迹 ID' },
      { key: 'userId', label: '用户' },
      { key: 'taskId', label: '任务' }
    ],
    jsonFields: ['snapshotData'],
    readonly: true
  }
}

const config = computed(() => configs[resource.value] || configs.tasks)
const loading = ref(false)
const saving = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const filters = reactive<Record<string, string>>({ keyword: '' })
const drawerVisible = ref(false)
const editingId = ref('')
const form = reactive<Record<string, any>>({})
const selectedRows = ref<any[]>([])
const selectedIds = computed(() => selectedRows.value.map(row => row.id).filter(Boolean))
const userNameMap = ref<Map<string, string>>(new Map())
const taskNameMap = ref<Map<string, string>>(new Map())
const userOptions = computed(() => Array.from(userNameMap.value.entries()).map(([value, label]) => ({ value, label })))
const taskOptions = computed(() => Array.from(taskNameMap.value.entries()).map(([value, label]) => ({ value, label })))

const drawerTitle = computed(() => `${editingId.value ? (config.value.readonly ? '查看' : '编辑') : '新增'}${config.value.title}`)

function formatCell(value: any) {
  if (value === undefined || value === null || value === '') return '-'
  if (typeof value === 'object') return JSON.stringify(value)
  return String(value)
}

function displayCell(row: any, key: string) {
  const value = row[key]
  if (key === 'userId') return value ? (userNameMap.value.get(String(value)) || '未知用户') : '-'
  if (key === 'taskId') return value ? (taskNameMap.value.get(String(value)) || '未知任务') : '-'
  if (key === 'createdAt' || key === 'updatedAt' || key === 'lockedAt') return formatDateTime(value)
  return formatCell(value)
}

function cellClass(key: string, value: any) {
  const normalized = String(value || '').toLowerCase()
  if (key.toLowerCase().includes('status') || key === 'publishStatus') return `status-text status-text--${normalized}`
  return ''
}

function resetForm(row: any = {}) {
  for (const key of Object.keys(form)) delete form[key]
  for (const field of config.value.fields) {
    const value = row[field.key]
    form[field.key] = field.type === 'json' && typeof value === 'object'
      ? JSON.stringify(value, null, 2)
      : value ?? ''
  }
}

async function loadList() {
  loading.value = true
  try {
    const params: Record<string, any> = { page: page.value, size: pageSize.value }
    for (const [key, value] of Object.entries(filters)) {
      if (value && value.trim()) params[key] = value.trim()
    }
    const res = await config.value.api.list(params)
    list.value = res?.items ?? []
    total.value = res?.total ?? 0
    selectedRows.value = []
  } finally {
    loading.value = false
  }
}

async function loadLookups() {
  try {
    const [users, tasks] = await Promise.all([
      loadAllPages(adminApi.users.list),
      loadAllPages(adminApi.tasks.list)
    ])
    userNameMap.value = new Map(users.map((user: any) => [String(user.id), user.username || user.email || '未知用户']))
    taskNameMap.value = new Map(tasks.map((task: any) => [String(task.id), task.name || task.title || '未知任务']))
  } catch (e) {
    console.warn('加载用户/任务名称映射失败', e)
  }
}

async function loadAllPages(listApi: (params: any) => Promise<any>, size = 500) {
  const first = await listApi({ page: 1, size })
  const items = [...(first?.items ?? [])]
  const total = first?.total ?? items.length
  const pages = Math.ceil(total / size)
  for (let pageNo = 2; pageNo <= pages; pageNo++) {
    const res = await listApi({ page: pageNo, size })
    items.push(...(res?.items ?? []))
  }
  return items
}

function resetFilters() {
  for (const key of Object.keys(filters)) filters[key] = ''
  page.value = 1
  loadList()
}

function handleSizeChange() {
  page.value = 1
  loadList()
}

function handleSelectionChange(rows: any[]) {
  selectedRows.value = rows
}

function openCreate() {
  editingId.value = ''
  resetForm()
  drawerVisible.value = true
}

function openEdit(row: any) {
  editingId.value = row.id || ''
  resetForm(row)
  drawerVisible.value = true
}

function buildPayload() {
  const payload: Record<string, any> = {}
  for (const field of config.value.fields) {
    const raw = form[field.key]
    if (raw === '') continue
    if (field.type === 'json') {
      try {
        const parsed = JSON.parse(raw)
        payload[field.key] = config.value.jsonFields?.includes(field.key) ? parsed : raw
      } catch {
        throw new Error(`${field.label} 不是合法 JSON`)
      }
    } else {
      payload[field.key] = raw
    }
  }
  return payload
}

async function saveForm() {
  saving.value = true
  try {
    const payload = buildPayload()
    if (editingId.value) {
      await config.value.api.update(editingId.value, payload)
    } else {
      await config.value.api.create(payload)
    }
    ElMessage.success('已保存')
    drawerVisible.value = false
    loadList()
  } catch (e: any) {
    ElMessage.error(e?.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function confirmDelete(row: any) {
  await ElMessageBox.confirm('确认删除该数据？删除后将不会出现在正常列表中。', '删除确认', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
    confirmButtonClass: 'el-button--danger'
  })
  await config.value.api.delete(row.id)
  ElMessage.success('已删除')
  loadList()
}

async function confirmBatchDelete() {
  if (selectedIds.value.length === 0) {
    ElMessage.warning('请先选择要删除的数据')
    return
  }
  await ElMessageBox.confirm(`确认删除选中的 ${selectedIds.value.length} 条数据？`, '批量删除确认', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
    confirmButtonClass: 'el-button--danger'
  })
  try {
    if (config.value.api.batchDelete) {
      await config.value.api.batchDelete(selectedIds.value)
    } else {
      await Promise.all(selectedIds.value.map(id => config.value.api.delete(id)))
    }
    ElMessage.success('已删除')
    selectedRows.value = []
    loadList()
  } catch (e: any) {
    // Error notification already shown by request interceptor
  }
}

watch(resource, () => {
  page.value = 1
  resetFilters()
})

onMounted(async () => {
  await Promise.all([loadList(), loadLookups()])
})
</script>

<style scoped>
.admin-data-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
  animation: fade-in 0.3s ease-out;
}

@keyframes fade-in {
  from { opacity: 0; transform: translateY(6px); }
  to { opacity: 1; transform: translateY(0); }
}

.data-toolbar {
  display: flex;
  justify-content: space-between;
  gap: 14px;
  align-items: center;
  padding: 14px 18px;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 10px;
  box-shadow: var(--card-shadow);
}

.toolbar-main,
.toolbar-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
}

.filter-input {
  width: 220px;
}

.filter-input--aux {
  width: 180px;
}

.data-panel {
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 10px;
  box-shadow: var(--card-shadow);
  overflow: hidden;
}

.panel-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  padding: 16px 20px;
  border-bottom: 1px solid var(--card-border);
  background: var(--panel-bg);
}

.panel-head__left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.head-accent {
  width: 3px;
  height: 32px;
  border-radius: 2px;
  background: var(--el-color-primary);
  flex-shrink: 0;
}

.panel-head h2 {
  margin: 0 0 2px;
  font-size: 15px;
  font-weight: 700;
  color: var(--text-color);
}

.panel-head p {
  margin: 0;
  font-size: 12.5px;
  color: var(--text-color-secondary);
}

.panel-count {
  padding: 4px 12px;
  border-radius: 999px;
  color: var(--text-color-secondary);
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  font-size: 12.5px;
  white-space: nowrap;
}

.panel-count strong {
  color: var(--text-color);
  font-weight: 700;
}

.data-table {
  width: 100%;
}

.data-table :deep(.el-table__header th) {
  font-weight: 600;
  color: var(--text-color);
  background: var(--surface-muted);
}

.data-table :deep(.el-table__body tr:hover > td) {
  background: var(--admin-table-row-hover);
}

.status-text {
  font-weight: 600;
}

.status-text--published,
.status-text--success,
.status-text--completed {
  color: var(--status-success-color);
}

.status-text--draft,
.status-text--running {
  color: var(--status-running-color);
}

.status-text--failed,
.status-text--error {
  color: var(--status-fail-color);
}

.pagination {
  padding: 14px 18px 16px;
  justify-content: flex-end;
}

.readonly-banner {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
  padding: 10px 14px;
  border-radius: 8px;
  background: var(--status-running-bg);
  color: var(--status-running-color);
  font-size: 13px;
  line-height: 1.5;
  border: 1px solid var(--status-running-color);
}

.readonly-banner .el-icon {
  flex-shrink: 0;
}

.edit-form {
  padding-right: 4px;
}

.edit-form :deep(.el-form-item__label) {
  font-weight: 600;
  color: var(--text-color);
}

.edit-form :deep(.el-form-item) {
  margin-bottom: 18px;
}

.number-input,
.full-control {
  width: 100%;
}

.json-editor :deep(textarea) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, 'Liberation Mono', monospace;
  font-size: 12.5px;
  line-height: 1.6;
  border-radius: 8px;
}

@media (max-width: 760px) {
  .data-toolbar {
    align-items: stretch;
    flex-direction: column;
  }

  .toolbar-main,
  .toolbar-actions,
  .filter-input,
  .filter-input--aux {
    width: 100%;
  }
}
</style>
