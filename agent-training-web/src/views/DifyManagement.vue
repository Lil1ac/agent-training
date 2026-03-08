<template>
  <div class="dify-management-container">
    <div class="dashboard-grid">
      <!-- 左侧栏：应用列表 -->
      <div class="grid-column left-column">
        <div class="glass-card full-height">
          <div class="card-header">
            <h2 class="card-title">应用列表</h2>
            <el-button type="primary" size="small" :icon="Plus" @click="showCreateDialog = true">新建应用</el-button>
          </div>
          
          <div class="search-bar">
            <el-input
              v-model="searchQuery"
              placeholder="搜索应用名称或ID..."
              prefix-icon="Search"
              clearable
            />
          </div>

          <div class="app-list-container" v-loading="loading">
            <el-scrollbar>
              <div v-if="appItems.length === 0" class="empty-state">
                <el-empty description="暂无应用数据" />
              </div>
              <template v-else>
                <div
                  v-for="app in appItems"
                  :key="app.id"
                  class="app-item"
                  @click="selectedApp = app"
                  :class="{ 'is-selected': selectedApp?.id === app.id }"
                >
                  <div class="app-icon" :style="{ backgroundColor: app.icon_background || '#E0E7FF' }">
                    {{ app.icon || '🤖' }}
                  </div>
                  <div class="app-info">
                    <h3 class="app-name">{{ app.name }}</h3>
                    <div class="app-meta">
                      <el-tag size="small" :type="app.mode === 'workflow' ? 'success' : 'primary'">{{ app.mode }}</el-tag>
                      <span class="app-date">{{ formatDate(app.created_at) }}</span>
                    </div>
                  </div>
                  <div class="app-actions">
                    <el-button link type="danger" :icon="Delete" @click.stop="handleDeleteApp(app)" />
                  </div>
                </div>
                <div v-if="appTotal > pageSize" class="app-pagination">
                  <Pagination
                    :total="appTotal"
                    v-model:current-page="appPage"
                    :page-size="pageSize"
                    layout="prev, pager, next"
                  />
                </div>
              </template>
            </el-scrollbar>
          </div>
        </div>
      </div>

      <!-- 右侧栏：详情与操作 -->
      <div class="grid-column right-column">
        <!-- API 连接测试 -->
        <div class="glass-card">
          <div class="card-header">
            <h2 class="card-title">API 连接测试</h2>
          </div>
          <div class="card-content">
            <el-form :model="apiTestForm" label-position="top">
              <el-form-item label="API Endpoint">
                <el-input v-model="apiTestForm.endpoint" placeholder="https://api.dify.ai/v1" />
              </el-form-item>
              <el-form-item label="API Key">
                <el-input v-model="apiTestForm.apiKey" type="password" show-password placeholder="sk-..." />
              </el-form-item>
              <div class="form-actions">
                <el-button type="warning" :loading="testLoading" @click="handleTestConnection">测试连接</el-button>
              </div>
            </el-form>
            <div v-if="testResult" class="test-result" :class="testResult.success ? 'success' : 'error'">
              <p>{{ testResult.message }}</p>
              <pre v-if="testResult.data">{{ JSON.stringify(testResult.data, null, 2) }}</pre>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- Create App Dialog -->
    <el-dialog v-model="showCreateDialog" title="创建新应用" width="30%" class="glass-dialog">
      <el-form :model="createForm" label-width="80px">
        <el-form-item label="名称">
          <el-input v-model="createForm.name" />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="createForm.mode" placeholder="选择应用类型" clearable>
            <el-option label="Chatbot" value="chatbot" />
            <el-option label="Workflow" value="workflow" />
            <el-option label="Agent" value="agent" />
          </el-select>
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="createForm.description" type="textarea" />
        </el-form-item>
      </el-form>
      <template #footer>
        <span class="dialog-footer">
          <el-button @click="showCreateDialog = false">取消</el-button>
          <el-button type="primary" @click="handleCreateApp">创建</el-button>
        </span>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'
import { Plus, Delete } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import appApi from '@/api/appApi'
import Pagination from '@/components/common/Pagination.vue'
import type { DifyApp } from '@/api/types'

const loading = ref(false)
const testLoading = ref(false)
const showCreateDialog = ref(false)
const searchQuery = ref('')
const appPage = ref(1)
const appTotal = ref(0)
const pageSize = 20
const appItems = ref<DifyApp[]>([])
const selectedApp = ref<DifyApp | null>(null)

const apiTestForm = ref({
  endpoint: 'https://api.dify.ai/v1',
  apiKey: ''
})

const createForm = ref({
  name: '',
  mode: 'chatbot',
  description: ''
})

const testResult = ref<{ success: boolean; message: string; data?: any } | null>(null)

const formatDate = (date: string | number | undefined) => {
  if (!date) return ''
  return new Date(date).toLocaleDateString()
}

