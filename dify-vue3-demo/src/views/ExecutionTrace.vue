<template>
  <div class="execution-trace-container">
    <div class="trace-page-header glass-panel">
      <h2 class="trace-page-title">我的执行记录</h2>
      <p class="trace-page-desc">仅展示当前账号下的执行记录</p>
    </div>
    <!-- 筛选栏 -->
    <div class="filter-bar glass-panel">
      <el-input
        v-model="searchQuery"
        placeholder="搜索 Run ID..."
        class="custom-search"
        clearable
        @clear="onSearchOrFilterChange"
        @keyup.enter="onSearchOrFilterChange"
      >
        <template #prefix>
          <el-icon><Search /></el-icon>
        </template>
      </el-input>
      
      <el-select 
        v-model="filters.status" 
        placeholder="状态筛选" 
        class="custom-select" 
        clearable
        @change="onFilterChange"
      >
        <el-option label="成功" value="SUCCEEDED" />
        <el-option label="失败" value="FAILED" />
        <el-option label="运行中" value="RUNNING" />
      </el-select>
      
      <el-button type="primary" class="refresh-btn" @click="loadTraces" circle :icon="Refresh" title="刷新当前页" />
    </div>
      
    <!-- 瀑布流网格卡片 -->
    <div v-loading="loading" class="trace-grid-wrapper">
      <el-empty v-if="!currentUserId" description="请先登录后查看执行记录" :image-size="80" />
      <el-empty v-else-if="!loading && traces.length === 0" description="暂无执行记录" />
      
      <div class="trace-grid" v-else-if="currentUserId">
        <div v-for="trace in traces" :key="trace.id" class="trace-card-wrapper">
          <div class="glass-card trace-card" @click="viewTrace(trace)">
            <div class="card-top">
              <div class="trace-id">
                <span class="hash">#</span>{{ (trace.runId || trace.executionId || trace.id || '').toString().substring(0, 8) || 'N/A' }}
              </div>
              <div class="status-badge" :class="getStatusClass(trace.status)">
                <span class="status-dot"></span>
                {{ trace.status }}
              </div>
            </div>
            
            <div class="card-content">
              <div class="info-row">
                <span class="label">任务 ID</span>
                <span class="value">{{ trace.taskId }}</span>
              </div>
              <div class="info-row">
                <span class="label">用户</span>
                <span class="value">{{ trace.userId }}</span>
              </div>
              <div class="info-row">
                <span class="label">耗时</span>
                <span class="value font-mono">{{ trace.durationMs || 0 }} ms</span>
              </div>
            </div>
            
            <div class="card-footer">
              <span class="time">{{ formatDate(trace.createdAt) }}</span>
              <div class="action-icon">
                <el-icon><ArrowRight /></el-icon>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
      
    <!-- 有总条数或当前页有数据时显示分页（避免 total 未返回时看不到分页） -->
    <div class="pagination-container" v-if="total > 0 || traces.length > 0">
      <Pagination
        :total="total > 0 ? total : traces.length"
        :current-page="currentPage"
        :page-size="pageSize"
        :page-sizes="[12, 24, 60]"
        layout="total, sizes, prev, pager, next"
        @update:current-page="onPageChange"
        @update:page-size="onSizeChange"
      />
    </div>
    
    <!-- 执行轨迹详情模态框 -->
    <el-dialog
      v-model="showTraceDetail"
      title="执行详情"
      width="600px"
      class="glass-dialog"
      destroy-on-close
      align-center
    >
      <div v-if="currentTrace" class="trace-detail">
        <div class="detail-header">
          <span class="detail-id">#{{ currentTrace.runId || currentTrace.executionId || currentTrace.id }}</span>
          <el-tag :type="getStatusType(currentTrace.status)">{{ currentTrace.status }}</el-tag>
        </div>
        
        <div class="detail-section">
          <h4>输入参数</h4>
          <div class="code-box">
            <pre>{{ formatJson(currentTrace.inputs) }}</pre>
          </div>
        </div>
        
        <div class="detail-section">
          <h4>输出结果</h4>
          <div class="code-box">
            <pre>{{ formatJson(currentTrace.outputs) }}</pre>
          </div>
        </div>
        
        <div class="detail-section" v-if="currentTrace.parsedLogs">
          <h4>解析日志</h4>
          <div class="code-box logs">
            <pre>{{ formatJson(currentTrace.parsedLogs) }}</pre>
          </div>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, onMounted, watch } from 'vue'
