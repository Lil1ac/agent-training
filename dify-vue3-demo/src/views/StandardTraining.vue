<template>
  <div class="workflow-container" v-if="taskId">
    <div class="center-content">
      <div class="workbench-header-bar">
        <h2 class="current-task-title">{{ viewData?.taskName || '标准演练' }}</h2>
        <div class="header-right">
          <el-tag type="primary" effect="plain">STANDARD</el-tag>
          <el-button type="info" plain :disabled="!viewData" @click="runDialogVisible = true">运行实验</el-button>
        </div>
      </div>

      <div class="workbench-main" v-if="viewData">
        <div class="step-content immersive-canvas-container">
          <div class="canvas-wrapper">
            <WorkflowCanvas
              :read-only="isAllStepsCompleted"
              :step-policy="effectiveStepPolicy"
              :current-step="currentStep"
              @node-select="handleNodeSelect"
            />
          </div>

          <div class="node-library-anchor">
            <NodeSidebar :step-allowed-node-types="isAllStepsCompleted ? [] : stepAllowedNodeTypesForSidebar" />
          </div>

          <TaskGuidePanel
            v-model:show="showGuide"
            :steps="guidedSteps"
            :show-reset="false"
            @complete="handleStepComplete"
          />

          <transition name="slide-fade">
            <div v-if="selectedNode" class="floating-drawer">
              <div class="drawer-header">
                <span>属性配置</span>
                <el-icon class="close-btn" @click="selectedNode = null"><Close /></el-icon>
              </div>
              <div class="drawer-content">
                <PropertyPanel
                  :node="selectedNode"
                  :step-allow-edit-node-ids="isAllStepsCompleted ? [] : stepDerivedFromValidators.allowEditNodeIds"
                  :step-editable-fields-by-node-id="isAllStepsCompleted ? {} : stepDerivedFromValidators.editableFieldsByNodeId"
                />
              </div>
            </div>
          </transition>

          <div class="floating-actions">
            <el-button-group>
              <el-button @click="handleReset" type="danger" plain :loading="resetLoading">重置进度</el-button>
              <el-button @click="saveGraph" :loading="saveLoading" :disabled="isAllStepsCompleted">保存进度</el-button>
              <el-button @click="validateStep" :loading="validateLoading" :disabled="isAllStepsCompleted">校验本步</el-button>
              <el-button type="primary" @click="completeStep" :loading="completeLoading" :disabled="isAllStepsCompleted">完成本步</el-button>
            </el-button-group>
          </div>
        </div>

        <RunAndHistoryWindow
          v-model:visible="runDialogVisible"
          v-model:active-tab="runDialogActiveTab"
          v-model:show-prompt-dialog="showPromptDialog"
          v-model:compare-dialog-visible="compareDialogVisible"
          :input-list="inputList"
          :logs="logs"
          :last-run-result-text="lastRunResultText"
          :run-loading="runLoading"
          :step-progress-steps="stepProgressSteps"
          :has-file-upload="hasFileUpload"
          :uploaded-file-name="uploadedFileName"
          :uploaded-file-id="uploadedFileId"
          :trace-list="traceList"
          :trace-list-loading="traceListLoading"
          :trace-total="traceTotal"
          :trace-page="tracePage"
          :trace-page-size="tracePageSize"
          :selected-trace-ids-for-compare="selectedTraceIdsForCompare"
          :compare-traces="compareTraces"
          :compare-traces-loading="compareTracesLoading"
          :run-detail-loading="runDetailLoading"
          :run-detail-data="runDetailData"
          :detail-trace="detailTrace"
          :current-dify-task-id="currentDifyTaskId"
          :last-workflow-run-id="lastWorkflowRunId"
          :can-run="canRun"
          :stop-loading="stopLoading"
          :feedback-loading="feedbackLoading"
          @run="runStandard"
          @stop="stopRunClick"
          @show-run-result="showRunResultByRunId"
          @show-prompt="showPromptDialog = true"
          @trace-page-change="onTracePageChange"
          @toggle-compare="toggleTraceForCompare"
          @open-compare="openCompareFromHistory"
          @open-run-detail="openRunDetail"
          @fill-inputs-from-trace="fillInputsFromTrace"
          @set-feedback="onSetFeedback"
        >
          <template #file-upload>
            <div class="file-upload-row">
              <input ref="fileInputRef" type="file" class="file-input" @change="onFileInputChange" />
              <el-button type="primary" size="small" :loading="fileUploadLoading" :disabled="!selectedFile" @click="doUploadFile">上传</el-button>
              <el-button v-if="uploadedFileId" size="small" @click="clearUploadedFile">清除</el-button>
              <span v-if="uploadedFileName" class="uploaded-name">{{ uploadedFileName }}</span>
            </div>
          </template>
        </RunAndHistoryWindow>
      </div>

      <div v-else class="empty-selection">
        <div class="empty-content">
          <h3>加载中...</h3>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Close } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import useAuth from '@/composables/useAuth'
