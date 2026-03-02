<!--
  工作流执行页：左侧选择任务与应用、填写参数并执行，右侧展示执行结果与日志。
  路由：/workflow-execution
-->
<template>
  <div class="workflow-execution-container">
    <div class="execution-grid">
      <!-- 左侧栏：配置 -->
      <div class="grid-column left-column">
        <div class="glass-card full-height">
          <div class="card-header">
            <h2 class="card-title">执行配置</h2>
          </div>
          
          <el-form :model="executionForm" label-position="top" class="execution-form">
            <!-- 任务选择 -->
            <el-form-item label="选择任务">
              <el-select 
                v-model="selectedTaskId" 
                placeholder="请选择任务" 
                style="width: 100%" 
                @change="loadTaskDetails"
                filterable
                clearable
                class="custom-select"
              >
                <template #prefix>
                  <el-icon><List /></el-icon>
                </template>
                <el-option
                  v-for="task in tasks"
                  :key="task.id"
                  :label="task.name"
                  :value="task.id"
                />
              </el-select>
            </el-form-item>

            <!-- 任务详情（条件显示） -->
            <div v-if="selectedTask" class="task-info-box">
              <div class="info-row">
                <span class="label">描述:</span>
                <span class="value">{{ selectedTask.description || '无描述' }}</span>
              </div>
            </div>

            <el-divider v-if="selectedTask" />

            <!-- 执行参数 -->
            <template v-if="selectedTask">
              <el-form-item label="用户 ID" required>
                <el-input v-model="executionForm.userId" placeholder="请输入用户ID" :prefix-icon="User" />
              </el-form-item>
              
              <el-form-item label="目标应用 (Dify)" required>
                <el-select v-model="executionForm.appId" placeholder="请选择应用" style="width: 100%" filterable clearable>
                  <template #prefix>
                    <el-icon><Connection /></el-icon>
                  </template>
                  <el-option-group label="高级聊天 (Advanced Chat)">
                    <el-option v-for="app in apps['advanced-chat']" :key="app.id" :label="app.name" :value="app.id" />
                  </el-option-group>
                  <el-option-group label="工作流 (Workflow)">
                    <el-option v-for="app in apps['workflow']" :key="app.id" :label="app.name" :value="app.id" />
                  </el-option-group>
                  <el-option-group label="普通聊天 (Chat)">
                    <el-option v-for="app in apps['chat']" :key="app.id" :label="app.name" :value="app.id" />
                  </el-option-group>
                  <el-option-group label="其他 (Other)">
                    <el-option v-for="app in apps['other']" :key="app.id" :label="app.name" :value="app.id" />
                  </el-option-group>
                </el-select>
              </el-form-item>

              <el-form-item label="输入文本">
                <el-input 
                  v-model="executionForm.inputText" 
                  type="textarea" 
                  :rows="3" 
                  placeholder="请输入用于测试的文本内容" 
                />
              </el-form-item>

              <el-form-item>
                <el-button 
                  type="primary" 
                  class="execute-btn" 
                  @click="executeWorkflow" 
                  :loading="executing"
                  :icon="VideoPlay"
                >
                  开始执行
                </el-button>
              </el-form-item>
            </template>
            
            <div v-else class="empty-placeholder">
              <el-empty description="请先选择一个任务以继续" :image-size="100" />
            </div>
          </el-form>
        </div>
      </div>

      <!-- 右侧栏：结果与日志 -->
      <div class="grid-column right-column">
        <div class="glass-card full-height" v-loading="executing" element-loading-text="正在执行工作流...">
          <div class="card-header">
            <h2 class="card-title">执行结果</h2>
            <el-tag v-if="executionResult" :type="getStatusType(executionResult.status)" effect="dark">
              {{ executionResult.status }}
            </el-tag>
          </div>

          <div v-if="executionResult" class="result-content">
            <div class="metrics-row">
              <div class="metric-item">
                <span class="metric-label">执行 ID</span>
                <span class="metric-value code-font">{{ executionResult.executionId }}</span>
              </div>
              <div class="metric-item">
                <span class="metric-label">耗时</span>
                <span class="metric-value">{{ executionResult.durationMs }} ms</span>
              </div>
            </div>

            <div class="result-section">
              <h3 class="section-title">输出结果</h3>
              <div class="code-box">
                <pre>{{ JSON.stringify(executionResult.outputs, null, 2) }}</pre>
              </div>
            </div>

            <div class="result-section" v-if="executionResult.parsedLogs">
              <h3 class="section-title">执行日志</h3>
              <div class="code-box logs">
                <pre>{{ JSON.stringify(executionResult.parsedLogs, null, 2) }}</pre>
              </div>
            </div>
          </div>

          <div v-else class="empty-state-result">
            <div class="placeholder-icon">🚀</div>
            <p>等待执行...</p>
            <span class="sub-text">在左侧配置并启动工作流</span>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { List, User, Connection, VideoPlay } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import taskApi from '@/api/taskApi'
