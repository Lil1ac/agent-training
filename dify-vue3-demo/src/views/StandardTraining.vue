<template>
  <div class="workflow-container" v-if="taskId">
    <div class="center-content">
      <div class="workbench-header-bar">
        <h2 class="current-task-title">{{ viewData?.taskName || '标准演练' }}</h2>
        <div class="header-right">
          <el-tag type="primary" effect="plain">STANDARD</el-tag>
          <el-button type="info" plain :disabled="!viewData" @click="onRunExperimentClick">运行</el-button>
          <el-button type="default" plain :disabled="!viewData" @click="runHistoryDrawerVisible = true">运行记录</el-button>
        </div>
      </div>

      <div class="workbench-main" v-if="viewData">
        <div class="workbench-top">
          <div class="workbench-left">
            <div class="step-content immersive-canvas-container">
              <div class="floating-actions floating-actions--top">
                <el-button-group>
                  <el-button @click="handleReset" type="danger" plain :loading="resetLoading">重置进度</el-button>
                  <el-button @click="saveGraph" :loading="saveLoading" :disabled="isAllStepsCompleted">保存进度</el-button>
                  <el-button @click="validateStep" :loading="validateLoading" :disabled="isAllStepsCompleted">校验本步</el-button>
                  <el-button type="primary" @click="completeStep" :loading="completeLoading" :disabled="isAllStepsCompleted">完成本步</el-button>
                </el-button-group>
              </div>
              <div class="canvas-wrapper">
                <WorkflowCanvas
                  :read-only="isAllStepsCompleted"
                  :step-policy="effectiveStepPolicy"
                  :current-step="currentStep"
                  :node-execution-by-node-id="nodeExecutionByNodeId"
                  :focus-node-id="focusNodeId"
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
                      :task-id="taskId"
                      :step-allow-edit-node-ids="isAllStepsCompleted ? [] : stepDerivedFromValidators.allowEditNodeIds"
                      :step-editable-fields-by-node-id="isAllStepsCompleted ? {} : stepDerivedFromValidators.editableFieldsByNodeId"
                    />
                  </div>
                </div>
              </transition>
            </div>
            <div class="execution-log-strip-wrap">
              <ExecutionLogStrip :log-entries="effectiveLogEntries" :active-node-id="activeNodeId" @node-click="onStripNodeClick" />
            </div>
          </div>
          <aside ref="runPanelRef" class="run-panel run-panel--right">
            <TaskTestCasesPanel
              :test-cases="viewData?.testCases ?? []"
              @fill="fillTestQuestion"
            />
            <RunInputAndResultPanel
              :input-list="inputList"
              :last-run-result-text="lastRunResultText"
              :run-loading="runLoading"
              :stop-loading="stopLoading"
              :can-run="canRun"
              :has-file-upload="hasFileUpload"
              :uploaded-file-name="uploadedFileName"
              :last-workflow-run-id="lastWorkflowRunId"
              :run-just-finished="runJustFinished"
              :retrieval-context="lastRunRetrievalContext"
              @run="runStandard"
              @stop="stopRunClick"
              @show-run-result="showRunResultByRunId"
              @show-prompt="showPromptDialog = true"
            >
              <template #file-upload>
                <div class="file-upload-row">
                  <input ref="fileInputRef" type="file" class="file-input" @change="onFileInputChange" />
                  <el-button type="primary" size="small" :loading="fileUploadLoading" :disabled="!selectedFile" @click="doUploadFile">上传</el-button>
                  <el-button v-if="uploadedFileId" size="small" @click="clearUploadedFile">清除</el-button>
                  <span v-if="uploadedFileName" class="uploaded-name">{{ uploadedFileName }}</span>
                </div>
              </template>
            </RunInputAndResultPanel>
          </aside>
        </div>
      </div>

      <div v-else class="empty-selection">
        <div class="empty-content">
          <h3>加载中...</h3>
        </div>
      </div>

      <el-drawer
        v-model="runHistoryDrawerVisible"
        title="运行记录"
        direction="rtl"
        size="65%"
        class="run-history-drawer"
        destroy-on-close
        @open="onRunHistoryDrawerOpen"
      >
        <RunHistoryDrawerContent
          :trace-list="traceList"
          :trace-list-loading="traceListLoading"
          :trace-total="traceTotal"
          :trace-page="tracePage"
          :trace-page-size="tracePageSize"
          :selected-trace-ids-for-compare="selectedTraceIdsForCompare"
          :compare-traces="compareTraces"
          :compare-traces-loading="compareTracesLoading"
          :run-detail-data="runDetailData"
          :detail-trace="detailTrace"
          :feedback-loading="feedbackLoading"
          @trace-page-change="onTracePageChange"
          @toggle-compare="toggleTraceForCompare"
          @open-run-detail="openRunDetail"
          @fill-inputs-from-trace="fillInputsFromTraceAndCloseDrawer"
          @set-feedback="onSetFeedback"
        />
      </el-drawer>

      <el-dialog :model-value="showPromptDialog" title="本次运行 Prompt" width="480px" class="eaw-prompt-dialog" append-to-body @update:model-value="showPromptDialog = $event">
        <div class="eaw-prompt-body">
          <div class="eaw-prompt-block">
            <span class="eaw-prompt-label">输入参数</span>
            <div class="eaw-prompt-params">
              <div v-for="(param, index) in inputList" :key="index" class="eaw-prompt-row">
                <span class="eaw-prompt-key">{{ param.key }}</span>
                <span class="eaw-prompt-sep">:</span>
                <span class="eaw-prompt-value">{{ param.value || '(空)' }}</span>
              </div>
            </div>
            <div v-if="inputList.length === 0" class="eaw-prompt-empty">无需参数</div>
          </div>
          <div v-if="uploadedFileId" class="eaw-prompt-block">
            <span class="eaw-prompt-label">已上传文件</span>
            <span class="eaw-prompt-value">{{ uploadedFileName || uploadedFileId }}</span>
          </div>
        </div>
      </el-dialog>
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
import { generateDiff } from '@/utils/workflowSerializer'
import { useStandardTrainingTraceHistory } from '@/composables/useStandardTrainingTraceHistory'

