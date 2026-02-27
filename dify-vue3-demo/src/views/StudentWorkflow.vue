<template>
  <div class="workflow-container">
    <!-- 主工作台 -->
    <div class="center-content">
      <div class="workbench-header-bar" v-if="currentTaskId">
        <h2 class="current-task-title">{{ currentTask?.name || '请选择实验' }}</h2>
        <div class="header-right">
          <el-steps :active="activeStep" finish-status="success" simple class="custom-steps">
            <el-step title="需求" />
            <el-step title="编排" />
            <el-step title="调试" />
            <el-step title="发布" />
          </el-steps>
        </div>
      </div>

      <div class="workbench-main" v-if="currentTaskId">
        <!-- 步骤 0: 需求 -->
        <div v-if="activeStep === 0" class="step-content glass-panel">
          <div class="panel-header">
            <h3>任务指导书</h3>
          </div>
          <div class="panel-body scrollable">
             <div class="markdown-body">
               <h4>任务背景</h4>
               <p>{{ currentTask?.description }}</p>
               
               <h4>详细步骤</h4>
               <div v-if="taskSteps.length > 0">
                  <div v-for="(step, index) in taskSteps" :key="index" class="step-item">
                    <strong class="step-title">步骤 {{ index + 1 }}: {{ step.title }}</strong>
                    <p class="step-desc">{{ step.guide }}</p>
                  </div>
               </div>
             </div>
             <div class="step-actions">
               <el-button type="primary" @click="activeStep = 1">开始编排 <el-icon><ArrowRight /></el-icon></el-button>
             </div>
          </div>
        </div>

        <!-- 步骤 1: 编排 -->
        <div v-if="activeStep === 1" class="step-content immersive-canvas-container">
          <!-- Canvas 画布 -->
          <div class="canvas-wrapper">
             <WorkflowCanvas :read-only="false" @node-select="handleNodeSelect" />
          </div>
          <!-- 左侧节点库 -->
          <div class="node-library-anchor">
            <NodeSidebar />
          </div>

          <!-- 右上角更多菜单 -->
          <div class="canvas-more-anchor">
            <el-dropdown trigger="click" @command="(cmd: string) => cmd === 'resetToTemplate' && handleResetToTemplate()">
              <el-button size="default" :disabled="loading">
                更多 <el-icon class="el-icon--right"><ArrowDown /></el-icon>
              </el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="resetToTemplate" :disabled="resetToTemplateLoading">
                    重置为模板
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>

          <!-- 任务指引 -->
          <TaskGuidePanel 
            v-model:show="showGuide"
            :steps="taskSteps"
            @complete="handleStepComplete"
            @reset="handleStepsReset"
          />

          <!-- 属性配置 -->
          <transition name="slide-fade">
            <div v-if="selectedNode" class="floating-drawer">
               <div class="drawer-header">
                  <span>属性配置</span>
                  <el-icon class="close-btn" @click="selectedNode = null"><Close /></el-icon>
               </div>
               <div class="drawer-content">
                  <PropertyPanel :node="selectedNode" :task-id="currentTaskId" />
               </div>
            </div>
          </transition>
          
           <!-- 底部设置 -->
          <div class="floating-actions">
             <el-button-group>
               <el-button @click="activeStep = 0" :icon="ArrowLeft">上一步</el-button>
               <el-button @click="handleRestoreSaved" :icon="Refresh" :loading="restoreLoading" :disabled="loading">恢复保存</el-button>
               <el-button type="primary" @click="saveWorkflow" :loading="saveLoading" :disabled="loading" :icon="Check">保存</el-button>
               <el-button type="success" @click="activeStep = 2" :disabled="!studentWorkflow?.id">下一步 <el-icon class="el-icon--right"><ArrowRight /></el-icon></el-button>
             </el-button-group>
          </div>
        </div>

        <!-- 步骤 2: 调试与测试 -->
        <div v-if="activeStep === 2" class="step-content glass-panel">
          <div class="panel-header">
            <h3>接口调试</h3>
          </div>
          <div class="panel-body flex-col">
            <div class="experiment-layout-student">
              <div class="experiment-input-section">
                <TaskTestCasesPanel
                  :test-cases="testCases"
                  @fill="fillTestQuestion"
                />
                <div class="debug-section-header">
                  <h4><el-icon><Operation /></el-icon> 实验输入</h4>
                  <el-button link type="primary" @click="addInputParam" size="small">
                    <el-icon><Plus /></el-icon> 添加参数
                  </el-button>
                </div>
                <div class="params-container scrollable">
                  <div v-for="(param, index) in inputList" :key="index" class="param-row">
                    <el-input v-model="param.key" placeholder="Key" class="param-key" :disabled="param.fixedKey" />
                    <span class="separator">:</span>
                    <el-select v-if="param.controlType === 'select'" v-model="param.value" placeholder="请选择" class="param-value" clearable>
                      <el-option v-for="opt in (param.options || [])" :key="opt" :label="opt" :value="opt" />
                    </el-select>
                    <el-input v-else v-model="param.value" placeholder="Value" class="param-value" />
                    <el-button v-if="!param.fixedKey" type="danger" link @click="removeInputParam(index)" class="delete-btn">
                      <el-icon><Delete /></el-icon>
                    </el-button>
                  </div>
                  <div v-if="inputList.length === 0" class="empty-params">
                    暂无参数，请点击右上角添加
                  </div>
                </div>
                <div class="run-action">
                  <el-button
                    type="primary"
                    class="run-btn glow-effect"
                    @click="runWorkflow"
                    :loading="loading"
                    :disabled="loading"
                  >
                    <el-icon class="mr-1"><VideoPlay /></el-icon>
                    开始执行（自由实验）
                  </el-button>
                </div>
              </div>
              <div class="execution-section-student">
                <h4 class="section-title">执行解析</h4>
                <div v-if="stepProgressStepsStudent.length > 0" class="step-progress-wrap">
                  <div class="step-progress-bar">
                    <template v-for="(step, idx) in stepProgressStepsStudent" :key="idx">
                      <div class="step-node" :class="{ active: step.active, done: step.done }">
                        <span class="step-node-label">{{ step.label }}</span>
                      </div>
                      <div v-if="idx < stepProgressStepsStudent.length - 1" class="step-arrow">→</div>
                    </template>
                  </div>
                </div>
                <div class="console-box compact" ref="consoleScroll">
                  <div v-for="(log, index) in logs" :key="index" class="log-line">
                    <span class="log-time">[{{ log.time }}]</span>
                    <span :class="['log-text', log.type]">{{ log.message }}</span>
                  </div>
                  <div v-if="logs.length === 0" class="log-empty">等待执行...</div>
                </div>
                <ResultWithThinkSection
                  :result-html="lastRunResultHtmlStudent"
                  :think-parts="lastRunThinkPartsStudent"
                  :loading="!!(lastRunResultTextStudent && loading)"
                  loading-label="推理中…"
                  think-hint="点击展开"
                  empty-message="执行完成后将在此展示结果"
                />
              </div>
            </div>
            <div class="step-actions">
              <el-button @click="activeStep = 1">上一步</el-button>
              <el-button type="primary" @click="activeStep = 3">完成调试</el-button>
            </div>
          </div>
        </div>

        <!-- 步骤 3: 发布与同步 -->
        <div v-if="activeStep === 3" class="step-content glass-panel">
          <div class="panel-header">
            <h3>发布与同步</h3>
          </div>
          <div class="panel-body centered-content">
            <div class="success-icon">
              <el-icon><CircleCheckFilled /></el-icon>
            </div>
            <h2>准备就绪</h2>
            <p>工作流已保存并通过基本测试，现在可以同步到 Dify 平台。</p>
            
            <div class="sync-status" v-if="studentWorkflow">
               <div class="status-item">
                 <span>当前状态:</span>
                 <el-tag>{{ studentWorkflow.status || 'draft' }}</el-tag>
               </div>
               <div class="status-item">
                 <span>上次同步:</span>
                 <span>{{ studentWorkflow.updatedAt || '从未' }}</span>
               </div>
            </div>

            <div class="mt-4">
               <el-button text @click="activeStep = 2">返回调试</el-button>
            </div>
          </div>
        </div>
      </div>
      
      <div v-else class="empty-selection">
        <div class="empty-content">
          <el-icon class="empty-icon"><Files /></el-icon>
          <h3>请从左侧侧边栏选择一个实验任务</h3>
          <p>选择任务后，您将看到详细的指导书和操作工作台。</p>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, computed, nextTick, watch } from 'vue'
