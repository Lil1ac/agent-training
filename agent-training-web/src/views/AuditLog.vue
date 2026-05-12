<!-- 管理端：操作审计。列表、筛选（操作人、操作类型、时间）、分页。 -->
<template>
  <div class="audit-log-page">
    <div class="filter-card">
      <div class="filter-bar">
        <div class="filter-bar__fields">
          <el-select v-model="filters.action" placeholder="全部操作类型" clearable class="filter-select">
            <el-option label="更新用户角色" value="update_user_role" />
            <el-option label="发布任务" value="publish_task" />
            <el-option label="下架任务" value="unpublish_task" />
            <el-option label="导出报表" value="export_report" />
          </el-select>
          <el-date-picker
            v-model="filters.from"
            type="date"
            placeholder="开始日期"
            value-format="YYYY-MM-DD"
            clearable
            class="filter-date"
          />
          <el-date-picker
            v-model="filters.to"
            type="date"
            placeholder="结束日期"
            value-format="YYYY-MM-DD"
            clearable
            class="filter-date"
          />
        </div>
        <div class="filter-bar__actions">
          <el-button type="primary" :icon="Search" @click="loadList">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
        </div>
      </div>
    </div>

    <div v-loading="loading" class="table-card">
      <div class="table-head">
        <div class="table-head__left">
          <span class="head-accent"></span>
          <div>
            <h2>审计记录</h2>
            <p>审计日志为只读数据，用于追踪管理员与关键业务操作。</p>
          </div>
        </div>
        <span class="table-meta">共 <strong>{{ total }}</strong> 条</span>
      </div>
      <el-table :data="list" stripe class="data-table">
        <el-table-column label="时间" width="190" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="time-cell">{{ formatDateTime(row.createdAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作人" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="operator-cell">
              <span class="operator-avatar">{{ operatorName(row.operatorId).charAt(0).toUpperCase() }}</span>
              <span>{{ operatorName(row.operatorId) }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="操作类型" width="140">
          <template #default="{ row }">
            <span class="action-tag" :class="actionClass(row.action)">{{ actionLabel(row.action) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="目标" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ targetName(row.targetId) }}</template>
        </el-table-column>
        <el-table-column label="摘要" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ formatEmpty(row.summary) }}</template>
        </el-table-column>
        <el-table-column label="IP" width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ formatEmpty(row.ip) }}</template>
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
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { Search } from '@element-plus/icons-vue'
import auditApi from '@/api/auditApi'
import type { AuditLogItem } from '@/api/auditApi'
import userApi from '@/api/userApi'
import adminApi from '@/api/adminApi'
import { formatDateTime } from '@/utils/executionTraceFormat'