import WorkflowCanvas from '@/components/workflow/WorkflowCanvas.vue'
import PropertyPanel from '@/components/workflow/PropertyPanel.vue'
import NodeSidebar from '@/components/workflow/NodeSidebar.vue'
import TaskGuidePanel from '@/components/workflow/TaskGuidePanel.vue'
import RunInputAndResultPanel from '@/components/experiment-analysis/RunInputAndResultPanel.vue'
import TaskTestCasesPanel from '@/components/experiment-analysis/TaskTestCasesPanel.vue'
import ExecutionLogStrip from '@/components/experiment-analysis/ExecutionLogStrip.vue'
import { isRagStep, getRagChunks } from '@/composables/useRagStep'
import RunHistoryDrawerContent from '@/components/experiment-analysis/RunHistoryDrawerContent.vue'

const route = useRoute()
const { user } = useAuth()
const taskStore = useTaskStore()

const taskId = route.params.taskId as string
const currentUserId = computed(() => user.value?.id || '')

const viewData = ref<StandardTrainingView | null>(null)
const selectedNode = ref<any | null>(null)
const showGuide = ref(true)

// 同屏实验台：右侧 Insight Panel 常驻，不再使用弹窗/抽屉显隐

const saveLoading = ref(false)
const validateLoading = ref(false)
const completeLoading = ref(false)
const runLoading = ref(false)
const resetLoading = ref(false)
const currentDifyTaskId = ref<string | null>(null)
const lastWorkflowRunId = ref<string | null>(null)
const runAbortController = ref<AbortController | null>(null)
const stopLoading = ref(false)
const runHistoryDrawerVisible = ref(false)
const runPanelRef = ref<HTMLElement | null>(null)
/** 运行刚结束，用于右侧回答区飞入高亮动效 */
const runJustFinished = ref(false)
const activeNodeId = ref<string | null>(null)
const focusNodeId = ref<string | null>(null)
const {
  traceList,
  traceListLoading,
  traceTotal,
  tracePage,
  tracePageSize,
  selectedTraceForDetail,
  detailTrace,
  runDetailData,
  runDetailLoading,
  nodeExecutionByNodeIdFromTrace,
  logEntriesFromTrace,
  loadTraceList,
  onTracePageChange,
  openRunDetail,
  fillInputsFromTrace
} = useStandardTrainingTraceHistory(taskId, currentUserId)

