<!-- 教师端：用户管理。列表、按角色/关键词筛选、编辑角色。 -->
<template>
  <div class="user-manage admin-page">
    <header class="page-header">
      <h2 class="page-title">用户管理</h2>
      <p class="page-desc">查看用户列表，按角色、关键词筛选，支持编辑用户角色。</p>
    </header>

    <div class="filter-card filter-bar">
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
            placeholder="用户名/邮箱"
            clearable
            style="width: 180px"
            @keyup.enter="loadList"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="loadList">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
        </el-form-item>
      </el-form>
    </div>

    <div v-loading="loading" class="table-card table-wrap">
      <el-table :data="list" stripe style="width: 100%">
        <el-table-column prop="username" label="用户名" min-width="120" show-overflow-tooltip />
        <el-table-column prop="email" label="邮箱" min-width="160" show-overflow-tooltip />
        <el-table-column prop="role" label="角色" width="100">
          <template #default="{ row }">
            <el-tag size="small">{{ roleLabel(row.role) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" fixed="right" width="140">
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
      width="400px"
      destroy-on-close
      @close="editRoleForm.role = ''"
    >
      <el-form :model="editRoleForm" label-width="80px">
        <el-form-item label="用户">
          <span>{{ editingUser?.username }}</span>
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="editRoleForm.role" placeholder="请选择角色" style="width: 100%">
            <el-option label="学生" value="student" />
            <el-option label="教师" value="teacher" />
            <el-option label="管理员" value="admin" />
          </el-select>
        </el-form-item>
      </el-form>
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
  padding: 0;
}
.page-header {
  margin-bottom: 24px;
}
.page-title {
  font-size: 20px;
  font-weight: 600;
  color: var(--teacher-text, #1a1a1a);
  margin: 0 0 8px 0;
  letter-spacing: -0.02em;
}
.page-desc {
  font-size: 14px;
  color: var(--teacher-muted, #606266);
  margin: 0;
  line-height: 1.5;
}
.filter-card {
  background: var(--teacher-card, #fff);
  border-radius: var(--teacher-radius, 8px);
  padding: 20px;
  margin-bottom: 20px;
  border: 1px solid var(--teacher-border, #eef0f5);
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
}
.filter-form :deep(.el-form-item) {
  margin-bottom: 0;
}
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
.table-wrap :deep(.el-table) {
  --el-table-border-color: var(--teacher-border, #eef0f5);
}
.pagination {
  margin-top: 16px;
  justify-content: flex-end;
}
</style>