import { Search, Refresh, ArrowRight } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import useAuth from '@/composables/useAuth'
import executionTraceApi from '@/api/executionTraceApi'
import type { ExecutionTrace } from '@/api/types'
import Pagination from '@/components/common/Pagination.vue'

const { user } = useAuth()
const currentUserId = computed(() => user.value?.id || '')

const loading = ref(false)
const traces = ref<ExecutionTrace[]>([])
const searchQuery = ref('')
const filters = ref({ status: '' })
const currentPage = ref(1)
const pageSize = ref(12)
const total = ref(0)

const showTraceDetail = ref(false)
const currentTrace = ref<ExecutionTrace | null>(null)

const loadTraces = async () => {
  if (!currentUserId.value) {
    traces.value = []
    total.value = 0
    return
  }
  loading.value = true
  try {
    const params = {
      userId: currentUserId.value,
      page: currentPage.value,
      size: pageSize.value,
      ...(searchQuery.value?.trim() ? { keyword: searchQuery.value.trim() } : {}),
      ...(filters.value.status ? { status: filters.value.status } : {})
    }
    const res = await executionTraceApi.getExecutionTraceList(params)
    traces.value = res?.list ?? []
    total.value = typeof res?.total === 'number' && res.total >= 0 ? res.total : 0
  } catch (error) {
    console.error('加载执行记录失败', error)
    ElMessage.error('加载执行记录失败')
    traces.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

/** 搜索或筛选变更时回到第一页再拉取 */
const onSearchOrFilterChange = () => {
  currentPage.value = 1
  loadTraces()
}

/** 状态下拉变更时回到第一页再拉取 */
const onFilterChange = () => {
  currentPage.value = 1
  loadTraces()
}

const viewTrace = (trace: ExecutionTrace) => {
  currentTrace.value = trace
  showTraceDetail.value = true
}

const formatDate = (dateStr?: string) => {
  if (!dateStr) return 'N/A'
  return new Date(dateStr).toLocaleString()
}

const unescapeUnicodeInStrings = (val: any): any => {
  if (typeof val === 'string') {
    return val.replace(/\\u([0-9a-fA-F]{4})/g, (_, hex) => String.fromCharCode(parseInt(hex, 16)))
  }
  if (Array.isArray(val)) return val.map(unescapeUnicodeInStrings)
  if (val && typeof val === 'object') {
    const out: Record<string, any> = {}
    for (const k of Object.keys(val)) out[k] = unescapeUnicodeInStrings(val[k])
    return out
  }
  return val
}

const formatJson = (data: any) => {
  if (!data) return 'None'
  try {
    let obj = data
    if (typeof data === 'string') {
      obj = JSON.parse(data)
    }
    return JSON.stringify(unescapeUnicodeInStrings(obj), null, 2)
  } catch (e) {
    return typeof data === 'string' ? data : String(data)
  }
}

const getStatusClass = (status: string) => {
  const s = status?.toUpperCase()
  return {
    'status-success': s === 'SUCCESS' || s === 'SUCCEEDED' || s === 'COMPLETED',
    'status-failed': s === 'FAILED' || s === 'ERROR',
    'status-running': s === 'RUNNING' || s === 'PROCESSING'
  }
}

const getStatusType = (status: string) => {
  const s = status?.toUpperCase()
  if (s === 'SUCCESS' || s === 'SUCCEEDED' || s === 'COMPLETED') return 'success'
  if (s === 'FAILED' || s === 'ERROR') return 'danger'
  if (s === 'RUNNING' || s === 'PROCESSING') return 'primary'
  return 'info'
}

const onSizeChange = (val: number) => {
  pageSize.value = val
  currentPage.value = 1
  loadTraces()
}

const onPageChange = (val: number) => {
  currentPage.value = val
  loadTraces()
}

onMounted(() => {
  loadTraces()
})

watch(currentUserId, () => {
  loadTraces()
})
</script>

<style scoped>
.execution-trace-container {
  padding: 18px;
  height: 100%;
  display: flex;
  flex-direction: column;
  background-color: #f8fafc;
}

.trace-page-header {
  margin-bottom: 16px;
}

.trace-page-title {
  margin: 0 0 4px;
  font-size: 18px;
  font-weight: 700;
  color: #0f172a;
}

.trace-page-desc {
  margin: 0;
  font-size: 13px;
  color: #64748b;
}

.glass-panel {
  background: rgba(255, 255, 255, 0.7);
  backdrop-filter: blur(12px);
  border-radius: 12px;
  border: 1px solid rgba(255, 255, 255, 0.5);
  padding: 16px;
  display: flex;
  gap: 16px;
  align-items: center;
  margin-bottom: 24px;
}

.custom-search {
  width: 300px;
}

.custom-select {
  width: 150px;
}

.trace-grid-wrapper {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}

.trace-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 20px;
}

.glass-card {
  background: rgba(255, 255, 255, 0.85);
  backdrop-filter: blur(12px);
  border-radius: 16px;
  border: 1px solid rgba(255, 255, 255, 0.5);
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.05);
  padding: 20px;
  transition: all 0.3s ease;
  cursor: pointer;
  position: relative;
  overflow: hidden;
}