const selectedTraceIdsForCompare = ref<Set<string>>(new Set())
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
/** 执行日志条目：普通 log 与节点步骤（Argument/Observation）按时间顺序混合，统一展示在执行日志区域内 */
export type LogEntry =
  | { type: 'log'; time: string; message: string; logType: Log['type']; isStream?: boolean }
  | { type: 'step'; step: Record<string, unknown> }
const logEntries = ref<LogEntry[]>([])
/** 本次运行累积的流式输出正文，用于结果展示 */
const lastRunResultText = ref('')

/** 本次运行中最后一次知识检索节点的输出，供右侧回答区「检索到的知识」展示（与卡片一致：展示段落内容，非 JSON） */
const lastRunRetrievalContext = computed(() => {
  const entries = logEntries.value.filter((e) => e.type === 'step') as { type: 'step'; step: Record<string, unknown> }[]
  for (let i = entries.length - 1; i >= 0; i--) {
    const step = entries[i].step
    if (isRagStep(step)) {
      const chunks = getRagChunks(step)
      if (chunks.length === 0) return ''
      const parts = chunks.map((c) => (c.content ?? c.text ?? '').trim()).filter(Boolean)
      return parts.length ? parts.join('\n\n---\n\n') : ''
    }
  }
  return ''
})

// 运行记录 Drawer 打开时加载列表
function onRunHistoryDrawerOpen() {
  if (currentUserId.value && taskId) loadTraceList()
}

