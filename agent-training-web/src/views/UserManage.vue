<template>
  <div class="user-manage">
    <div class="filter-card">
      <div class="filter-bar">
        <div class="filter-bar__fields">
          <el-select v-model="filters.role" placeholder="全部角色" clearable class="filter-select filter-select--role">
            <el-option label="学生" value="student" />
            <el-option label="教师" value="teacher" />
            <el-option label="管理员" value="admin" />
          </el-select>
          <el-input v-model="filters.keyword" placeholder="搜索用户名 / 邮箱" clearable :prefix-icon="Search" class="filter-input" @keyup.enter="loadList" />
        </div>
        <div class="filter-bar__actions">
          <el-button type="primary" :icon="Search" @click="loadList">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
          <el-button type="success" :icon="Plus" @click="openCreate">新增用户</el-button>
          <el-button type="danger" plain :icon="Delete" :disabled="selectedIds.length === 0" @click="batchDelete">批量删除</el-button>
        </div>
      </div>
    </div>

    <div v-loading="loading" class="table-card">
      <div class="table-head">
        <div class="table-head__left">
          <span class="head-accent"></span>
          <div>
            <h2>用户列表</h2>
            <p>维护账号基础资料、角色和登录密码</p>
          </div>
        </div>
        <span class="table-meta">共 <strong>{{ total }}</strong> 条记录</span>
      </div>
      <el-table :data="list" stripe class="data-table" @selection-change="handleSelectionChange">
        <el-table-column type="selection" width="48" />
        <el-table-column label="用户" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="user-cell">
              <span class="user-avatar" :class="avatarClass(row.role)">{{ (row.username || '?').charAt(0).toUpperCase() }}</span>
              <div class="user-cell__info">
                <span class="user-name">{{ row.username || '-' }}</span>
                <span class="user-email">{{ row.email || '-' }}</span>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="role" label="角色" width="110">
          <template #default="{ row }">
            <span class="role-tag" :class="roleClass(row.role)">{{ roleLabel(row.role) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" fixed="right" width="180" align="center">
          <template #default="{ row }">
            <el-button type="primary" link size="small" :icon="Edit" @click="openEdit(row)">编辑</el-button>
            <el-button type="danger" link size="small" :icon="Delete" @click="deleteUser(row)">删除</el-button>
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
        @size-change="handleSizeChange"
      />
    </div>

    <el-dialog v-model="editorVisible" :title="editorMode === 'create' ? '新增用户' : '编辑用户'" width="520px" destroy-on-close class="user-dialog" @close="resetEditor">
      <div class="user-dialog-body">
        <div v-if="editingUser" class="user-dialog-profile">
          <span class="user-dialog-avatar" :class="avatarClass(editingUser.role)">{{ (editingUser.username || '?').charAt(0).toUpperCase() }}</span>
          <div>
            <div class="user-dialog-username">{{ editingUser.username || '-' }}</div>
            <div class="user-dialog-email">{{ editingUser.email || '' }}</div>
          </div>
        </div>
        <el-form :model="editorForm" label-position="top" class="user-dialog-form">
          <el-form-item label="用户名" required>
            <el-input v-model="editorForm.username" placeholder="请输入用户名" />
          </el-form-item>
          <el-form-item label="邮箱">
            <el-input v-model="editorForm.email" placeholder="请输入邮箱" />
          </el-form-item>
          <el-form-item label="头像地址">
            <el-input v-model="editorForm.avatar" placeholder="请输入头像地址" />
          </el-form-item>
          <el-form-item label="角色" required>
            <el-select v-model="editorForm.role" placeholder="请选择角色" style="width: 100%">
              <el-option label="学生" value="student" />
              <el-option label="教师" value="teacher" />
              <el-option label="管理员" value="admin" />
            </el-select>
          </el-form-item>
          <el-form-item :label="editorMode === 'create' ? '密码' : '重置密码'">
            <el-input v-model="editorForm.password" type="password" show-password :placeholder="editorMode === 'create' ? '请输入初始密码' : '不填写则不修改密码'" />
          </el-form-item>
        </el-form>
      </div>
      <template #footer>
        <el-button @click="editorVisible = false">取消</el-button>
        <el-button type="primary" :loading="saveLoading" @click="saveUser">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete, Edit, Plus, Search } from '@element-plus/icons-vue'
import userApi from '@/api/userApi'
import type { UserDTO } from '@/api/userApi'
import { formatDateTime } from '@/utils/executionTraceFormat'

const loading = ref(false)
const list = ref<UserDTO[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const selectedRows = ref<UserDTO[]>([])
const selectedIds = computed(() => selectedRows.value.map(row => row.id).filter(Boolean))

const filters = reactive({
  role: '',
  keyword: ''
})

const editorVisible = ref(false)
const editorMode = ref<'create' | 'edit'>('create')
const editingUser = ref<UserDTO | null>(null)
const saveLoading = ref(false)
const editorForm = reactive({
  username: '',
  email: '',
  avatar: '',
  role: 'student',
  password: ''
})

function roleLabel(role: string | undefined) {
  const r = (role || '').toLowerCase()
  if (r === 'student') return '学生'
  if (r === 'teacher') return '教师'
  if (r === 'admin') return '管理员'
  return role || '-'
}

function roleClass(role: string | undefined) {
  const r = (role || '').toLowerCase()
  if (r === 'admin') return 'role-tag--admin'
  if (r === 'teacher') return 'role-tag--teacher'
  return 'role-tag--student'
}

function avatarClass(role: string | undefined) {
  const r = (role || '').toLowerCase()
  if (r === 'admin') return 'user-avatar--admin'
  if (r === 'teacher') return 'user-avatar--teacher'
  return 'user-avatar--student'
}

async function loadList() {
  loading.value = true
  try {
    const res = await userApi.listUsers({
      role: filters.role || undefined,
      keyword: filters.keyword.trim() || undefined,
      page: page.value,
      size: pageSize.value
    })
    list.value = res?.items ?? []
    total.value = res?.total ?? 0
    selectedRows.value = []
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

function handleSizeChange() {
  page.value = 1
  loadList()
}

function handleSelectionChange(rows: UserDTO[]) {
  selectedRows.value = rows
}

function openCreate() {
  editorMode.value = 'create'
  editingUser.value = null
  Object.assign(editorForm, { username: '', email: '', avatar: '', role: 'student', password: '' })
  editorVisible.value = true
}

function openEdit(row: UserDTO) {
  editorMode.value = 'edit'
  editingUser.value = row
  Object.assign(editorForm, {
    username: row.username || '',
    email: row.email || '',
    avatar: row.avatar || '',
    role: (row.role || 'student').toLowerCase(),
    password: ''
  })
  editorVisible.value = true
}

function resetEditor() {
  editingUser.value = null
  saveLoading.value = false
}

function buildPayload() {
  const payload: Partial<UserDTO> = {
    username: editorForm.username.trim(),
    email: editorForm.email.trim() || undefined,
    avatar: editorForm.avatar.trim() || undefined,
    role: editorForm.role
  }
  const password = editorForm.password.trim()
  if (password) payload.password = password
  return payload
}

async function saveUser() {
  const payload = buildPayload()
  if (!payload.username) {
    ElMessage.warning('请输入用户名')
    return
  }
  if (!payload.role) {
    ElMessage.warning('请选择角色')
    return
  }
  if (editorMode.value === 'create' && !payload.password) {
    ElMessage.warning('请输入初始密码')
    return
  }

  saveLoading.value = true
  try {
    if (editorMode.value === 'create') {
      await userApi.createUser(payload)
      ElMessage.success('用户已创建')
    } else if (editingUser.value?.id) {
      await userApi.updateUser(editingUser.value.id, payload)
      ElMessage.success('用户已更新')
    }
    editorVisible.value = false
    loadList()
  } catch (e) {
    console.error('保存用户失败', e)
    ElMessage.error('保存失败')
  } finally {
    saveLoading.value = false
  }
}

async function deleteUser(row: UserDTO) {
  if (!row.id) return
  await ElMessageBox.confirm(`确认删除用户“${row.username || row.email || '未知用户'}”？`, '删除确认', {
    confirmButtonText: '删除',
    cancelButtonText: '取消',
    type: 'warning',
    confirmButtonClass: 'el-button--danger'
  })
  await userApi.deleteUser(row.id)
  ElMessage.success('用户已删除')
  if (list.value.length === 1 && page.value > 1) page.value -= 1
  loadList()
}

async function batchDelete() {
  if (selectedIds.value.length === 0) {
    ElMessage.warning('请先选择要删除的用户')
    return
  }
  await ElMessageBox.confirm(`确认删除选中的 ${selectedIds.value.length} 个用户？`, '批量删除确认', {
    confirmButtonText: '删除',
    cancelButtonText: '取消',
    type: 'warning',
    confirmButtonClass: 'el-button--danger'
  })
  await userApi.batchDeleteUsers(selectedIds.value)
  ElMessage.success('用户已删除')
  selectedRows.value = []
  loadList()
}

loadList()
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
  animation: fade-in 0.3s ease-out;
}

@keyframes fade-in {
  from { opacity: 0; transform: translateY(6px); }
  to { opacity: 1; transform: translateY(0); }
}

.filter-card {
  background: var(--um-bg);
  border-radius: 10px;
  padding: 14px 18px;
  margin-bottom: 16px;
  border: 1px solid var(--um-border);
  box-shadow: var(--um-shadow);
}

.filter-bar,
.filter-bar__fields,
.filter-bar__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
}

.filter-bar {
  justify-content: space-between;
}

.filter-input {
  width: 240px;
}

.filter-select--role {
  width: 150px;
}

.table-card {
  background: var(--um-bg);
  border-radius: 10px;
  padding: 0;
  border: 1px solid var(--um-border);
  box-shadow: var(--um-shadow);
  overflow: hidden;
}

.table-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  padding: 16px 20px;
  border-bottom: 1px solid var(--um-border);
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
  background: var(--um-primary);
  flex-shrink: 0;
}

.table-head h2 {
  margin: 0 0 2px;
  font-size: 15px;
  font-weight: 700;
  color: var(--um-text);
}

.table-head p {
  margin: 0;
  font-size: 12.5px;
  color: var(--um-muted);
}

.table-meta {
  padding: 4px 12px;
  border-radius: 999px;
  background: var(--um-bg);
  border: 1px solid var(--um-border);
  font-size: 12.5px;
  color: var(--um-muted);
  white-space: nowrap;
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
  background: var(--admin-table-row-hover);
}

.user-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}