import { useRoute } from 'vue-router'
import { 
  VideoPlay, Refresh, ArrowRight, CircleCheckFilled,
  Files, ArrowLeft, Close, Check, Delete,
  Operation, Plus, ArrowDown
} from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import taskApi from '@/api/taskApi'
import studentWorkflowApi from '@/api/studentWorkflowApi'
import type { Task, StudentWorkflow, ExecuteStudentWorkflowRequest, StandardStep, StandardStepProtocol } from '@/api/types'
import useAuth from '@/composables/useAuth'
import { renderMarkdown } from '@/utils/markdown'
import { extractThinkBlock, getDisplayableResultText } from '@/utils/traceOutput'

import WorkflowCanvas from '@/components/workflow/WorkflowCanvas.vue'
import PropertyPanel from '@/components/workflow/PropertyPanel.vue'
import NodeSidebar from '@/components/workflow/NodeSidebar.vue'
import TaskGuidePanel from '@/components/workflow/TaskGuidePanel.vue'
import TaskTestCasesPanel from '@/components/experiment-analysis/TaskTestCasesPanel.vue'
import ResultWithThinkSection from '@/components/experiment-analysis/ResultWithThinkSection.vue'
import type { GuideStep } from '@/components/workflow/TaskGuidePanel.vue'
import { useTaskStore } from '@/stores/taskStore'
import { generateDiff } from '@/utils/workflowSerializer'

const route = useRoute()
const { user } = useAuth()
const currentUserId = computed(() => user.value?.id || '')
const taskStore = useTaskStore()

const currentTaskId = ref<string>('')
const currentTask = ref<Task | null>(null)

const activeStep = ref(0)
const loading = ref(false)
const saveLoading = ref(false)
const restoreLoading = ref(false)
const resetToTemplateLoading = ref(false)

const studentWorkflow = ref<StudentWorkflow | null>(null)
const selectedNode = ref(null)
const showGuide = ref(true)

interface InputParam {
  key: string
  value: string
  fixedKey?: boolean
  label?: string
  required?: boolean
  controlType?: 'text-input' | 'paragraph' | 'select'
  options?: string[]
}
const inputList = ref<InputParam[]>([
  { key: 'query', value: '你好' }
])