// 从实训首页「上次实验」跳转：打开运行记录 Drawer 并选中指定 trace
const pendingTraceIdFromQuery = ref<string | null>(null)
watch(
  () => route.query.traceId as string | undefined,
  (traceId) => {
    if (!traceId || route.params.taskId !== taskId) return
    pendingTraceIdFromQuery.value = traceId
    runHistoryDrawerVisible.value = true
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
const feedbackLoading = ref(false)

/** 本次运行实时流中的节点执行数据（从 logEntries 的 step 条目按 node_id 取最新），运行中画布节点可实时展示 */
const liveNodeExecutionByNodeId = computed<Record<string, any>>(() => {
  const entries = logEntries.value
  const map: Record<string, any> = {}
  for (const e of entries) {
    if (e.type !== 'step' || !e.step?.node_id) continue
    map[String(e.step.node_id)] = e.step
  }
  return map
})

/** 当前供画布使用的节点执行数据：运行中=实时流；结束后=保留本次运行数据；仅当用户打开历史详情时才显示该条 trace */
const nodeExecutionByNodeId = computed<Record<string, any>>(() => {
  if (runLoading.value) return liveNodeExecutionByNodeId.value
  if (detailTrace.value && Object.keys(nodeExecutionByNodeIdFromTrace.value).length > 0) return nodeExecutionByNodeIdFromTrace.value
  return liveNodeExecutionByNodeId.value
})

/** 底部执行流使用的 logEntries：运行中=实时流；选中历史记录=trace 推导 */
const effectiveLogEntries = computed<LogEntry[]>(() => {
  if (runLoading.value) return logEntries.value
  if (detailTrace.value && logEntriesFromTrace.value.length > 0) return logEntriesFromTrace.value
  return logEntries.value
})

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

const showRunResultByRunId = async (workflowRunId: string) => {
  if (!taskId || !workflowRunId) return
  runHistoryDrawerVisible.value = true
  selectedTraceForDetail.value = null
  detailTrace.value = null
  runDetailData.value = null
  runDetailLoading.value = true
  const findAndOpenTrace = () => {
    const runIdNorm = String(workflowRunId).trim()
    const found = traceList.value.find(
      (t) =>
        (t.runId && String(t.runId).trim() === runIdNorm) ||
        ((t as unknown as { executionId?: string }).executionId && String((t as unknown as { executionId?: string }).executionId).trim() === runIdNorm)
    )
    if (found) {
      openRunDetail(found)
      return true
    }
    return false
  }
  tracePage.value = 1
  await loadTraceList()
  if (findAndOpenTrace()) {
    return
  }
  // 刚跑完可能尚未入库，稍后重试一次
  await new Promise((r) => setTimeout(r, 1500))
  await loadTraceList()
  findAndOpenTrace()
  runDetailLoading.value = false
}

function fillInputsFromTraceAndCloseDrawer(trace: ExecutionTrace) {
  fillInputsFromTrace(trace, inputList)
  runHistoryDrawerVisible.value = false
}

function fillTestQuestion(question: string) {
  const list = inputList.value
  const queryKey = list.find((p) => (p.key || '').toLowerCase() === 'query')
  const target = queryKey ?? list[0]
  if (target) target.value = question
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
    logEntries.value = []
    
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
  logEntries.value.push({
    type: 'log',
    time: new Date().toLocaleTimeString(),
    message,
    logType: type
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
    logEntries.value.push({
      type: 'step',
      step: {
        event: 'node_started',
        title: data?.title ?? data?.node_type ?? '',
        node_id: data?.node_id,
        node_type: data?.node_type ?? '',
        inputs: data?.inputs ?? {},
        at: eventData.at ?? Date.now() / 1000
      }
    })
  } else if (event === 'node_finished') {
    logEntries.value.push({
      type: 'step',
      step: {
        event: 'node_finished',
        title: data?.title ?? data?.node_type ?? '',
        node_id: data?.node_id,
        node_type: data?.node_type ?? '',
        inputs: data?.inputs ?? {},
        process_data: data?.process_data ?? null,
        outputs: data?.outputs ?? {},
        status: data?.status,
        elapsed_time: data?.elapsed_time,
        execution_metadata: data?.execution_metadata ?? null,
        at: eventData.at ?? Date.now() / 1000
      }
    })
  } else if (event === 'text_chunk') {
    const text = data?.text || ''
    lastRunResultText.value += text
    const lastEntry = logEntries.value[logEntries.value.length - 1]
    if (lastEntry?.type === 'log' && lastEntry.isStream) {
      lastEntry.message += text
    } else {
      logEntries.value.push({
        type: 'log',
        time: new Date().toLocaleTimeString(),
        message: text,
        logType: 'info',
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
  activeNodeId.value = node?.id ?? null
}

function onStripNodeClick(nodeId: string) {
  activeNodeId.value = nodeId
  focusNodeId.value = nodeId
  setTimeout(() => { focusNodeId.value = null }, 1200)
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

function onRunExperimentClick() {
  if (!canRun.value) {
    ElMessage.warning('请先完成所有步骤')
    return
  }
  runPanelRef.value?.scrollIntoView?.({ behavior: 'smooth', block: 'nearest' })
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
  detailTrace.value = null
  selectedTraceForDetail.value = null
  logEntries.value = []
  lastRunResultText.value = ''
  activeNodeId.value = null
  focusNodeId.value = null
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
      runJustFinished.value = true
      setTimeout(() => { runJustFinished.value = false }, 700)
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
  min-height: 0;
}

.workbench-top {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: row;
  overflow: hidden;
}

.workbench-left {
  min-width: 0;
  min-height: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.run-panel {
  flex-shrink: 0;
  width: 420px;
  min-width: 320px;
  background: #f8fafc;
  border-left: 1px solid #e2e8f0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.run-panel--right {
  overflow-y: auto;
  overflow-x: hidden;
}

.execution-log-strip-wrap {
  flex-shrink: 0;
  height: 120px;
  min-height: 90px;
  max-height: 200px;
  border-top: 1px solid #e2e8f0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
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
  z-index: 30;
}

.floating-actions--top {
  top: 16px;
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

.eaw-prompt-dialog :deep(.el-dialog__body) {
  padding: 16px 20px;
}

.eaw-prompt-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.eaw-prompt-block {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.eaw-prompt-label {
  font-size: 11px;
  font-weight: 600;
  color: #64748b;
  text-transform: uppercase;
  letter-spacing: 0.04em;
}

.eaw-prompt-params {
  background: #f8fafc;
  padding: 12px 14px;
  border-radius: 8px;
  border: 1px solid #e2e8f0;
  font-size: 13px;
}

.eaw-prompt-row {
  display: flex;
  gap: 8px;
  margin-bottom: 4px;
}

.eaw-prompt-key {
  color: #475569;
  min-width: 90px;
}

.eaw-prompt-sep {
  color: #64748b;
}

.eaw-prompt-value {
  color: #0f172a;
  word-break: break-all;
}

.eaw-prompt-empty {
  color: #64748b;
}

</style>