import standardTrainingApi from '@/api/standardTrainingApi'
import executionTraceApi from '@/api/executionTraceApi'
import type { ExecutionTrace } from '@/api/types'
import type { StandardTrainingView, StandardStep, StepValidationResult } from '@/api/types'
import type { GuideStep } from '@/components/workflow/TaskGuidePanel.vue'
import { useTaskStore } from '@/stores/taskStore'
import { generateDiff } from '@/utils/WorkflowSerializer'

import WorkflowCanvas from '@/components/workflow/WorkflowCanvas.vue'
import PropertyPanel from '@/components/workflow/PropertyPanel.vue'
import NodeSidebar from '@/components/workflow/NodeSidebar.vue'
import TaskGuidePanel from '@/components/workflow/TaskGuidePanel.vue'
import RunAndHistoryWindow from '@/components/experiment-analysis/RunAndHistoryWindow.vue'

const route = useRoute()
const { user } = useAuth()
const taskStore = useTaskStore()

const taskId = route.params.taskId as string
const currentUserId = computed(() => user.value?.id || '')

const viewData = ref<StandardTrainingView | null>(null)
const selectedNode = ref<any | null>(null)
const showGuide = ref(true)

// 标准模式：运行与记录使用弹窗展示，避免常驻在页面底部
const runDialogVisible = ref(false)

const saveLoading = ref(false)
const validateLoading = ref(false)
const completeLoading = ref(false)
const runLoading = ref(false)
const resetLoading = ref(false)
const currentDifyTaskId = ref<string | null>(null)
const lastWorkflowRunId = ref<string | null>(null)
const runAbortController = ref<AbortController | null>(null)
const stopLoading = ref(false)
const runDialogActiveTab = ref<'params' | 'history'>('params')
const traceList = ref<ExecutionTrace[]>([])
const traceListLoading = ref(false)
const traceTotal = ref(0)
const tracePage = ref(1)
const tracePageSize = ref(10)
const selectedTraceIdsForCompare = ref<Set<string>>(new Set())
const compareDialogVisible = ref(false)
const compareTraces = ref<[ExecutionTrace, ExecutionTrace] | null>(null)
const compareTracesLoading = ref(false)

interface InputParam {
  key: string
  value: string
  fixedKey?: boolean
  label?: string
  required?: boolean
  controlType?: 'text-input' | 'paragraph' | 'select'
  options?: string[]
}
const inputList = ref<InputParam[]>([])

interface Log {
  time: string
  message: string
  type: 'info' | 'success' | 'error' | 'warning'
  isStream?: boolean
}
const logs = ref<Log[]>([])
/** 本次运行累积的流式输出正文，用于结果展示 */
const lastRunResultText = ref('')

watch(runDialogActiveTab, tab => {
  if (tab === 'history' && currentUserId.value && taskId) loadTraceList()
})