const testCases = computed(() => (currentTask.value as any)?.testCases ?? [])

function fillTestQuestion(question: string) {
  const list = inputList.value
  const queryKey = list.find((p) => (p.key || '').toLowerCase() === 'query')
  const target = queryKey ?? list[0]
  if (target) target.value = question
}

const lastRunResultHtmlStudent = computed(() => {
  const text = getDisplayableResultText(lastRunResultTextStudent.value)
  return text ? renderMarkdown(text) : ''
})
const lastRunThinkTextStudent = computed(() => extractThinkBlock(lastRunResultTextStudent.value))
const lastRunThinkHtmlStudent = computed(() =>
  lastRunThinkTextStudent.value ? renderMarkdown(lastRunThinkTextStudent.value) : ''
)
const lastRunThinkPartsStudent = computed(() =>
  lastRunThinkHtmlStudent.value ? [lastRunThinkHtmlStudent.value] : []
)
const stepProgressStepsStudent = computed(() => {
  const list: { label: string; active: boolean; done: boolean }[] = [
    { label: '接收输入', active: false, done: false },
    { label: '逻辑推理', active: false, done: false },
    { label: '格式化输出', active: false, done: false }
  ]
  let hasStart = false
  let hasNode = false
  let hasEnd = false
  for (const log of logs.value) {
    const msg = (log.message || '').toLowerCase()
    if (msg.includes('开始执行') || msg.includes('工作流启动')) hasStart = true
    if (msg.includes('节点') || msg.includes('执行节点')) hasNode = true
    if (msg.includes('工作流结束') || msg.includes('执行完成')) hasEnd = true
  }
  list[0].done = hasStart
  list[0].active = hasStart && !hasNode && !hasEnd
  list[1].done = hasNode
  list[1].active = hasNode && !hasEnd
  list[2].done = hasEnd
  list[2].active = hasEnd
  return list
})

// 监听步骤变化，进入调试步骤时自动加载 Start 节点参数
watch(activeStep, (newStep) => {
  if (newStep === 2) {
    syncInputParams()
  }
})

const syncInputParams = () => {
  try {
    const graphData = generateDiff()
    const startNode = graphData.nodes?.find((n: any) => n.data?.type === 'start')
    
    if (startNode?.data?.variables) {
      const variables = startNode.data.variables
      // 策略：重构参数列表，但保留用户已填写的同名参数值
      const currentMap = new Map(inputList.value.map(i => [i.key, i.value]))
      
      const newInputs = variables.map((v: any) => ({
        key: v.variable,
        value: currentMap.get(v.variable) || '' 
      }))
      
      // 仅当 Start 节点确实定义了变量时才覆盖，避免误清空
      if (newInputs.length > 0) {
        inputList.value = newInputs
      } else if (variables.length === 0) {
        // 如果 Start 节点显式定义了空变量列表，则清空
        inputList.value = []
      }
    }
  } catch (e) {
    console.error('自动同步 Start 节点参数失败', e)
  }
}

const addInputParam = () => {
  inputList.value.push({ key: '', value: '' })
}

const removeInputParam = (index: number) => {
  inputList.value.splice(index, 1)
}

const workflowConfig = reactive({
  json: '{}'
})

interface Log {
  time: string
  message: string
  type: 'info' | 'success' | 'error' | 'warning'
  isStream?: boolean
}
const logs = ref<Log[]>([])
const consoleScroll = ref<HTMLElement | null>(null)
const lastRunResultTextStudent = ref('')

onMounted(async () => {
  if (route.params.taskId) {
    handleTaskSelect(route.params.taskId as string)
  }
})

// 处理任务选择
const handleTaskSelect = async (id: string) => {
  currentTaskId.value = id
  
  // 重置状态
  activeStep.value = 0
  logs.value = []
  workflowConfig.json = '{}'
  inputList.value = [{ key: 'query', value: '你好' }]
  studentWorkflow.value = null
  selectedNode.value = null
  taskStore.clearChanges() 
  
  // 获取详情
  try {
    const task = await taskApi.getTaskById(id)
    currentTask.value = task
    await fetchStudentWorkflow()
    const reRun = (window.history.state as any)?.reRunInputs
    if (reRun && typeof reRun === 'object') {
      const map = new Map(Object.entries(reRun).map(([k, v]) => [k, String(v ?? '')]))
      inputList.value.forEach((p) => {
        if (map.has(p.key)) p.value = map.get(p.key)!
      })
      if (inputList.value.length === 0 && map.size > 0) {
        inputList.value = [...map.entries()].map(([key, value]) => ({ key, value }))
      }
    }
  } catch (error) {
    console.error('获取任务详情失败', error)
  }
}


// 监听路由参数变化，自动切换任务
watch(() => route.params.taskId, (newId) => {
  if (newId && newId !== currentTaskId.value) {
    handleTaskSelect(newId as string)
  }
}, { immediate: true })

