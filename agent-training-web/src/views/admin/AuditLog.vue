<!-- 管理端：操作审计。列表、筛选（操作人、操作类型、时间）、分页。 -->
<template>
  <div class="audit-log-page">
    <AdminCollection title="操作记录" :total="total" :loading="loading" @search="applyFilters">
      <template #filters>
        <el-select v-model="filters.action" placeholder="全部操作类型" clearable aria-label="按操作类型筛选">
          <el-option label="更新用户角色" value="update_user_role" />
          <el-option label="发布任务" value="publish_task" />
          <el-option label="下架任务" value="unpublish_task" />
          <el-option label="导出报表" value="export_report" />
        </el-select>
        <el-date-picker
          v-model="filters.from"
          type="date"
          placeholder="开始日期"
          aria-label="开始日期"
          value-format="YYYY-MM-DD"
          clearable
        />
        <el-date-picker
          v-model="filters.to"
          type="date"
          placeholder="结束日期"
          aria-label="结束日期"
          value-format="YYYY-MM-DD"
          clearable
        />
        <el-button type="primary" native-type="submit">查询</el-button>
        <el-button text @click="resetFilters">重置</el-button>
      </template>
      <ResponsiveTable :data="list" empty-text="暂无匹配的审计记录">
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
      </ResponsiveTable>
      <template #pagination>
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="sizes, prev, pager, next"
          :pager-count="5"
          class="pagination"
          @current-change="loadList"
          @size-change="loadList"
        />
      </template>
    </AdminCollection>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import AdminCollection from '@/components/admin/AdminCollection.vue'
import ResponsiveTable from '@/components/common/ResponsiveTable.vue'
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

function applyFilters() {
  page.value = 1
  void loadList()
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
  border-radius: 6px;
  font-size: 12px;
  font-weight: 600;
}

.action-tag--publish {
  background: var(--status-success-bg);
  color: var(--status-success-color);
}

.action-tag--unpublish {
  background: var(--status-fail-bg);
  color: var(--status-fail-color);
}

.action-tag--user {
  background: var(--student-accent-soft);
  color: var(--student-accent);
}

.action-tag--export {
  background: var(--status-running-bg);
  color: var(--status-running-color);
}

</style>
