<!-- 教师端：用户管理。列表、按角色/关键词筛选、编辑角色。 -->
<template>
  <div class="user-manage">
    <header class="page-header">
      <h2 class="page-title">用户管理</h2>
      <p class="page-desc">查看用户列表，按角色与关键词筛选，支持编辑用户角色。</p>
    </header>

    <div class="filter-card">
      <el-form :inline="true" :model="filters" class="filter-form">
        <el-form-item label="角色">
          <el-select v-model="filters.role" placeholder="全部" clearable style="width: 120px">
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
            style="width: 200px"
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
    list.value = res?.list ?? []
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
  --um-primary: #00b578;
  --um-text: #1a1d21;
  --um-muted: #5c6370;
  --um-border: #e3e6e9;
  --um-bg: #fff;
  --um-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
  padding: 0;
  max-width: 100%;
}

.page-header {
  margin-bottom: 24px;
}

.page-title {
  font-size: 22px;
  font-weight: 700;
  color: var(--um-text);
  margin: 0 0 6px 0;
  letter-spacing: -0.02em;
}

.page-desc {
  font-size: 14px;
  color: var(--um-muted);
  margin: 0;
  line-height: 1.5;
}

.filter-card {
  background: var(--um-bg);
  border-radius: 10px;
  padding: 18px 20px;
  margin-bottom: 20px;
  border: 1px solid var(--um-border);
  box-shadow: var(--um-shadow);
}

.filter-form :deep(.el-form-item) {
  margin-bottom: 0;
  margin-right: 16px;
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
  background: #fafbfc;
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
  background: #e8f5e9;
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
  background: rgba(0, 181, 120, 0.1);
  color: #008f5e;
}

.role-tag--teacher {
  background: rgba(64, 158, 255, 0.1);
  color: #2c6fce;
}

.role-tag--admin {
  background: rgba(180, 83, 9, 0.1);
  color: #92400e;
}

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
  background: #f6f7f9;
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
</style>