const fetchApps = async () => {
  loading.value = true
  try {
    const res = await appApi.getAppPage({
      page: appPage.value,
      pageSize,
      keyword: searchQuery.value?.trim() || undefined
    })
    appItems.value = Array.isArray(res.items) ? res.items : []
    appTotal.value = typeof res.total === 'number' ? res.total : 0
  } catch (error) {
    ElMessage.error('获取应用列表失败')
    console.error(error)
  } finally {
    loading.value = false
  }
}

// 搜索词变化时回到第一页并拉取；页码变化时拉取
let lastKeyword = ''
watch([searchQuery, appPage], ([keyword, page]) => {
  const normalized = (keyword || '').trim()
  if (normalized !== lastKeyword) {
    lastKeyword = normalized
    if (page !== 1) {
      appPage.value = 1
      return
    }
  }
  fetchApps()
}, { immediate: true })

const handleCreateApp = async () => {
  if (!createForm.value.name) {
    ElMessage.warning('请输入应用名称')
    return
  }
  
  try {
    await appApi.createApp(createForm.value)
    ElMessage.success('创建成功')
    showCreateDialog.value = false
    fetchApps()
    createForm.value = { name: '', mode: 'chatbot', description: '' }
  } catch (error) {
    ElMessage.error('创建失败')
    console.error(error)
  }
}

const handleDeleteApp = async (app: DifyApp) => {
  try {
    await ElMessageBox.confirm(`确定要删除应用 "${app.name}" 吗？`, '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
    
    await appApi.deleteApp(app.id)
    ElMessage.success('删除成功')
    if (selectedApp.value?.id === app.id) {
      selectedApp.value = null
    }
    fetchApps()
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error('删除失败')
      console.error(error)
    }
  }
}

const handleTestConnection = async () => {
  testLoading.value = true
  testResult.value = null
  try {
    const res = await appApi.testConnection(apiTestForm.value)
    testResult.value = {
      success: true,
      message: '连接成功',
      data: res
    }
  } catch (error: any) {
    testResult.value = {
      success: false,
      message: error.message || '连接失败'
    }
  } finally {
    testLoading.value = false
  }
}

</script>

<style scoped>
/* Scoped 样式 */
.dify-management-container {
  padding: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--bg-color);
}

.dashboard-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 24px;
  flex: 1;
  min-height: 0;
  padding: 18px;
}

.glass-card {
  background: rgba(255, 255, 255, 0.7);
  backdrop-filter: blur(20px);
  border-radius: 16px;
  border: 1px solid rgba(255, 255, 255, 0.3);
  box-shadow: 0 8px 32px rgba(0, 0, 0, 0.05);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.full-height {
  height: 100%;
}

.card-header {
  padding: 20px;
  border-bottom: 1px solid rgba(0, 0, 0, 0.05);
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.card-title {
  font-size: 18px;
  font-weight: 600;
  color: var(--text-color);
  margin: 0;
}

.card-content {
  padding: 20px;
  flex: 1;
  overflow-y: auto;
}

.search-bar {
  padding: 20px;
  padding-bottom: 0;
}

.app-list-container {
  flex: 1;
  overflow: hidden;
  padding: 20px;
}

.app-pagination {
  margin-top: 16px;
  display: flex;
  justify-content: center;
}

.app-item {
  display: flex;
  align-items: center;
  padding: 16px;
  border-radius: 12px;
  margin-bottom: 12px;
  background: rgba(255, 255, 255, 0.5);
  transition: all 0.3s ease;
  cursor: pointer;
  border: 1px solid transparent;
}

.app-item:hover {
  background: rgba(255, 255, 255, 0.8);
  transform: translateY(-2px);
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.05);
}

.app-item.is-selected {
  background: white;
  border-color: var(--primary-color);
  box-shadow: 0 4px 12px rgba(var(--primary-color-rgb), 0.1);
}

.app-icon {
  width: 48px;
  height: 48px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
  margin-right: 16px;
}

.app-info {
  flex: 1;
}

.app-name {
  font-size: 16px;
  font-weight: 600;
  margin-bottom: 4px;
  color: var(--text-color);
}

.app-meta {
  display: flex;
  align-items: center;
  gap: 8px;
}

.app-date {
  font-size: 12px;
  color: var(--text-color-secondary);
}

.mb-4 {
  margin-bottom: 24px;
}

.form-actions {
  margin-top: 24px;
  display: flex;
  justify-content: flex-end;
}

.test-result {
  margin-top: 20px;
  padding: 16px;
  border-radius: 8px;
  font-size: 14px;
}

.test-result.success {
  background: rgba(16, 185, 129, 0.1);
  color: #10b981;
}

.test-result.error {
  background: rgba(239, 68, 68, 0.1);
  color: #ef4444;
}

/* 玻璃态弹窗样式 */
:deep(.glass-dialog) {
  background: rgba(255, 255, 255, 0.9);
  backdrop-filter: blur(20px);
  border-radius: 16px;
  box-shadow: 0 24px 48px rgba(0, 0, 0, 0.1);
}

:deep(.el-dialog__header) {
  border-bottom: 1px solid rgba(0, 0, 0, 0.05);
  margin-right: 0;
}

:deep(.el-dialog__footer) {
  border-top: 1px solid rgba(0, 0, 0, 0.05);
}
</style>