const loading = ref(false)
const list = ref<AuditLogItem[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const userNameMap = ref<Map<string, string>>(new Map())
const taskNameMap = ref<Map<string, string>>(new Map())

const filters = reactive({
  action: '' as string,
  from: '' as string,
  to: '' as string
})

function formatEmpty(val: string | undefined | null): string {
  if (val === undefined || val === null || String(val).trim() === '') return '—'
  return String(val).trim()
}

function operatorName(operatorId?: string | null): string {
  if (!operatorId) return '-'
  return userNameMap.value.get(String(operatorId)) || '未知用户'
}

function targetName(targetId?: string | null): string {
  if (!targetId) return '-'
  const key = String(targetId)
  return userNameMap.value.get(key) || taskNameMap.value.get(key) || '未知目标'
}

async function loadUserNames() {
  try {
    const [users, tasks] = await Promise.all([
      loadAllPages(userApi.listUsers),
      loadAllPages(adminApi.tasks.list)
    ])
    userNameMap.value = new Map(users.map(user => [String(user.id), user.username || user.email || '未知用户']))
    taskNameMap.value = new Map(tasks.map((task: any) => [String(task.id), task.name || task.title || '未知任务']))
  } catch (e) {
    console.warn('加载审计用户名称映射失败', e)
  }
}

async function loadAllPages<T = any>(listApi: (params: any) => Promise<any>, size = 500): Promise<T[]> {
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

function actionLabel(action: string) {
  const map: Record<string, string> = {
    update_user_role: '更新用户角色',
    publish_task: '发布任务',
    unpublish_task: '下架任务',
    export_report: '导出报表'
  }
  return map[action] || action || '—'
}

function actionClass(action: string) {
  if (action === 'publish_task') return 'action-tag--publish'
  if (action === 'unpublish_task') return 'action-tag--unpublish'
  if (action === 'update_user_role') return 'action-tag--user'
  if (action === 'export_report') return 'action-tag--export'
  return ''
}

async function loadList() {
  loading.value = true
  try {
    const res = await auditApi.getLogs({
      action: filters.action || undefined,
      from: filters.from || undefined,
      to: filters.to || undefined,
      page: page.value,
      size: pageSize.value
    })
    list.value = res?.items ?? []
    total.value = res?.total ?? 0
  } catch (e) {
    console.error('加载审计日志失败', e)
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  filters.action = ''
  filters.from = ''
  filters.to = ''
  page.value = 1
  loadList()
}

onMounted(() => {
  loadList()
  loadUserNames()
})
</script>

<style scoped>
.audit-log-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
  animation: fade-in 0.3s ease-out;
}

@keyframes fade-in {
  from { opacity: 0; transform: translateY(6px); }
  to { opacity: 1; transform: translateY(0); }
}

/* ===== Filter Card ===== */
.filter-card {
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 10px;
  padding: 14px 18px;
  box-shadow: var(--card-shadow);
}

.filter-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.filter-bar__fields {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.filter-bar__actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.filter-select {
  width: 170px;
}

.filter-date {
  width: 160px;
}

/* ===== Table Card ===== */
.table-card {
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 10px;
  box-shadow: var(--card-shadow);
  overflow: hidden;
}

.table-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  padding: 16px 20px;
  border-bottom: 1px solid var(--card-border);
  background: var(--panel-bg);
}

.table-head__left {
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

.table-head h2 {
  margin: 0 0 2px;
  font-size: 15px;
  font-weight: 700;
  color: var(--text-color);
}

.table-head p {
  margin: 0;
  font-size: 12.5px;
  color: var(--text-color-secondary);
}

.table-meta {
  padding: 4px 12px;
  border-radius: 999px;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  font-size: 12.5px;
  color: var(--text-color-secondary);
  white-space: nowrap;
}

.table-meta strong {
  color: var(--text-color);
  font-weight: 700;
}

.data-table {
  width: 100%;
}

.table-card :deep(.el-table th.el-table__cell) {
  font-weight: 600;
  color: var(--text-color);
  background: var(--surface-muted);
}

.table-card :deep(.el-table__body tr:hover > td) {
  background: var(--admin-table-row-hover);
}

/* ===== Time cell ===== */
.time-cell {
  font-variant-numeric: tabular-nums;
  font-size: 13px;
}

/* ===== Operator ===== */
.operator-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.operator-avatar {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: var(--surface-muted);
  color: var(--text-color-secondary);
  font-size: 11px;
  font-weight: 650;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

/* ===== Action tags ===== */
.action-tag {
  display: inline-block;
  padding: 2px 10px;
  border-radius: 10px;
  font-size: 12px;
  font-weight: 600;
}

.action-tag--publish {
  background: rgba(0,181,120,0.1);
  color: #00B578;
}

.action-tag--unpublish {
  background: rgba(239,68,68,0.08);
  color: #ef4444;
}

.action-tag--user {
  background: rgba(59,130,246,0.1);
  color: #3b82f6;
}

.action-tag--export {
  background: rgba(139,92,246,0.1);
  color: #8b5cf6;
}

/* ===== Pagination ===== */
.pagination {
  padding: 14px 18px 16px;
  justify-content: flex-end;
}

/* ===== Responsive ===== */
@media (max-width: 720px) {
  .filter-bar {
    flex-direction: column;
    align-items: stretch;
  }
  .filter-bar__fields {
    flex-direction: column;
  }
  .filter-select,
  .filter-date {
    width: 100%;
  }
  .filter-bar__actions {
    flex-wrap: wrap;
  }
}
</style>