const fetchStudentWorkflow = async () => {
  if (!currentTaskId.value) return

  // 辅助函数：处理图数据结构（兼容 Dify 嵌套结构）
  const processGraphData = (data: any) => {
    let graphObj = typeof data === 'string' ? JSON.parse(data) : data || {}
    // 1. 处理 Dify 导出数据格式: { workflow: { graph: { nodes: [], edges: [] } } }
    if (graphObj.workflow?.graph) {
      return graphObj.workflow.graph
    }
    // 2. 处理标准 Dify 格式: { graph: { nodes: [], edges: [] } }
    if (graphObj.graph) {
      return graphObj.graph
    }
    // 3. 处理纯图数据: { nodes: [], edges: [] }
    return graphObj
  }

  try {
    const res = await studentWorkflowApi.getOrCreateStudentWorkflow(currentUserId.value, currentTaskId.value)
    if (res) {
      studentWorkflow.value = res
      const graphData = studentWorkflow.value.graphData || currentTask.value?.templateGraph
      const graphObj = processGraphData(graphData)
      // 深拷贝一份，确保 store 收到新引用，画布 watch 会触发重绘
      const graphCopy = graphObj && typeof graphObj === 'object'
        ? JSON.parse(JSON.stringify(graphObj))
        : graphObj
      taskStore.setTaskData(graphCopy ?? { nodes: [], edges: [] }, undefined, [])
      syncInputParams()
    } else {
      // 如果获取失败，回退到任务模板
      if (currentTask.value) {
        const graphObj = processGraphData(currentTask.value.templateGraph)
        const graphCopy = graphObj && typeof graphObj === 'object'
          ? JSON.parse(JSON.stringify(graphObj))
          : graphObj
        taskStore.setTaskData(graphCopy ?? { nodes: [], edges: [] }, undefined, [])
        syncInputParams()
      }
    }
  } catch (error) {
    console.error('获取学员工作流失败', error)
    // 回退到任务模板
    if (currentTask.value) {
      const graphObj = processGraphData(currentTask.value.templateGraph)
      const graphCopy = graphObj && typeof graphObj === 'object'
        ? JSON.parse(JSON.stringify(graphObj))
        : graphObj
      taskStore.setTaskData(graphCopy ?? { nodes: [], edges: [] }, undefined, [])
      syncInputParams()
    }
  }
}

/** 恢复保存：从服务端拉取上次保存的内容，覆盖当前画布（丢弃未保存的修改） */
const handleRestoreSaved = async () => {
  if (!currentTaskId.value) {
    ElMessage.warning('请先选择任务')
    return
  }
  if (!currentUserId.value) {
    ElMessage.warning('请先登录')
    return
  }
  restoreLoading.value = true
  try {
    await fetchStudentWorkflow()
    ElMessage.success('已恢复为上次保存的工作流')
  } catch (e) {
    console.error('恢复保存失败', e)
    ElMessage.error('恢复保存失败，请稍后重试')
  } finally {
    restoreLoading.value = false
  }
}

