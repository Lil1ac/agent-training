<!-- 教师端：操作审计。列表、筛选（操作人、操作类型、时间）、分页。 -->
<template>
  <div class="audit-log-page">
    <header class="page-header">
      <h2 class="page-title">操作审计</h2>
      <p class="page-desc">查看教师与管理员的操作记录，支持按类型和时间范围筛选。</p>
    </header>

    <div class="filter-card">
      <el-form :inline="true" :model="filters" class="filter-form">
        <el-form-item label="操作类型">
          <el-select v-model="filters.action" placeholder="全部" clearable style="width: 160px">
            <el-option label="更新用户角色" value="update_user_role" />
            <el-option label="发布任务" value="publish_task" />
            <el-option label="下架任务" value="unpublish_task" />
            <el-option label="导出报表" value="export_report" />
          </el-select>
        </el-form-item>
        <el-form-item label="开始日期">
          <el-date-picker
            v-model="filters.from"
            type="date"
            placeholder="yyyy-MM-dd"
            value-format="YYYY-MM-DD"
            clearable
            style="width: 160px"
          />
        </el-form-item>
        <el-form-item label="结束日期">
          <el-date-picker
            v-model="filters.to"
            type="date"
            placeholder="yyyy-MM-dd"
            value-format="YYYY-MM-DD"
            clearable
            style="width: 160px"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="loadList">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
        </el-form-item>
      </el-form>
    </div>

    <div v-loading="loading" class="table-card">
      <div class="table-meta">
        <span>当前页 <strong>{{ list.length }}</strong> 条，共 <strong>{{ total }}</strong> 条</span>
      </div>
      <el-table :data="list" stripe class="data-table">
        <el-table-column prop="createdAt" label="时间" width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column prop="operatorId" label="操作人" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ formatEmpty(row.operatorId) }}</template>
        </el-table-column>
        <el-table-column prop="action" label="操作类型" width="140">
          <template #default="{ row }">
            <span class="action-tag" :class="actionClass(row.action)">{{ actionLabel(row.action) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="targetId" label="目标" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ formatEmpty(row.targetId) }}</template>
        </el-table-column>
        <el-table-column prop="summary" label="摘要" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ formatEmpty(row.summary) }}</template>
        </el-table-column>
        <el-table-column prop="ip" label="IP" width="140" show-overflow-tooltip>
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
import auditApi from '@/api/auditApi'
import type { AuditLogItem } from '@/api/auditApi'
import { formatDateTime } from '@/utils/executionTraceFormat'

const loading = ref(false)
const list = ref<AuditLogItem[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)

const filters = reactive({
  action: '' as string,
  from: '' as string,
  to: '' as string
})

function formatEmpty(val: string | undefined | null): string {
  if (val === undefined || val === null || String(val).trim() === '') return '—'
  return String(val).trim()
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
  if (action === 'publish_task' || action === 'unpublish_task') return 'action-tag--task'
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
    list.value = res?.list ?? []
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

onMounted(loadList)
</script>

<style scoped>
.audit-log-page {
  --al-primary: #00b578;
  --al-text: #1a1d21;
  --al-muted: #5c6370;
  --al-border: #e3e6e9;
  --al-bg: #fff;
  --al-bg-page: #f2f4f6;
  --al-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
  padding: 0;
  max-width: 100%;
}

.page-header {
  margin-bottom: 24px;
}

.page-title {
  font-size: 22px;
  font-weight: 700;
  color: var(--al-text);
  margin: 0 0 6px 0;
  letter-spacing: -0.02em;
}

.page-desc {
  font-size: 14px;
  color: var(--al-muted);
  margin: 0;
  line-height: 1.5;
}

.filter-card {
  background: var(--al-bg);
  border-radius: 10px;
  padding: 18px 20px;
  margin-bottom: 20px;
  border: 1px solid var(--al-border);
  box-shadow: var(--al-shadow);
}

.filter-form :deep(.el-form-item) {
  margin-bottom: 0;
  margin-right: 16px;
}

.filter-form :deep(.el-form-item:last-child) {
  margin-right: 0;
}

.table-card {
  background: var(--al-bg);
  border-radius: 10px;
  padding: 20px;
  border: 1px solid var(--al-border);
  box-shadow: var(--al-shadow);
}

.table-meta {
  margin-bottom: 12px;
  font-size: 13px;
  color: var(--al-muted);
}

.table-meta strong {
  color: var(--al-text);
}

.data-table {
  width: 100%;
}

.table-card :deep(.el-table) {
  --el-table-border-color: var(--al-border);
}

.table-card :deep(.el-table th.el-table__cell) {
  font-weight: 600;
  color: var(--al-text);
  background: #fafbfc;
}

.table-card :deep(.el-table__body tr:hover > td) {
  background: rgba(0, 181, 120, 0.04);
}

.action-tag {
  display: inline-block;
  padding: 2px 10px;
  border-radius: 10px;
  font-size: 12px;
  font-weight: 500;
  background: #f0f2f5;
  color: var(--al-muted);
}

.action-tag--task {
  background: rgba(0, 181, 120, 0.1);
  color: #008f5e;
}

.action-tag--user {
  background: rgba(64, 158, 255, 0.1);
  color: #2c6fce;
}

.action-tag--export {
  background: rgba(180, 83, 9, 0.1);
  color: #92400e;
}

.pagination {
  margin-top: 16px;
  justify-content: flex-end;
}
</style>