import studentWorkflowApi from '@/api/studentWorkflowApi'
import appApi from '@/api/appApi'
import type { Task, ExecuteStudentWorkflowRequest, DifyApp } from '@/api/types'

const tasks = ref<Task[]>([])
const selectedTaskId = ref('')
const selectedTask = ref<Task | null>(null)
const executing = ref(false)
// 应用列表按 Dify 模式分类：advanced-chat / workflow / chat / other
const apps = ref<Record<string, DifyApp[]>>({
  'advanced-chat': [],
  'workflow': [],
  'chat': [],
  'other': []
})
const executionForm = ref({
  userId: 'user-001',
  appId: '',
  taskId: '',
  graphData: '{"nodes": [], "edges": []}',
  inputText: '你好，请测试这个工作流'
})
const executionResult = ref<any>(null)

// 加载全部任务列表
async function loadTasks() {
  try {
    const response = await taskApi.getAllTasks()
    tasks.value = response || []
  } catch (error) {
    console.error('加载任务失败:', error)
    ElMessage.error('加载任务失败')
  }
}

// 选择任务时写入表单并清空上次执行结果
async function loadTaskDetails(id: string) {
  const task = tasks.value.find(t => t.id === id)
  if (task) {
    selectedTask.value = task
    executionForm.value.taskId = task.id
    executionResult.value = null
  }
}

// 拉取 Dify 应用列表并按 mode 分类
async function loadApps() {
  try {
    const response = await appApi.getAppList()
    const appsList = Array.isArray(response) ? response : []
    Object.keys(apps.value).forEach(key => { apps.value[key] = [] })
    appsList.forEach(app => {
      if (app.mode === 'advanced-chat') apps.value['advanced-chat'].push(app)
      else if (app.mode === 'workflow') apps.value['workflow'].push(app)
      else if (app.mode === 'chat') apps.value['chat'].push(app)
      else apps.value['other'].push(app)
    })
  } catch (error) {
    console.error('Failed to load Dify apps:', error)
    ElMessage.error('加载应用列表失败')
  }
}

// 提交执行请求，失败时展示模拟错误结果便于调试
async function executeWorkflow() {
  if (!executionForm.value.appId || !executionForm.value.taskId) {
    ElMessage.warning('请填写所有必填项')
    return
  }
  executing.value = true
  executionResult.value = null
  try {
    const requestBody: ExecuteStudentWorkflowRequest = {
      userId: executionForm.value.userId,
      appId: executionForm.value.appId,
      taskId: executionForm.value.taskId,
      inputs: { query: executionForm.value.inputText },
      graph: JSON.parse(executionForm.value.graphData || '{}')
    }
    const res = await studentWorkflowApi.executeWorkflow(requestBody)
    executionResult.value = res
    ElMessage.success('执行完成')
  } catch (error) {
    console.error('执行失败:', error)
    ElMessage.error('执行失败')
    executionResult.value = {
      status: 'failed',
      executionId: 'exec-' + Date.now(),
      durationMs: 120,
      outputs: { error: 'API 连接失败，显示模拟错误' },
      parsedLogs: ['步骤 1: 初始化失败', '错误: 连接被拒绝']
    }
  } finally {
    executing.value = false
  }
}