/** 重置为模板：用任务初始模板覆盖画布并保存到服务端，相当于重新开始 */
const handleResetToTemplate = async () => {
  if (!currentTaskId.value) {
    ElMessage.warning('请先选择任务')
    return
  }
  if (!currentUserId.value) {
    ElMessage.warning('请先登录')
    return
  }
  if (!currentTask.value?.templateGraph) {
    ElMessage.warning('该任务暂无模板，无法重置')
    return
  }
  try {
    await ElMessageBox.confirm(
      '确定要将工作流重置为任务初始模板吗？当前画布内容将被模板覆盖，且会保存到服务器（未保存的修改将丢失）。',
      '重置为模板',
      {
        confirmButtonText: '确定重置',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
  } catch {
    return
  }
  resetToTemplateLoading.value = true
  try {
    const processGraphData = (data: any) => {
      let graphObj = typeof data === 'string' ? JSON.parse(data) : data || {}
      if (graphObj.workflow?.graph) return graphObj.workflow.graph
      if (graphObj.graph) return graphObj.graph
      return graphObj
    }
    const templateGraph = currentTask.value!.templateGraph
    const graphObj = processGraphData(templateGraph)
    const graphCopy = graphObj && typeof graphObj === 'object'
      ? JSON.parse(JSON.stringify(graphObj))
      : graphObj
    taskStore.setTaskData(graphCopy ?? { nodes: [], edges: [] }, undefined, [])
    syncInputParams()

    // 持久化：把模板写回服务端，这样「恢复保存」后也是模板
    let workflow = studentWorkflow.value
    if (!workflow) {
      const res = await studentWorkflowApi.getOrCreateStudentWorkflow(currentUserId.value, currentTaskId.value)
      workflow = res || null
      studentWorkflow.value = workflow
    }
    if (workflow) {
      const graphData = typeof templateGraph === 'string'
        ? templateGraph
        : JSON.parse(JSON.stringify(templateGraph))
      const res = await studentWorkflowApi.saveStudentWorkflow({
        ...workflow,
        graphData
      })
      if (res) studentWorkflow.value = res
    }

    ElMessage.success('已重置为任务初始模板')
  } catch (e) {
    console.error('重置为模板失败', e)
    ElMessage.error('重置为模板失败，请稍后重试')
  } finally {
    resetToTemplateLoading.value = false
  }
}

const handleNodeSelect = (node: any) => {
  selectedNode.value = node
}

// 保存学员工作流
const saveWorkflow = async () => {
  if (!studentWorkflow.value) return
  
  saveLoading.value = true
  try {
    const graphDiff = generateDiff()
    // 构造符合 Dify 格式的完整对象
    let baseData: any = {}
    try {
        // 1. 优先使用学生已保存的数据结构
        if (studentWorkflow.value.graphData) {
            baseData = typeof studentWorkflow.value.graphData === 'string' 
                ? JSON.parse(studentWorkflow.value.graphData) 
                : studentWorkflow.value.graphData
        } 
        // 2. 降级用任务模板的结构
        else if (currentTask.value?.templateGraph) {
            baseData = typeof currentTask.value.templateGraph === 'string' 
                ? JSON.parse(currentTask.value.templateGraph) 
                : currentTask.value.templateGraph
        }
    } catch (e) {
        console.warn('解析基础数据失败，将创建新结构', e)
    }

    // 确保基本结构存在
    if (!baseData) baseData = {}
    
    let finalData = { ...baseData }
    
    // 归一化：确保有 graph 节点
    if (finalData.workflow?.graph) {
        // Dify 导出文件格式
        finalData.workflow.graph = {
            ...finalData.workflow.graph,
            ...graphDiff // 覆盖 nodes, edges
        }
    } else {
        // 标准格式或者空
        if (!finalData.graph) finalData.graph = {}
        finalData.graph = {
            ...finalData.graph, // 保留 viewport 等
            ...graphDiff // 覆盖 nodes, edges
        }
        
        // 补全 features (如果缺失)
        if (!finalData.features) {
            finalData.features = {
                opening_statement: "",
                suggested_questions: [],
                sensitive_word_avoidance: { enabled: false },
                file_upload: { enabled: false }
            }
        }
    }

    console.log('保存工作流图 (完整 Dify DSL):', finalData)
    
    // 更新本地状态中的 graphData，确保后续操作使用的是最新数据
    studentWorkflow.value.graphData = finalData
    
    const res = await studentWorkflowApi.saveStudentWorkflow(studentWorkflow.value)
    if (res) {
      studentWorkflow.value = res
      
      // 辅助函数：处理图数据结构
      const processGraphData = (data: any) => {
        let graphObj = typeof data === 'string' ? JSON.parse(data) : data || {}
        if (graphObj.workflow?.graph) {
          return graphObj.workflow.graph
        }
        if (graphObj.graph) {
          return graphObj.graph
        }
        return graphObj
      }

      // 保存成功后，更新原始数据为当前保存的数据，并清空变更记录
      // 注意：这里需要重新处理一下 graphData 结构（虽然 save 返回的应该是扁平的，但为了保险）
      const graphObj = processGraphData(res.graphData)
      taskStore.setTaskData(graphObj, undefined, [])
      // 同步参数
      syncInputParams()
      
      ElMessage.success('保存成功')
    }
  } catch (error) {
    console.error('保存失败', error)
    ElMessage.error('保存失败')
  } finally {
    saveLoading.value = false
  }
}

const runWorkflow = async () => {
  if (!studentWorkflow.value?.id) {
    ElMessage.warning('工作流未初始化')
    return
  }
  if (!studentWorkflow.value?.graphData) {
    ElMessage.warning('请先保存配置')
    return
  }

  try {
    loading.value = true
    logs.value = []
    lastRunResultTextStudent.value = ''
    appendLog('开始执行（自由实验）...', 'info')

    const inputs: Record<string, any> = {}
    inputList.value.forEach(param => {
      if (param.key) {
        inputs[param.key] = param.value
      }
    })

    const diff = generateDiff()
    const req: ExecuteStudentWorkflowRequest = {
      workflowId: studentWorkflow.value.id,
      inputs: inputs,
      userId: currentUserId.value,
      taskId: currentTaskId.value,
      graph: diff 
    }

    // 流式调用
    const endpoint = '/api/student-workflow/execute/stream'
    const response = await fetch(endpoint, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json'
      },
      body: JSON.stringify(req)
    })

    if (!response.ok) {
      throw new Error(`HTTP error! status: ${response.status}`)
    }

    const reader = response.body?.getReader()
    const decoder = new TextDecoder()
    
    let buffer = ''
    while (true) {
      const { done, value } = await reader?.read() || { done: true, value: undefined }
      if (done) break
      
      const chunk = decoder.decode(value, { stream: true })
      buffer += chunk
      
      const lines = buffer.split('\n')
      // 保留最后一行（可能不完整），等待下一次拼接
      buffer = lines.pop() || ''
      
      for (const line of lines) {
        const trimmedLine = line.trim()
        if (!trimmedLine) continue
        
        let jsonStr = ''
        if (trimmedLine.startsWith('data:')) {
            jsonStr = trimmedLine.slice(5).trim()
        } else if (trimmedLine.startsWith('{')) {
            // 兼容可能丢失 data: 前缀的情况
            jsonStr = trimmedLine
        }

        if (!jsonStr) continue

        try {
            // 尝试处理可能粘连的 JSON (简单的错误恢复)
            // 如果 jsonStr 包含 "}{"，说明是多个 JSON 粘连
            const parts = jsonStr.split('}{')
            if (parts.length > 1) {
                for (let i = 0; i < parts.length; i++) {
                    let part = parts[i]
                    if (i > 0) part = '{' + part
                    if (i < parts.length - 1) part = part + '}'
                    safeHandleEvent(part)
                }
            } else {
                safeHandleEvent(jsonStr)
            }
        } catch (e) {
            console.warn('解析 SSE 数据失败', e)
        }
      }
    }
    
    appendLog('执行完成', 'success')
  } catch (error: any) {
    appendLog(`执行失败: ${error.message || '未知错误'}`, 'error')
  } finally {
    loading.value = false
  }
}

