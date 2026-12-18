<template>
  <div class="admin-data-page">
    <AdminCollection :title="config.title" :description="config.description" :total="total" :loading="loading" @search="applyFilters">
      <template v-if="config.canCreate || config.canDelete" #actions>
        <el-button v-if="config.canDelete && selectedIds.length" type="danger" plain :icon="Delete" @click="confirmBatchDelete">
          删除所选（{{ selectedIds.length }}）
        </el-button>
        <el-button v-if="config.canCreate" type="primary" :icon="Plus" @click="openCreate">新增{{ config.title }}</el-button>
      </template>
      <template #filters>
        <el-input v-if="config.keyword" v-model="filters.keyword" clearable placeholder="关键词搜索" :prefix-icon="Search" class="collection-keyword" aria-label="关键词搜索" />
        <template v-for="filter in config.filters" :key="filter.key">
          <el-select v-if="filter.key === 'userId'" v-model="filters[filter.key]" clearable filterable placeholder="用户" :aria-label="filter.label">
            <el-option v-for="option in userOptions" :key="option.value" :label="option.label" :value="option.value" />
          </el-select>
          <el-select v-else-if="filter.key === 'taskId'" v-model="filters[filter.key]" clearable filterable placeholder="任务" :aria-label="filter.label">
            <el-option v-for="option in taskOptions" :key="option.value" :label="option.label" :value="option.value" />
          </el-select>
          <el-select v-else-if="filter.key === 'mode' || filter.key === 'executionMode'" v-model="filters[filter.key]" clearable placeholder="模式" :aria-label="filter.label">
            <el-option v-for="option in config.fields.find(field => field.key === filter.key)?.options" :key="option" :label="displayValue(filter.key, option)" :value="option" />
          </el-select>
          <el-input v-else-if="filter.key === 'executionTraceId'" v-model="filters.executionTraceId" clearable aria-label="轨迹 ID" placeholder="输入轨迹 ID" class="trace-filter">
            <template #prefix>轨迹</template>
          </el-input>
          <el-input
            v-else
            v-model="filters[filter.key]"
            clearable
            :placeholder="filter.label"
            :aria-label="filter.label"
          />
        </template>

        <el-button type="primary" native-type="submit">查询</el-button>
        <el-button text @click="resetFilters">重置</el-button>
      </template>
      <ResponsiveTable :data="list" empty-text="暂无数据" @selection-change="handleSelectionChange">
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
        <el-table-column label="操作" fixed="right" :width="resource === 'executionTraces' ? 222 : config.canDelete ? 146 : 88" align="center">
          <template #default="{ row }">
            <RouterLink
              v-if="resource === 'executionTraces' && row.id"
              class="snapshot-link"
              :to="{ name: 'admin-execution-snapshots', query: { executionTraceId: row.id } }"
            >查看快照</RouterLink>
            <el-button link type="primary" size="small" :icon="config.readonly ? View : Edit" @click="openEdit(row)">
              {{ config.readonly ? '查看' : '编辑' }}
            </el-button>
            <el-button v-if="config.canDelete" link type="danger" size="small" :icon="Delete" @click="confirmDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </ResponsiveTable>
      <template #pagination>
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :page-sizes="[10, 20, 50, 100]"
          :total="total"
          layout="sizes, prev, pager, next"
          :pager-count="5"
          class="pagination"
          @current-change="loadList"
          @size-change="handleSizeChange"
        />
      </template>
    </AdminCollection>

    <el-drawer v-model="drawerVisible" :title="drawerTitle" size="min(560px, 100vw)" destroy-on-close class="data-drawer">
      <div v-if="config.readonly" class="readonly-banner">
        <el-icon><InfoFilled /></el-icon>
        <span>执行快照为只读记录。</span>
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
            <el-option v-for="option in field.options" :key="option" :label="displayValue(field.key, option)" :value="option" />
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
import AdminCollection from '@/components/admin/AdminCollection.vue'
import ResponsiveTable from '@/components/common/ResponsiveTable.vue'
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete, Edit, InfoFilled, Plus, Search, View } from '@element-plus/icons-vue'
import adminApi from '@/api/adminApi'
import { formatDateTime, traceStatusLabel } from '@/utils/executionTraceFormat'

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
  keyword?: boolean
}

const route = useRoute()
const router = useRouter()
const resource = computed(() => route.meta.resource as string)