// 从实训首页「上次实验」跳转：打开运行记录弹窗并选中指定 trace
const pendingTraceIdFromQuery = ref<string | null>(null)
watch(
  () => route.query.traceId as string | undefined,
  (traceId) => {
    if (!traceId || route.params.taskId !== taskId) return
    pendingTraceIdFromQuery.value = traceId
    runDialogVisible.value = true
    runDialogActiveTab.value = 'history'
  },
  { immediate: true }
)
watch(
  [traceListLoading, () => traceList.value.length, () => pendingTraceIdFromQuery.value],
  ([loading, , pid]) => {
    if (loading || !pid) return
    const traceId = pendingTraceIdFromQuery.value
    if (!traceId) return
    const found = traceList.value.find(t => t.id === traceId)
    if (found) {
      openRunDetail(found)
      pendingTraceIdFromQuery.value = null
      return
    }
    executionTraceApi.getExecutionTraceById(traceId).then((full) => {
      if (full && full.taskId === taskId) {
        selectedTraceForDetail.value = full
        detailTrace.value = full
        runDetailData.value = null
        runDetailLoading.value = true
        const runId = full.runId ?? (full as unknown as { executionId?: string }).executionId
        if (runId) {
          executionTraceApi.getRunDetail(taskId, runId).then((runDetail) => {
            runDetailData.value = runDetail
          }).catch(() => { runDetailData.value = null }).finally(() => { runDetailLoading.value = false })
        } else {
          runDetailLoading.value = false
        }
      }
      pendingTraceIdFromQuery.value = null
    }).catch(() => { pendingTraceIdFromQuery.value = null })
  }
)