.user-avatar,
.user-dialog-avatar {
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  font-weight: 700;
}

.user-avatar {
  width: 34px;
  height: 34px;
  font-size: 13px;
}

.user-dialog-avatar {
  width: 42px;
  height: 42px;
  font-size: 16px;
}

.user-avatar--student {
  background: var(--status-success-bg);
  color: var(--status-success-color);
}

.user-avatar--teacher {
  background: var(--status-running-bg);
  color: var(--status-running-color);
}

.user-avatar--admin {
  background: var(--admin-warning-soft);
  color: var(--el-color-warning);
}

.user-cell__info {
  display: flex;
  flex-direction: column;
  min-width: 0;
  gap: 2px;
}

.user-name {
  font-weight: 600;
  color: var(--um-text);
}

.user-email {
  font-size: 12px;
  color: var(--um-muted);
}

.role-tag {
  display: inline-block;
  padding: 2px 10px;
  border-radius: 10px;
  font-size: 12px;
  font-weight: 600;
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
  background: var(--admin-warning-soft);
  color: var(--el-color-warning);
}

.pagination {
  padding: 14px 18px 16px;
  justify-content: flex-end;
}

.user-dialog-body {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.user-dialog-profile {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px 16px;
  background: var(--panel-bg);
  border-radius: 10px;
}

.user-dialog-username {
  font-size: 15px;
  font-weight: 600;
  color: var(--um-text);
}

.user-dialog-email {
  font-size: 13px;
  color: var(--um-muted);
  margin-top: 2px;
}

.user-dialog-form {
  margin-top: 4px;
}

.user-dialog-form :deep(.el-form-item__label) {
  font-weight: 600;
  color: var(--um-text);
}

@media (max-width: 720px) {
  .filter-card {
    padding: 14px;
  }

  .filter-bar,
  .filter-bar__fields,
  .filter-bar__actions,
  .filter-input,
  .filter-select--role {
    width: 100%;
  }

  .table-head {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
