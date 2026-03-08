<!-- 教师端：操作审计。列表、筛选（操作人、操作类型、时间）、分页。 -->
<template>
  <div class="audit-log-page">
    <header class="page-header">
      <h2 class="page-title">操作审计</h2>
      <p class="page-desc">查看教师/管理员操作记录，支持按操作类型、时间筛选。</p>
    </header>

    <div class="filter-bar">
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

    <div v-loading="loading" class="table-wrap">
      <el-table :data="list" stripe style="width: 100%">
        <el-table-column prop="createdAt" label="时间" width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column prop="operatorId" label="操作人ID" width="280" show-overflow-tooltip>
          <template #default="{ row }">{{ formatEmpty(row.operatorId) }}</template>
        </el-table-column>
        <el-table-column prop="action" label="操作类型" width="140">
          <template #default="{ row }">{{ actionLabel(row.action) }}</template>
        </el-table-column>
        <el-table-column prop="targetId" label="目标" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ formatEmpty(row.targetId) }}</template>
        </el-table-column>
        <el-table-column prop="summary" label="摘要" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">{{ formatEmpty(row.summary) }}</template>
        </el-table-column>
        <el-table-column prop="ip" label="IP" width="120" show-overflow-tooltip>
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
  padding: 0;
}
.page-header {
  margin-bottom: 20px;
}
.page-title {
  font-size: 18px;
  font-weight: 600;
  color: #1a1a1a;
  margin: 0 0 8px 0;
}
.page-desc {
  font-size: 13px;
  color: #606266;
  margin: 0;
}
.filter-bar {
  margin-bottom: 16px;
}
.filter-form :deep(.el-form-item) {
  margin-bottom: 12px;
}
.table-wrap {
  min-height: 200px;
}
.pagination {
  margin-top: 16px;
  justify-content: flex-end;
}
</style>