/** 从 logs 推导的简化步骤（接收输入 → 推理 → 完成），用于步骤进度条 */
const stepProgressSteps = computed(() => {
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

const loadTraceList = async () => {
  if (!currentUserId.value) return
  try {
    traceListLoading.value = true
    const res = await executionTraceApi.getExecutionTraceList({
      userId: currentUserId.value,
      taskId,
      page: tracePage.value,
      size: tracePageSize.value
    })
    traceList.value = res?.list ?? []
    traceTotal.value = res?.total ?? 0
  } catch (e) {
    traceList.value = []
    traceTotal.value = 0
  } finally {
    traceListLoading.value = false
  }
}

const onTracePageChange = (p: number) => {
  tracePage.value = p
  loadTraceList()
}

function toggleTraceForCompare(trace: ExecutionTrace, selected: boolean) {
  const set = new Set(selectedTraceIdsForCompare.value)
  if (selected) {
    if (set.size >= 2) return
    set.add(trace.id)
  } else {
    set.delete(trace.id)
  }
  selectedTraceIdsForCompare.value = set
  if (set.size === 2) openCompareFromHistory()
}

const openCompareFromHistory = async () => {
  const set = selectedTraceIdsForCompare.value
  if (set.size !== 2) return
  const [id1, id2] = Array.from(set)
  const t1 = traceList.value.find(t => t.id === id1)
  const t2 = traceList.value.find(t => t.id === id2)
  if (!t1 || !t2) return
  compareTraces.value = null
  compareTracesLoading.value = true
  try {
    const [full1, full2] = await Promise.all([
      executionTraceApi.getExecutionTraceById(t1.id),
      executionTraceApi.getExecutionTraceById(t2.id)
    ])
    compareTraces.value = [full1, full2]
  } catch (e) {
    compareTraces.value = [t1, t2]
  } finally {
    compareTracesLoading.value = false
  }
}

const showPromptDialog = ref(false)
const runDetailLoading = ref(false)
const feedbackLoading = ref(false)
const runDetailData = ref<any>(null)
const selectedTraceForDetail = ref<ExecutionTrace | null>(null)
/** 运行详情弹窗使用的完整 trace（含 parsedLogs/inputs/outputs），来自 getExecutionTraceById */
const detailTrace = ref<ExecutionTrace | null>(null)

const hasFileUpload = computed(() => {
  const fu = viewData.value?.parameters?.file_upload
  if (!fu || typeof fu !== 'object') return false
  return (fu.document?.enabled || fu.image?.enabled) === true
})

const uploadedFileId = ref<string | null>(null)
const uploadedFileName = ref('')
const fileUploadLoading = ref(false)
const selectedFile = ref<File | null>(null)
const fileInputRef = ref<HTMLInputElement | null>(null)

const onFileInputChange = (e: Event) => {
  const target = e.target as HTMLInputElement
  selectedFile.value = target.files?.[0] ?? null
}

const doUploadFile = async () => {
  const file = selectedFile.value
  if (!file || !currentUserId.value) return
  try {
    fileUploadLoading.value = true
    const res = await standardTrainingApi.uploadFile(currentUserId.value, taskId, file)
    uploadedFileId.value = res?.id ?? null
    uploadedFileName.value = file.name
    selectedFile.value = null
    if (fileInputRef.value) fileInputRef.value.value = ''
  } catch (e: any) {
    ElMessage.error(e?.message || '上传失败')
  } finally {
    fileUploadLoading.value = false
  }
}

const clearUploadedFile = () => {
  uploadedFileId.value = null
  uploadedFileName.value = ''
  selectedFile.value = null
  if (fileInputRef.value) fileInputRef.value.value = ''
}

const openRunDetail = (trace: ExecutionTrace) => {
  selectedTraceForDetail.value = trace
  runDetailData.value = null
  detailTrace.value = null
  runDetailLoading.value = true
  Promise.all([
    executionTraceApi.getExecutionTraceById(trace.id),
    trace?.runId && taskId ? executionTraceApi.getRunDetail(taskId, trace.runId) : Promise.resolve(null)
  ])
    .then(([fullTrace, runDetail]) => {
      detailTrace.value = fullTrace ?? null
      runDetailData.value = runDetail
    })
    .catch(() => {
      detailTrace.value = null
      runDetailData.value = null
    })
    .finally(() => {
      runDetailLoading.value = false
    })
}

const showRunResultByRunId = (workflowRunId: string) => {
  if (!taskId || !workflowRunId) return
  runDialogActiveTab.value = 'history'
  selectedTraceForDetail.value = null
  detailTrace.value = null
  runDetailData.value = null
  runDetailLoading.value = true
  executionTraceApi.getRunDetail(taskId, workflowRunId).then(res => {
    runDetailData.value = res
  }).catch(() => {
    runDetailData.value = null
  }).finally(() => {
    runDetailLoading.value = false
  })
}

function fillInputsFromTrace(trace: ExecutionTrace) {
  const inp = trace.inputs
  if (!inp || typeof inp !== 'object') return
  const map = new Map(Object.entries(inp).map(([k, v]) => [k, typeof v === 'object' ? JSON.stringify(v) : String(v ?? '')]))
  inputList.value.forEach((p) => {
    if (map.has(p.key)) p.value = map.get(p.key)!
  })
  runDialogActiveTab.value = 'params'
}

async function onSetFeedback(traceId: string, feedback: 'satisfied' | 'unsatisfied') {
  feedbackLoading.value = true
  try {
    const next = detailTrace.value?.id === traceId && detailTrace.value?.feedback === feedback ? null : feedback
    await executionTraceApi.updateFeedback(traceId, next)
    if (detailTrace.value?.id === traceId) detailTrace.value = { ...detailTrace.value, feedback: next ?? undefined }
  } finally {
    feedbackLoading.value = false
  }
}

const currentStep = computed<StandardStep | null>(() => {
  const protocol = viewData.value?.protocol
  const state = viewData.value?.state
  if (!protocol || !state) return null
  const idx = state.currentStepIndex || 0
  return protocol.steps?.[idx] || null
})

const guidedSteps = computed<GuideStep[]>(() => {
  const protocol = viewData.value?.protocol
  const state = viewData.value?.state
  if (!protocol || !state) return []
  const steps = Array.isArray(protocol.steps) ? protocol.steps : []
  const idx = state.currentStepIndex || 0

  return steps.map((s, i) => {
    let status: GuideStep['status'] = 'wait'
    if (i < idx) status = 'done'
    else if (i === idx) status = 'active'
    return {
      id: s.stepId || String(i + 1),
      title: s.title,
      guide: s.guide,
      status,
      canSkip: false
    }
  })
})

const canRun = computed(() => {
  const protocol = viewData.value?.protocol
  const state = viewData.value?.state
  if (!protocol || !state) return false
  const total = protocol.steps?.length || 0
  if (total === 0) return true
  return (state.currentStepIndex || 0) >= total
})

const isAllStepsCompleted = computed(() => {
  // 完成所有步骤后，画布与属性面板应整体锁定，避免“步骤已结束但又能编辑”的割裂体验
  return canRun.value
})

const effectiveStepPolicy = computed(() => {
  if (isAllStepsCompleted.value) {
    return {
      allowConnect: [],
      allowMoveNode: false,
      editableFields: {},
      allowDeleteNode: false,
      allowEditNodeIds: [],
      targetNodeId: undefined
    }
  }
  return currentStep.value?.policy
})

// 本步允许添加的节点类型：从 NODE_EXISTS 收集，与验证策略对应
const stepAllowedNodeTypesForSidebar = computed(() => {
  const step = currentStep.value
  if (!step?.validators?.length) return []
  const types = new Set<string>()
  for (const v of step.validators) {
    if (v.type === 'NODE_EXISTS' && v.nodeType) types.add(v.nodeType)
  }
  return Array.from(types)
})

// 从本步 validators 推导「允许的操作」，与验证策略一一对应，用于每步只限制这些操作
const stepDerivedFromValidators = computed(() => {
  const step = currentStep.value
  if (!step?.validators?.length) {
    return {
      allowedAddNodeTypes: [] as string[],
      allowedConnect: [] as Array<{ sourceNodeId: string; targetNodeId: string }>,
      allowEditNodeIds: [] as string[],
      editableFieldsByNodeId: {} as Record<string, string[]>
    }
  }
  const allowedAddNodeTypes = new Set<string>()
  const allowedConnect: Array<{ sourceNodeId: string; targetNodeId: string }> = []
  const editableFieldsByNodeId: Record<string, string[]> = {}
  for (const v of step.validators) {
    if (v.type === 'NODE_EXISTS' && v.nodeType) allowedAddNodeTypes.add(v.nodeType)
    if (v.type === 'EDGE_EXISTS') {
      const src = (v as any).sourceNodeId ?? (v as any).source_node_id
      const tgt = (v as any).targetNodeId ?? (v as any).target_node_id
      if (src != null && src !== '' && tgt != null && tgt !== '') {
        allowedConnect.push({ sourceNodeId: String(src), targetNodeId: String(tgt) })
      }
    }
    const fieldPath = (v as any).fieldPath ?? (v as any).field_path
    if (v.type === 'FIELD_EQUALS' && v.nodeId && fieldPath) {
      if (!editableFieldsByNodeId[v.nodeId]) editableFieldsByNodeId[v.nodeId] = []
      if (!editableFieldsByNodeId[v.nodeId].includes(fieldPath)) {
        editableFieldsByNodeId[v.nodeId].push(fieldPath)
      }
    }
  }
  const allowEditNodeIds = Object.keys(editableFieldsByNodeId)
  return {
    allowedAddNodeTypes: Array.from(allowedAddNodeTypes),
    allowedConnect,
    allowEditNodeIds,
    editableFieldsByNodeId
  }
})

const handleReset = async () => {
  try {
    await ElMessageBox.confirm('确定要重置当前演练进度吗？这将清除所有已保存的草稿和步骤状态。', '警告', {
      confirmButtonText: '确定重置',
      cancelButtonText: '取消',
      type: 'warning'
    })
    
    resetLoading.value = true
    await standardTrainingApi.resetState(currentUserId.value, taskId)
    ElMessage.success('重置成功')
    
    // 清空日志
    logs.value = []
    
    // 重新加载页面数据
    await loadView()
  } catch (e: any) {
    if (e !== 'cancel') {
      console.error('Reset failed', e)
      ElMessage.error('重置失败: ' + (e.message || '未知错误'))
    }
  } finally {
    resetLoading.value = false
  }
}

const appendLog = (message: string, type: Log['type'] = 'info') => {
  logs.value.push({
    time: new Date().toLocaleTimeString(),
    message,
    type
  })
}

const handleSSEEvent = (eventData: any) => {
  const { event, data } = eventData
  if (eventData.task_id && !currentDifyTaskId.value) {
    currentDifyTaskId.value = eventData.task_id
  }
  const runId = data?.id ?? data?.workflow_run_id ?? eventData.workflow_run_id
  if (runId && typeof runId === 'string') {
    lastWorkflowRunId.value = runId
  }
  if (event === 'workflow_started') {
    appendLog('工作流启动', 'info')
  } else if (event === 'node_started') {
    appendLog(`执行节点: ${data?.title || data?.node_type || ''}`, 'info')
  } else if (event === 'text_chunk') {
    const text = data?.text || ''
    lastRunResultText.value += text
    const lastLog = logs.value[logs.value.length - 1]
    if (lastLog && lastLog.isStream) {
      lastLog.message += text
    } else {
      logs.value.push({
        time: new Date().toLocaleTimeString(),
        message: text,
        type: 'info',
        isStream: true
      })
    }
  } else if (event === 'workflow_finished') {
    appendLog('工作流结束', 'success')
  } else if (event === 'error') {
    appendLog(`执行出错: ${JSON.stringify(data)}`, 'error')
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

const processGraphData = (data: any) => {
  let graphObj = typeof data === 'string' ? JSON.parse(data) : data || {}
  if (graphObj.workflow?.graph) return graphObj.workflow.graph
  if (graphObj.graph) return graphObj.graph
  return graphObj
}

const syncInputParamsFromDifyParameters = (parameters: any) => {
  try {
    const form = Array.isArray(parameters?.user_input_form) ? parameters.user_input_form : []
    const currentMap = new Map(inputList.value.map(i => [i.key, i.value]))

    const newInputs: InputParam[] = []
    const allowedControlTypes = ['text-input', 'paragraph', 'select'] as const
    for (const item of form) {
      if (!item || typeof item !== 'object') continue
      const [rawControlType] = Object.keys(item)
      if (!allowedControlTypes.includes(rawControlType as any)) continue
      const controlType = rawControlType as typeof allowedControlTypes[number]
      const config = (item as any)[controlType]
      if (!config) continue
      const variable = config.variable
      if (!variable) continue
      const defaultValue = config.default ?? ''
      newInputs.push({
        key: variable,
        value: currentMap.get(variable) ?? defaultValue,
        fixedKey: true,
        label: config.label,
        required: Boolean(config.required),
        controlType,
        options: Array.isArray(config.options) ? config.options : undefined
      })
    }

    inputList.value = newInputs
  } catch (e) {
    console.error('从 Dify parameters 同步参数失败', e)
  }
}

const loadView = async () => {
  if (!currentUserId.value) return
  viewData.value = await standardTrainingApi.getView(currentUserId.value, taskId)

  if (viewData.value?.parameters) {
    syncInputParamsFromDifyParameters(viewData.value.parameters)
  }

  const baseGraph = viewData.value?.state?.graphData || viewData.value?.taskGraphData
  const graphObj = processGraphData(baseGraph)
  taskStore.setTaskData(graphObj, undefined, [])
  taskStore.setStepPolicy(effectiveStepPolicy.value || null, stepDerivedFromValidators.value)
}

onMounted(async () => {
  await loadView()
  const reRun = (window.history.state as any)?.reRunInputs
  if (reRun && typeof reRun === 'object' && inputList.value.length > 0) {
    const map = new Map(Object.entries(reRun).map(([k, v]) => [k, String(v ?? '')]))
    inputList.value.forEach((p) => {
      if (map.has(p.key)) p.value = map.get(p.key)!
    })
  }
})

onUnmounted(() => {
  taskStore.setStepPolicy(null)
})

const handleNodeSelect = (node: any) => {
  selectedNode.value = node
}

const saveGraph = async () => {
  if (!currentUserId.value) return
  try {
    saveLoading.value = true
    const graphData = generateDiff()
    const state = await standardTrainingApi.saveGraph({
      userId: currentUserId.value,
      taskId,
      graphData
    })
    if (viewData.value) viewData.value.state = state as any
    taskStore.setTaskData(processGraphData(state.graphData), undefined, [])
    taskStore.setStepPolicy(effectiveStepPolicy.value || null, stepDerivedFromValidators.value)
    ElMessage.success('已保存标准演练进度')
  } catch (e) {
    ElMessage.error('保存失败')
  } finally {
    saveLoading.value = false
  }
}

const validateStep = async () => {
  if (!currentUserId.value) return
  try {
    validateLoading.value = true
    const graphData = generateDiff()
    const res: StepValidationResult = await standardTrainingApi.validateCurrentStep({
      userId: currentUserId.value,
      taskId,
      graphData
    })
    if (res.passed) {
      ElMessage.success('本步校验通过')
    } else {
      ElMessage.error(res.errors?.[0]?.message || '本步校验未通过')
    }
  } catch (e) {
    ElMessage.error('校验失败')
  } finally {
    validateLoading.value = false
  }
}

const completeStep = async () => {
  if (!currentUserId.value) return
  try {
    completeLoading.value = true
    const graphData = generateDiff()
    const state = await standardTrainingApi.completeCurrentStep({
      userId: currentUserId.value,
      taskId,
      graphData
    })
    if (viewData.value) viewData.value.state = state as any
    taskStore.setTaskData(processGraphData(state.graphData), undefined, [])
    taskStore.setStepPolicy(effectiveStepPolicy.value || null, stepDerivedFromValidators.value)
    ElMessage.success('已完成本步')
  } catch (e: any) {
    ElMessage.error(e?.message || '完成失败')
  } finally {
    completeLoading.value = false
  }
}

const handleStepComplete = async () => {
  await completeStep()
}

const runStandard = async () => {
  if (!currentUserId.value) return
  if (!canRun.value) {
    ElMessage.warning('请先完成所有步骤')
    return
  }

  runLoading.value = true
  currentDifyTaskId.value = null
  lastWorkflowRunId.value = null
  runAbortController.value = null
  logs.value = []
  lastRunResultText.value = ''
  appendLog('开始执行（发布态）...', 'info')

  const inputs: Record<string, any> = {}
  inputList.value.forEach(param => {
    if (param.key) inputs[param.key] = param.value
  })
  if (uploadedFileId.value) {
    inputs['file'] = [{ type: 'document', transfer_method: 'local_file', upload_file_id: uploadedFileId.value }]
  }

  const controller = standardTrainingApi.runStandardStream(
    { userId: currentUserId.value, taskId, inputs },
    (msg: string) => {
      if (!msg) return
      const parts = msg.split('}{')
      if (parts.length > 1) {
        for (let i = 0; i < parts.length; i++) {
          let part = parts[i]
          if (i > 0) part = '{' + part
          if (i < parts.length - 1) part = part + '}'
          safeHandleEvent(part)
        }
      } else {
        safeHandleEvent(msg)
      }
    },
    (err: any) => {
      appendLog(`执行失败: ${err?.message || '未知错误'}`, 'error')
      runLoading.value = false
      currentDifyTaskId.value = null
      runAbortController.value = null
      // 保留 lastWorkflowRunId 以便超时/断开后点击「查看结果」
    },
    () => {
      appendLog('执行完成', 'success')
      runLoading.value = false
      currentDifyTaskId.value = null
      runAbortController.value = null
      // 保留 lastWorkflowRunId 以便点击「查看结果」
    }
  )
  runAbortController.value = controller ?? null
}

const stopRunClick = async () => {
  if (!currentUserId.value || !currentDifyTaskId.value) return
  try {
    stopLoading.value = true
    await standardTrainingApi.stopRun({
      userId: currentUserId.value,
      taskId,
      difyTaskId: currentDifyTaskId.value
    })
    ElMessage.success('已发送停止请求')
    runAbortController.value?.abort()
  } catch (e: any) {
    ElMessage.error(e?.message || '停止失败')
  } finally {
    stopLoading.value = false
    runLoading.value = false
    currentDifyTaskId.value = null
    runAbortController.value = null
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
  gap: 10px;
}

.current-task-title {
  margin: 0;
  font-size: 18px;
  font-weight: 700;
  color: #0f172a;
}

.workbench-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.immersive-canvas-container {
  position: relative;
  flex: 1;
  overflow: hidden;
}

.canvas-wrapper {
  position: absolute;
  inset: 0;
}

.node-library-anchor {
  position: absolute;
  left: 20px;
  top: 20px;
  z-index: 20;
}

.floating-drawer {
  position: absolute;
  right: 20px;
  top: 20px;
  width: 360px;
  height: calc(100% - 40px);
  background: rgba(255, 255, 255, 0.95);
  border-radius: 12px;
  box-shadow: 0 8px 30px rgba(0, 0, 0, 0.12);
  border: 1px solid rgba(255, 255, 255, 0.6);
  overflow: hidden;
  z-index: 22;
  display: flex;
  flex-direction: column;
}

.drawer-header {
  padding: 12px 14px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  border-bottom: 1px solid rgba(0, 0, 0, 0.05);
}

.drawer-content {
  flex: 1;
  overflow: auto;
}

.close-btn {
  cursor: pointer;
}

.floating-actions {
  position: absolute;
  left: 50%;
  transform: translateX(-50%);
  bottom: 20px;
  z-index: 30;
}

.file-upload-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.file-input {
  max-width: 200px;
  font-size: 12px;
}

.uploaded-name {
  font-size: 12px;
  color: #64748b;
}

</style>