const configs: Record<string, ResourceConfig> = {
  tasks: {
    title: '任务数据',
    description: '维护任务仓库、发布状态、测试用例和模板图配置。',
    api: adminApi.tasks,
    keyword: true,
    columns: [
      { key: 'name', label: '任务名称' },
      { key: 'taskType', label: '类型', width: 120 },
      { key: 'publishStatus', label: '发布状态', width: 120 },
      { key: 'workflowMode', label: '工作流模式', width: 140 }
    ],
    fields: [
      { key: 'name', label: '任务名称' },
      { key: 'description', label: '描述' },
      { key: 'workflowMode', label: '工作流模式' },

      { key: 'taskType', label: '任务类型' },
      { key: 'difficulty', label: '难度' },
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
    keyword: true,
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
    description: '维护执行状态。删除轨迹时会同步删除对应节点快照。',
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
const filterKeys = computed(() => {
  const keys = config.value.filters.map(field => field.key)
  return config.value.keyword ? ['keyword', ...keys] : keys
})
let listRequest = 0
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
  return displayValue(key, value)
}

const modeNames: Record<string, string> = { STANDARD: '标准演练', EXPERIMENT: '自由实验' }
const progressNames: Record<string, string> = { NOT_STARTED: '未开始', IN_PROGRESS: '进行中', SUBMITTED: '已提交' }
const publishNames: Record<string, string> = { PUBLISHED: '已发布', DRAFT: '草稿' }

function displayValue(key: string, value: unknown) {
  const original = formatCell(value)
  const code = original.toUpperCase()
  if (key === 'mode' || key === 'executionMode') return modeNames[code] ?? original
  if (key === 'publishStatus') return publishNames[code] ?? original
  if (key === 'status' && resource.value === 'studentWorkflows') return progressNames[code] ?? original
  if (key === 'status' && resource.value === 'executionTraces') return traceStatusLabel(original)
  return original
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
  const requestId = ++listRequest
  loading.value = true
  try {
    const params: Record<string, any> = { page: page.value, size: pageSize.value }
    for (const key of filterKeys.value) {
      const value = route.query[key]
      if (typeof value === 'string' && value.trim()) params[key] = value.trim()
    }
    const res = await config.value.api.list(params)
    // 四个管理路由复用本组件，慢响应不能改写后续页面的结果。
    if (requestId !== listRequest) return
    list.value = res?.items ?? []
    total.value = res?.total ?? 0
    selectedRows.value = []
  } finally {
    if (requestId === listRequest) loading.value = false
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

function applyFilters() {
  const query = { ...route.query }
  for (const key of filterKeys.value) {
    const value = filters[key]?.trim()
    if (value) query[key] = value
    else delete query[key]
  }
  const target = { path: route.path, query, hash: route.hash }
  if (router.resolve(target).fullPath !== route.fullPath) {
    void router.push(target)
  } else {
    page.value = 1
    void loadList()
  }
}

function resetFilters() {
  for (const key of Object.keys(filters)) filters[key] = ''
  applyFilters()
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

watch([resource, () => route.query], () => {
  if (!configs[resource.value]) return
  for (const key of Object.keys(filters)) delete filters[key]
  for (const key of filterKeys.value) {
    const value = route.query[key]
    filters[key] = typeof value === 'string' ? value : ''
  }
  drawerVisible.value = false
  selectedRows.value = []
  list.value = []
  total.value = 0
  page.value = 1
  void loadList()
}, { immediate: true })

onMounted(loadLookups)
onBeforeUnmount(() => { listRequest++ })
</script>

<style scoped>
.admin-data-page :deep(.collection-filters .trace-filter) {
  width: min(100%, 370px);
  font-variant-numeric: tabular-nums;
}
.trace-filter :deep(.el-input__prefix) {
  margin-inline-end: 8px;
  color: var(--student-muted);
}
@container admin-collection (max-width: 600px) {
  .admin-data-page :deep(.collection-filters .trace-filter) { flex-basis: 100%; }
}
.snapshot-link {
  display: inline-flex;
  align-items: center;
  margin-inline-end: 12px;
  padding-block: 3px;
  color: var(--student-accent);
  font-size: 13px;
  font-weight: 600;
  text-decoration: none;
}
.snapshot-link:hover, .snapshot-link:focus-visible { text-decoration: underline; }
.status-text {
  display: inline-flex;
  padding: 2px 8px;
  border-radius: 6px;
  background: var(--status-default-bg);
  color: var(--student-muted);
  font-size: 12px;
  font-weight: 600;
}
.status-text--published, .status-text--success, .status-text--succeeded, .status-text--completed {
  background: var(--status-success-bg);
  color: var(--status-success-color);
}
.status-text--running, .status-text--in_progress, .status-text--queued {
  background: var(--status-running-bg);
  color: var(--status-running-color);
}
.status-text--failed, .status-text--error {
  background: var(--status-fail-bg);
  color: var(--status-fail-color);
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

</style>
