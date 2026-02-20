<template>
  <div class="workflow-container" v-if="taskId">
    <div class="center-content">
      <div class="workbench-header-bar">
        <h2 class="current-task-title">{{ viewData?.taskName || '标准演练' }}</h2>
        <div class="header-right">
          <el-tag type="primary" effect="plain">STANDARD</el-tag>
          <el-button type="info" plain :disabled="!viewData" @click="debugDialogVisible = true">参数与日志</el-button>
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

          <div class="floating-sidebar">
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

        <el-dialog v-model="debugDialogVisible" title="参数与日志" width="920px" class="debug-dialog" append-to-body>
          <div class="debug-split">
            <div class="debug-input">
              <div class="debug-section-header">
                <h4>输入参数</h4>
              </div>
              <div class="params-container scrollable">
                <div v-for="(param, index) in inputList" :key="index" class="param-row">
                  <el-input v-model="param.key" placeholder="Key" class="param-key" disabled />
                  <span class="separator">:</span>
                  <el-select v-if="param.controlType === 'select'" v-model="param.value" placeholder="请选择" class="param-value">
                    <el-option v-for="opt in (param.options || [])" :key="opt" :label="opt" :value="opt" />
                  </el-select>
                  <el-input v-else v-model="param.value" placeholder="Value" class="param-value" />
                </div>
                <div v-if="inputList.length === 0" class="empty-params">无需参数</div>
              </div>
            </div>
            <div class="debug-output">
              <h4>执行结果（日志）</h4>
              <div class="console-box" ref="consoleScroll">
                <div v-for="(log, index) in logs" :key="index" class="log-line">
                  <span class="log-time">[{{ log.time }}]</span>
                  <span :class="['log-text', log.type]">{{ log.message }}</span>
                </div>
                <div v-if="logs.length === 0" class="log-empty">等待执行...</div>
              </div>
            </div>
          </div>
          <template #footer>
            <el-button @click="debugDialogVisible = false">关闭</el-button>
            <el-button type="success" :disabled="!canRun" :loading="runLoading" @click="runStandard">运行（发布态）</el-button>
          </template>
        </el-dialog>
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
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Close } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import useAuth from '@/composables/useAuth'
import standardTrainingApi from '@/api/standardTrainingApi'
import type { StandardTrainingView, StandardStep, StepValidationResult } from '@/api/types'
import type { GuideStep } from '@/components/workflow/TaskGuidePanel.vue'
import { useTaskStore } from '@/stores/taskStore'
import { generateDiff } from '@/utils/WorkflowSerializer'

import WorkflowCanvas from '@/components/workflow/WorkflowCanvas.vue'
import PropertyPanel from '@/components/workflow/PropertyPanel.vue'
import NodeSidebar from '@/components/workflow/NodeSidebar.vue'
import TaskGuidePanel from '@/components/workflow/TaskGuidePanel.vue'

const route = useRoute()
const { user } = useAuth()
const taskStore = useTaskStore()

const taskId = route.params.taskId as string
const currentUserId = computed(() => user.value?.id || '')

const viewData = ref<StandardTrainingView | null>(null)
const selectedNode = ref<any | null>(null)
const showGuide = ref(true)

// 标准模式：参数与日志使用弹窗展示，避免常驻在页面底部
const debugDialogVisible = ref(false)

const saveLoading = ref(false)
const validateLoading = ref(false)
const completeLoading = ref(false)
const runLoading = ref(false)
const resetLoading = ref(false)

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
const consoleScroll = ref<HTMLElement | null>(null)

watch(debugDialogVisible, async visible => {
  if (!visible) return
  await nextTick()
  if (consoleScroll.value) consoleScroll.value.scrollTop = consoleScroll.value.scrollHeight
})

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

/** 本步允许添加的节点类型：从 NODE_EXISTS 收集，与验证策略对应 */
const stepAllowedNodeTypesForSidebar = computed(() => {
  const step = currentStep.value
  if (!step?.validators?.length) return []
  const types = new Set<string>()
  for (const v of step.validators) {
    if (v.type === 'NODE_EXISTS' && v.nodeType) types.add(v.nodeType)
  }
  return Array.from(types)
})

/** 从本步 validators 推导「允许的操作」，与验证策略一一对应，用于每步只限制这些操作 */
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
  requestAnimationFrame(() => {
    if (consoleScroll.value) {
      consoleScroll.value.scrollTop = consoleScroll.value.scrollHeight
    }
  })
}

const handleSSEEvent = (eventData: any) => {
  const { event, data } = eventData
  if (event === 'workflow_started') {
    appendLog('工作流启动', 'info')
  } else if (event === 'node_started') {
    appendLog(`执行节点: ${data?.title || data?.node_type || ''}`, 'info')
  } else if (event === 'text_chunk') {
    const text = data?.text || ''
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
  logs.value = []
  appendLog('开始执行（发布态）...', 'info')

  const inputs: Record<string, any> = {}
  inputList.value.forEach(param => {
    if (param.key) inputs[param.key] = param.value
  })

  standardTrainingApi.runStandardStream(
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
    },
    () => {
      appendLog('执行完成', 'success')
      runLoading.value = false
    }
  )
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

.floating-sidebar {
  position: absolute;
  left: 20px;
  top: 20px;
  width: 260px;
  height: calc(100% - 40px);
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

.debug-split {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.debug-dialog :deep(.el-dialog__body) {
  padding-top: 8px;
}

.debug-dialog .console-box {
  height: 360px;
}

.debug-dialog .params-container {
  max-height: 360px;
}

.console-box {
  height: 200px;
  overflow-y: auto;
  background: #0b1220;
  color: #e2e8f0;
  padding: 10px;
  border-radius: 8px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, \"Liberation Mono\", \"Courier New\", monospace;
  font-size: 12px;
}

.log-line {
  display: flex;
  gap: 8px;
  margin-bottom: 6px;
}

.log-time {
  color: #94a3b8;
}

.log-text.info {
  color: #e2e8f0;
}

.log-text.success {
  color: #22c55e;
}

.log-text.error {
  color: #ef4444;
}

.log-empty {
  color: #94a3b8;
}

.params-container {
  max-height: 200px;
  overflow: auto;
}

.param-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.param-key {
  width: 140px;
}

.param-value {
  flex: 1;
}

.separator {
  color: #94a3b8;
}

.empty-params {
  color: #64748b;
  font-size: 13px;
}
</style>
