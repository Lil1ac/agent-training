<!-- 教师端：用户管理。列表、按角色/关键词筛选、编辑角色。 -->
<template>
  <div class="user-manage">
    <div class="filter-card">
      <el-form :inline="true" :model="filters" class="filter-form">
        <el-form-item label="角色">
          <el-select v-model="filters.role" placeholder="全部" clearable class="filter-control filter-control--role">
            <el-option label="学生" value="student" />
            <el-option label="教师" value="teacher" />
            <el-option label="管理员" value="admin" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词">
          <el-input
            v-model="filters.keyword"
            placeholder="用户名 / 邮箱"
            clearable
            class="filter-control"
            @keyup.enter="loadList"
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
        <el-table-column label="用户" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="user-cell">
              <span class="user-avatar">{{ (row.username || '?').charAt(0).toUpperCase() }}</span>
              <span class="user-name">{{ row.username || '—' }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="email" label="邮箱" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ row.email || '—' }}</template>
        </el-table-column>
        <el-table-column prop="role" label="角色" width="110">
          <template #default="{ row }">
            <span class="role-tag" :class="roleClass(row.role)">{{ roleLabel(row.role) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" fixed="right" width="120" align="center">
          <template #default="{ row }">
            <el-button type="primary" link size="small" @click="openEditRole(row)">编辑角色</el-button>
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

    <el-dialog
      v-model="editRoleVisible"
      title="编辑角色"
      width="420px"
      destroy-on-close
      class="role-dialog"
      @close="editRoleForm.role = ''"
    >
      <div class="role-dialog-body">
        <div class="role-dialog-user">
          <span class="role-dialog-avatar">{{ (editingUser?.username || '?').charAt(0).toUpperCase() }}</span>
          <div>
            <div class="role-dialog-username">{{ editingUser?.username || '—' }}</div>
            <div class="role-dialog-email">{{ editingUser?.email || '' }}</div>
          </div>
        </div>
        <el-form :model="editRoleForm" label-position="top" class="role-dialog-form">
          <el-form-item label="角色">
            <el-select v-model="editRoleForm.role" placeholder="请选择角色" style="width: 100%">
              <el-option label="学生" value="student" />
              <el-option label="教师" value="teacher" />
              <el-option label="管理员" value="admin" />
            </el-select>
          </el-form-item>
        </el-form>
      </div>
      <template #footer>
        <el-button @click="editRoleVisible = false">取消</el-button>
        <el-button type="primary" :loading="saveRoleLoading" @click="saveRole">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import userApi from '@/api/userApi'
import type { UserDTO } from '@/api/userApi'
import { formatDateTime } from '@/utils/executionTraceFormat'

const loading = ref(false)
const list = ref<UserDTO[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)

const filters = reactive({
  role: '' as string,
  keyword: '' as string
})

const editRoleVisible = ref(false)
const editingUser = ref<UserDTO | null>(null)
const editRoleForm = reactive({ role: '' as string })
const saveRoleLoading = ref(false)

function roleLabel(role: string | undefined) {
  const r = (role || '').toLowerCase()
  if (r === 'student') return '学生'
  if (r === 'teacher') return '教师'
  if (r === 'admin') return '管理员'
  return role || '—'
}

function roleClass(role: string | undefined) {
  const r = (role || '').toLowerCase()
  if (r === 'admin') return 'role-tag--admin'
  if (r === 'teacher') return 'role-tag--teacher'
  return 'role-tag--student'
}

async function loadList() {
  loading.value = true
  try {
    const res = await userApi.listUsers({
      role: filters.role || undefined,
      keyword: filters.keyword?.trim() || undefined,
      page: page.value,
      size: pageSize.value
    })
    list.value = res?.items ?? []
    total.value = res?.total ?? 0
  } catch (e) {
    console.error('加载用户列表失败', e)
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  filters.role = ''
  filters.keyword = ''
  page.value = 1
  loadList()
}

function openEditRole(row: UserDTO) {
  editingUser.value = row
  editRoleForm.role = (row.role || '').toLowerCase() || 'student'
  editRoleVisible.value = true
}

async function saveRole() {
  if (!editingUser.value?.id) return
  if (!editRoleForm.role) {
    ElMessage.warning('请选择角色')
    return
  }
  saveRoleLoading.value = true
  try {
    await userApi.updateUser(editingUser.value.id, { role: editRoleForm.role })
    ElMessage.success('角色已更新')
    editRoleVisible.value = false
    loadList()
  } catch (e) {
    ElMessage.error('更新失败')
  } finally {
    saveRoleLoading.value = false
  }
}

onMounted(loadList)
</script>

<style scoped>
.user-manage {
  --um-primary: var(--el-color-primary);
  --um-text: var(--text-color);
  --um-muted: var(--text-color-secondary);
  --um-border: var(--card-border);
  --um-bg: var(--card-bg);
  --um-shadow: var(--card-shadow);
  padding: 0;
  max-width: 100%;
}

.filter-card {
  background: var(--um-bg);
  border-radius: 10px;
  padding: 18px 20px;
  margin-bottom: 20px;
  border: 1px solid var(--um-border);
  box-shadow: var(--um-shadow);
}

.filter-form {
  display: flex;
  flex-wrap: wrap;
  gap: 12px 16px;
}

.filter-form :deep(.el-form-item) {
  margin-bottom: 0;
  margin-right: 0;
}

.filter-form :deep(.el-form-item:last-child) {
  margin-right: 0;
}

.table-card {
  background: var(--um-bg);
  border-radius: 10px;
  padding: 20px;
  border: 1px solid var(--um-border);
  box-shadow: var(--um-shadow);
  overflow-x: auto;
}

.table-meta {
  margin-bottom: 12px;
  font-size: 13px;
  color: var(--um-muted);
}

.table-meta strong {
  color: var(--um-text);
}

.data-table {
  width: 100%;
}

.table-card :deep(.el-table) {
  --el-table-border-color: var(--um-border);
}

.table-card :deep(.el-table th.el-table__cell) {
  font-weight: 600;
  color: var(--um-text);
  background: var(--surface-muted);
}

.table-card :deep(.el-table__body tr:hover > td) {
  background: rgba(0, 181, 120, 0.04);
}

.user-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}

.user-avatar {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  background: var(--primary-light);
  color: var(--um-primary);
  font-size: 13px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.user-name {
  font-weight: 500;
  color: var(--um-text);
}

.role-tag {
  display: inline-block;
  padding: 2px 10px;
  border-radius: 10px;
  font-size: 12px;
  font-weight: 500;
}

.role-tag--student {
  background: var(--status-success-bg);
  color: var(--status-success-color);
}

.role-tag--teacher {
  background: var(--status-running-bg);
  color: var(--status-running-color);
}

.role-tag--admin {
  background: rgba(255, 153, 0, 0.12);
  color: var(--el-color-warning);}

.pagination {
  margin-top: 16px;
  justify-content: flex-end;
}

.role-dialog-body {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.role-dialog-user {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px 16px;
  background: var(--panel-bg);
  border-radius: 10px;
}

.role-dialog-avatar {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  background: var(--um-primary);
  color: #fff;
  font-size: 16px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.role-dialog-username {
  font-size: 15px;
  font-weight: 600;
  color: var(--um-text);
}

.role-dialog-email {
  font-size: 13px;
  color: var(--um-muted);
  margin-top: 2px;
}

.role-dialog-form {
  margin-top: 4px;
}

.role-dialog-form :deep(.el-form-item__label) {
  font-weight: 600;
  color: var(--um-text);
}

.filter-control {
  width: clamp(180px, 24vw, 240px);
}

.filter-control--role {
  width: clamp(120px, 16vw, 160px);
}

@media (max-width: 720px) {
  .filter-card,
  .table-card {
    padding: 14px;
  }

  .filter-form {
    display: grid;
    grid-template-columns: 1fr;
  }

  .filter-control,
  .filter-control--role {
    width: 100%;
  }
}
</style>