const safeHandleEvent = (jsonStr: string) => {
    try {
        const eventData = JSON.parse(jsonStr)
        handleSSEEvent(eventData)
    } catch (e) {
        console.warn('JSON 解析错误', e)
    }
}

const handleSSEEvent = (eventData: any) => {
    const { event, data } = eventData
    
    if (event === 'workflow_started') {
        appendLog('工作流启动', 'info')
    } else if (event === 'node_started') {
        appendLog(`执行节点: ${data.title || data.node_type}`, 'info')
    } else if (event === 'text_chunk') {
        const text = data.text || ''
        lastRunResultTextStudent.value += text
        const lastLog = logs.value[logs.value.length - 1]
        
        // 如果最后一条是流式日志，则追加；否则创建新日志
        if (lastLog && lastLog.isStream) {
            lastLog.message += text
            scrollToBottom()
        } else {
            logs.value.push({
                time: new Date().toLocaleTimeString(),
                message: text,
                type: 'info',
                isStream: true
            })
            scrollToBottom()
        }
    } else if (event === 'node_finished') {
        // 节点完成
    } else if (event === 'workflow_finished') {
        appendLog('工作流结束', 'success')
    } else if (event === 'error') {
        appendLog(`执行出错: ${JSON.stringify(data)}`, 'error')
    }
}

const scrollToBottom = () => {
    nextTick(() => {
        if (consoleScroll.value) {
            consoleScroll.value.scrollTop = consoleScroll.value.scrollHeight
        }
    })
}

const appendLog = (message: string, type: Log['type'] = 'info') => {
  logs.value.push({
    time: new Date().toLocaleTimeString(),
    message,
    type
  })
  nextTick(() => {
    if (consoleScroll.value) {
      consoleScroll.value.scrollTop = consoleScroll.value.scrollHeight
    }
  })
}

const normalizeProtocol = (raw: any): StandardStepProtocol | null => {
  if (!raw) return null
  try {
    const p = typeof raw === 'string' ? JSON.parse(raw) : raw
    if (!p || typeof p !== 'object') return null
    const steps = Array.isArray(p.steps) ? p.steps : []
    return {
      mode: 'STANDARD',
      taskId: String(p.taskId || currentTaskId.value || ''),
      version: String(p.version || '1.0.0'),
      steps: steps.map((s: any, idx: number) => ({
        stepId: String(s.stepId || `step_${String(idx + 1).padStart(2, '0')}`),
        index: typeof s.index === 'number' ? s.index : idx + 1,
        title: String(s.title || ''),
        guide: String(s.guide || ''),
        policy: s.policy,
        validators: Array.isArray(s.validators) ? s.validators : []
      }))
    }
  } catch {
    return null
  }
}

const taskProtocol = computed<StandardStepProtocol | null>(() => {
  return normalizeProtocol((currentTask.value as any)?.standardStepProtocol)
})

const stepById = computed(() => {
  const map = new Map<string, StandardStep>()
  const steps = taskProtocol.value?.steps || []
  for (const s of steps) map.set(s.stepId, s)
  return map
})

const taskSteps = computed<GuideStep[]>(() => {
  const steps = taskProtocol.value?.steps || []
  if (steps.length === 0) return []
  const completed = studentWorkflow.value?.completedSteps || []
  const sorted = [...steps].sort((a, b) => (a.index || 0) - (b.index || 0))
  const firstUndoneIndex = sorted.findIndex(s => !completed.includes(s.index || 0))

  return sorted.map((s, idx) => {
    let status: GuideStep['status'] = 'wait'
    if (completed.includes(s.index || 0)) status = 'done'
    else if (firstUndoneIndex === idx) status = 'active'
    return { id: s.stepId, title: s.title, guide: s.guide, status, canSkip: false }
  })
})

const handleStepComplete = async (step: GuideStep, index: number) => {
  if (step.status === 'done') return
  
  const protocolStep = stepById.value.get(step.id)
  const order = protocolStep?.index || (index + 1)
  const currentCompleted = studentWorkflow.value?.completedSteps || []
  if (!currentCompleted.includes(order)) {
     // 乐观更新
     if (studentWorkflow.value) {
       studentWorkflow.value.completedSteps = [...currentCompleted, order]
     }
     appendLog(`步骤 ${order} [${step.title}] 已标记为完成`, 'success')
     
     // 保存到后端
     await saveWorkflow()
  }
}

const handleStepsReset = async () => {
  if (studentWorkflow.value) {
    studentWorkflow.value.completedSteps = []
    appendLog('重置所有步骤状态', 'info')
    await saveWorkflow()
  }
}
</script>

<style scoped>
.workflow-container {
  display: flex;
  flex-direction: column;
  height: 100%;
  width: 100%;
  background-color: #f8fafc;
  padding: 0;
  box-sizing: border-box;
}

.center-content {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-width: 0;
  height: 100%;
  overflow: hidden;
}