// 执行状态对应的 Element 标签 type
function getStatusType(status: string) {
  switch (status) {
    case 'succeeded': return 'success'
    case 'failed': return 'danger'
    case 'running': return 'primary'
    default: return 'info'
  }
}

onMounted(() => {
  loadTasks()
  loadApps()
})
</script>

<style scoped>
.workflow-execution-container {
  padding: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
}

.execution-grid {
  display: grid;
  grid-template-columns: 400px 1fr;
  gap: 24px;
  flex: 1;
  min-height: 0;
  padding: 18px;
}

.glass-card {
  background: rgba(255, 255, 255, 0.85);
  backdrop-filter: blur(12px);
  border-radius: 16px;
  border: 1px solid rgba(255, 255, 255, 0.5);
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.05);
  padding: 24px;
  transition: all 0.3s ease;
  display: flex;
  flex-direction: column;
}

.full-height {
  height: 100%;
}

.card-header {
  margin-bottom: 24px;
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.card-title {
  font-size: 18px;
  font-weight: 600;
  color: #333;
  margin: 0;
}

.execution-form {
  flex: 1;
  overflow-y: auto;
  padding-right: 8px;
}

.task-info-box {
  background: rgba(0, 181, 120, 0.05);
  border-radius: 8px;
  padding: 12px;
  margin-top: 8px;
}

.info-row {
  display: flex;
  gap: 8px;
  font-size: 13px;
}

.label {
  color: #666;
  font-weight: 500;
}

.value {
  color: #333;
}

.execute-btn {
  width: 100%;
  height: 44px;
  font-size: 16px;
  font-weight: 600;
  margin-top: 16px;
}

.empty-placeholder {
  padding: 40px 0;
  text-align: center;
}

.result-content {
  flex: 1;
  overflow-y: auto;
  padding-right: 8px;
}

.metrics-row {
  display: flex;
  gap: 24px;
  margin-bottom: 24px;
  padding-bottom: 16px;
  border-bottom: 1px solid rgba(0,0,0,0.05);
}

.metric-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.metric-label {
  font-size: 12px;
  color: #999;
  text-transform: uppercase;
  letter-spacing: 0.5px;
}

.metric-value {
  font-size: 18px;
  font-weight: 600;
  color: #333;
}

.code-font {
  font-family: 'JetBrains Mono', monospace;
  font-size: 14px;
}

.result-section {
  margin-bottom: 24px;
}

.section-title {
  font-size: var(--section-title-font-size);
  font-weight: 600;
  color: var(--section-title-color);
  margin-bottom: 12px;
}

.code-box {
  background: var(--code-bg-dark);
  border-radius: 8px;
  padding: 16px;
  color: var(--code-text-dark);
  font-family: 'JetBrains Mono', monospace;
  font-size: 13px;
  overflow-x: auto;
}

.logs {
  background: var(--code-bg-dark);
  border: 1px solid var(--code-bg-dark);
}

.empty-state-result {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  color: #94a3b8;
}

.placeholder-icon {
  font-size: 64px;
  margin-bottom: 16px;
  opacity: 0.5;
}

.sub-text {
  font-size: 14px;
  margin-top: 8px;
  opacity: 0.8;
}

/* Scrollbar styling for internal containers */
::-webkit-scrollbar {
  width: 6px;
}
::-webkit-scrollbar-thumb {
  background: rgba(0,0,0,0.1);
  border-radius: 3px;
}
::-webkit-scrollbar-track {
  background: transparent;
}

@media (max-width: 1024px) {
  .execution-grid {
    grid-template-columns: 1fr;
    height: auto;
  }
  
  .glass-card {
    min-height: 400px;
  }
}
</style>