.glass-card:hover {
  transform: translateY(-4px);
  box-shadow: 0 12px 30px rgba(0, 0, 0, 0.08);
}

.card-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}

.trace-id {
  font-family: 'JetBrains Mono', monospace;
  font-weight: 600;
  color: #333;
}

.hash {
  color: #999;
  margin-right: 2px;
}

.status-badge {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 600;
  padding: 4px 8px;
  border-radius: 20px;
}

.status-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: currentColor;
}

.status-success { background: rgba(0, 181, 120, 0.1); color: #00B578; }
.status-failed { background: rgba(255, 77, 79, 0.1); color: #FF4D4F; }
.status-running { background: rgba(59, 130, 246, 0.1); color: #3B82F6; }

.card-content {
  margin-bottom: 16px;
}

.info-row {
  display: flex;
  justify-content: space-between;
  margin-bottom: 8px;
  font-size: 13px;
}

.label {
  color: #666;
}

.value {
  color: #333;
  font-weight: 500;
}

.font-mono {
  font-family: 'JetBrains Mono', monospace;
}

.card-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-top: 12px;
  border-top: 1px solid rgba(0,0,0,0.05);
}

.time {
  font-size: 12px;
  color: #999;
}

.action-icon {
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background: rgba(0,0,0,0.05);
  display: flex;
  align-items: center;
  justify-content: center;
  color: #666;
  transition: all 0.2s;
}

.glass-card:hover .action-icon {
  background: #00B578;
  color: white;
}

.pagination-container {
  flex-shrink: 0;
  margin-top: 16px;
  padding: 12px 0;
  display: flex;
  justify-content: center;
  align-items: center;
  background: rgba(255, 255, 255, 0.7);
  backdrop-filter: blur(8px);
  border-radius: 12px;
  border: 1px solid rgba(0, 0, 0, 0.06);
}

/* 详情模态框样式 */
.detail-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 24px;
}

.detail-id {
  font-size: 18px;
  font-weight: 600;
  font-family: 'JetBrains Mono', monospace;
}

.detail-section {
  margin-bottom: 20px;
}

.detail-section h4 {
  font-size: 14px;
  color: #666;
  margin-bottom: 8px;
}

.code-box {
  background: #f8fafc;
  border-radius: 8px;
  padding: 12px;
  font-family: 'JetBrains Mono', monospace;
  font-size: 13px;
  overflow-x: auto;
  border: 1px solid #e2e8f0;
}

.code-box.logs {
  background: #1e293b;
  color: #e2e8f0;
  border: none;
}
</style>