.workbench-header-bar {
  background: rgba(255, 255, 255, 0.7);
  backdrop-filter: blur(10px);
  padding: 12px 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid rgba(0, 0, 0, 0.05);
  z-index: 5;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.mode-toggle {
  flex-shrink: 0;
}

.current-task-title {
  margin: 0;
  font-size: 18px;
  color: #1f2937;
}

.custom-steps {
  width: 400px;
  background: transparent !important;
  padding: 0 !important;
}

.workbench-main {
  flex: 1;
  position: relative;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.step-content {
  flex: 1;
  display: flex;
  flex-direction: column;
  height: 100%;
  overflow: hidden;
}

/* 沉浸式画布样式 */
.immersive-canvas-container {
  position: absolute;
  top: 0;
  left: 0;
  width: 100%;
  height: 100%;
  background: #f8fafc;
  z-index: 10;
  display: flex;
  flex-direction: column;
}

.canvas-wrapper {
  flex: 1;
  width: 100%;
  height: 100%;
  position: relative;
}

.glass-panel {
  background: rgba(255, 255, 255, 0.8);
  backdrop-filter: blur(10px);
  margin: 16px;
  border-radius: 16px;
  border: 1px solid rgba(255, 255, 255, 0.4);
  box-shadow: 0 8px 32px 0 rgba(31, 38, 135, 0.05);
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.panel-header {
  padding: 16px 24px;
  border-bottom: 1px solid rgba(0, 0, 0, 0.05);
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.panel-header h3 {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
}

.panel-body {
  flex: 1;
  padding: 24px;
  overflow-y: auto;
}

.scrollable {
  overflow-y: auto;
}

.flex-col {
  display: flex;
  flex-direction: column;
}

/* 节点库：与标准演练统一样式 */
.node-library-anchor {
  position: absolute;
  left: 20px;
  top: 20px;
  z-index: 20;
}

.canvas-more-anchor {
  position: absolute;
  right: 20px;
  top: 20px;
  z-index: 20;
}

.floating-drawer {
  position: absolute;
  top: 20px;
  right: 20px;
  width: 320px;
  height: calc(100% - 40px);
  z-index: 20;
  background: rgba(255, 255, 255, 0.95);
  backdrop-filter: blur(12px);
  border-radius: 16px;
  box-shadow: -4px 0 25px rgba(0, 0, 0, 0.08);
  border: 1px solid rgba(255, 255, 255, 0.6);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.drawer-header {
  padding: 16px 20px;
  border-bottom: 1px solid rgba(0,0,0,0.05);
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-weight: 600;
  font-size: 15px;
  color: #1e293b;
  background: rgba(255,255,255,0.5);
}

.drawer-content {
  flex: 1;
  overflow-y: auto;
}

.close-btn {
  cursor: pointer;
  padding: 6px;
  border-radius: 6px;
  color: #64748b;
  transition: all 0.2s;
}
.close-btn:hover { 
  background: #f1f5f9; 
  color: #ef4444;
}

.floating-actions {
  position: absolute;
  bottom: 30px;
  left: 50%;
  transform: translateX(-50%);
  z-index: 30;
  background: rgba(255, 255, 255, 0.9);
  backdrop-filter: blur(8px);
  padding: 6px;
  border-radius: 12px;
  box-shadow: 0 4px 15px rgba(0, 0, 0, 0.1);
  border: 1px solid rgba(255,255,255,0.5);
}

.guide-panel {
  position: absolute;
  bottom: 20px;
  left: 20px;
  width: 320px;
  max-height: 500px;
  z-index: 25;
  background: rgba(255, 255, 255, 0.9);
  backdrop-filter: blur(12px);
  border-radius: 16px;
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.08);
  border: 1px solid rgba(255, 255, 255, 0.6);
  display: flex;
  flex-direction: column;
  transition: all 0.3s cubic-bezier(0.4, 0, 0.2, 1);
  overflow: hidden;
}

.guide-panel.collapsed {
  width: 48px;
  height: 48px;
  border-radius: 24px;
  background: rgba(255, 255, 255, 0.8);
}

.guide-header {
  padding: 12px 16px;
  background: rgba(255, 255, 255, 0.5);
  border-bottom: 1px solid rgba(0, 0, 0, 0.05);
  display: flex;
  justify-content: space-between;
  align-items: center;
  cursor: pointer;
  user-select: none;
}

.guide-panel.collapsed .guide-header {
  padding: 0;
  width: 100%;
  height: 100%;
  justify-content: center;
  border-bottom: none;
}

.guide-panel.collapsed .header-title span,
.guide-panel.collapsed .toggle-icon {
  display: none;
}

.header-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-weight: 600;
  color: #1e293b;
}

.toggle-icon {
  font-size: 14px;
  color: #64748b;
}

.guide-content {
  flex: 1;
  overflow-y: auto;
  padding: 16px;
}

.guide-step-item {
  display: flex;
  gap: 12px;
  margin-bottom: 20px;
}

.guide-step-item:last-child {
  margin-bottom: 0;
}

.step-badge {
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background: #3b82f6;
  color: white;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: bold;
  flex-shrink: 0;
  margin-top: 2px;
}

.step-info {
  flex: 1;
}

.step-name {
  font-weight: 600;
  color: #1e293b;
  margin-bottom: 4px;
  font-size: 14px;
}

.step-desc-text {
  font-size: 13px;
  color: #64748b;
  line-height: 1.5;
}

.empty-guide {
  text-align: center;
  color: #94a3b8;
  font-size: 13px;
  padding: 20px 0;
}

/* 过渡动画 */
.slide-fade-enter-active,
.slide-fade-leave-active {
  transition: all 0.4s cubic-bezier(0.16, 1, 0.3, 1);
}

.slide-fade-enter-from,
.slide-fade-leave-to {
  transform: translateX(40px);
  opacity: 0;
}

/* 空状态 */
.empty-selection {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100%;
}

.empty-content {
  text-align: center;
  color: #909399;
}

.empty-icon {
  font-size: 64px;
  margin-bottom: 16px;
  color: #dcdfe6;
}

.empty-content h3 {
  font-size: 18px;
  margin-bottom: 8px;
  color: #606266;
}

/* Markdown 及其他内容样式 */
.markdown-body {
  line-height: 1.6;
  color: #374151;
}

.step-item {
  margin-bottom: 20px;
  padding: 16px;
  background: rgba(255, 255, 255, 0.5);
  border-radius: 8px;
  border: 1px dashed #e5e7eb;
}

.step-actions {
  margin-top: 20px;
  padding-top: 20px;
  border-top: 1px solid rgba(0,0,0,0.05);
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

/* Debug styles */
.debug-split {
  display: flex;
  gap: 20px;
  height: 100%;
}

.debug-input, .debug-output {
  flex: 1;
  display: flex;
  flex-direction: column;
}

.experiment-layout-student {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.experiment-layout-student .experiment-input-section {
  display: flex;
  flex-direction: column;
}

.experiment-layout-student .execution-section-student {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.experiment-layout-student .section-title {
  font-size: 13px;
  font-weight: 600;
  color: #334155;
  margin: 0 0 8px;
}

.experiment-layout-student .step-progress-wrap {
  margin-bottom: 4px;
}

.experiment-layout-student .step-progress-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.experiment-layout-student .step-node {
  padding: 4px 10px;
  border-radius: 6px;
  font-size: 12px;
  background: #e2e8f0;
  color: #64748b;
}

.experiment-layout-student .step-node.active {
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
}

.experiment-layout-student .step-node.done {
  background: #dcfce7;
  color: #166534;
}

.experiment-layout-student .step-arrow {
  color: #94a3b8;
  font-size: 12px;
}

.experiment-layout-student .console-box.compact {
  height: 140px;
  margin-bottom: 8px;
}

.experiment-layout-student .think-collapse {
  margin-bottom: 8px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
}

.experiment-layout-student .think-collapse-title {
  font-size: 13px;
  font-weight: 500;
  color: #475569;
}

.experiment-layout-student .think-content {
  padding: 8px 0;
  font-size: 13px;
  line-height: 1.5;
}

.experiment-layout-student .think-placeholder {
  padding: 8px 12px;
  font-size: 12px;
  color: #94a3b8;
  background: #f8fafc;
  border-radius: 6px;
  margin-bottom: 8px;
}

.experiment-layout-student .result-display {
  margin-top: 4px;
  padding: 12px;
  background: #fff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  max-height: 220px;
  overflow-y: auto;
}

.experiment-layout-student .result-markdown {
  font-size: 13px;
  line-height: 1.5;
}

.experiment-layout-student .result-placeholder {
  padding: 16px;
  text-align: center;
  color: #94a3b8;
  font-size: 13px;
  background: #f8fafc;
  border-radius: 8px;
  border: 1px dashed var(--el-border-color);
}

.console-box {
  flex: 1;
  background: #1e1e1e;
  border-radius: 8px;
  padding: 12px;
  overflow-y: auto;
  font-family: monospace;
  font-size: 13px;
  margin-top: 8px;
}

.log-line {
  margin-bottom: 4px;
  word-break: break-all;
}

.log-time {
  color: #6b7280;
  margin-right: 8px;
}

.log-text.info { color: #60a5fa; }
.log-text.success { color: #34d399; }
.log-text.error { color: #f87171; }

/* Publish styles */
.centered-content {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  height: 100%;
  text-align: center;
}

.success-icon {
  font-size: 64px;
  color: #10b981;
  margin-bottom: 20px;
}

.sync-status {
  margin-top: 30px;
  padding: 20px;
  background: rgba(255, 255, 255, 0.5);
  border-radius: 12px;
  width: 100%;
  max-width: 400px;
}

.status-item {
  display: flex;
  justify-content: space-between;
  margin-bottom: 10px;
  font-size: 14px;
}

/* New Debug Form Styles */
.debug-section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}

.debug-section-header h4 {
  margin: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: #1e293b;
}

.params-container {
  flex: 1;
  background: rgba(255,255,255,0.5);
  border-radius: 8px;
  border: 1px solid rgba(0,0,0,0.05);
  padding: 12px;
  margin-bottom: 16px;
  min-height: 200px;
}

.param-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.param-row:last-child {
  margin-bottom: 0;
}

.param-key {
  flex: 1;
}

.param-value {
  flex: 2;
}

.separator {
  color: #94a3b8;
  font-weight: bold;
}

.delete-btn {
  padding: 4px;
}

.empty-params {
  text-align: center;
  color: #94a3b8;
  padding: 20px;
  font-size: 13px;
  border: 1px dashed #cbd5e1;
  border-radius: 6px;
}

.run-action {
  margin-top: auto;
}

.run-btn {
  width: 100%;
  height: 40px;
  font-size: 16px;
  font-weight: 600;
  border-radius: 8px;
  transition: all 0.3s;
}

.glow-effect {
  box-shadow: 0 4px 14px 0 rgba(59, 130, 246, 0.39);
}

.glow-effect:hover {
  box-shadow: 0 6px 20px rgba(59, 130, 246, 0.23);
  transform: translateY(-1px);
}

.mr-1 {
  margin-right: 4px;
}
</style>
