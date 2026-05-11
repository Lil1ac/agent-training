<template>
  <WorkflowWorkbenchLayout ref="layoutRef" v-if="taskId" :workbench="workbenchContext">
    <template #header-actions>
      <span class="pool-load-badge" :class="poolLoadBadgeClass">
        <i class="pool-load-dot"></i>
        <span>{{ poolLoadLabel }}</span>
      </span>
      <el-tag v-if="isStandardMode && viewData?.state?.status" :type="taskStatusTagType" effect="plain" class="header-status-tag">{{ taskStatusLabel }}</el-tag>
      <el-button type="default" plain :disabled="isStandardMode ? !viewData : !studentWorkflow?.id" @click="runHistoryDrawerVisible = true">运行记录</el-button>
      <el-button v-if="isStandardMode" type="success" plain @click="goToFreeMode">进入自由实验</el-button>
      <el-button v-else type="info" plain @click="goToStandardMode">返回标准演练</el-button>
    </template>
    <template #guide-suggested-input>
      <TaskTestCasesPanel
        :test-case-groups="(viewData as any)?.testCaseGroups ?? []"
        :test-cases="viewData?.testCases ?? []"
        :expected-output="(viewData as any)?.expectedOutput ?? ''"
        @fillInputs="fillTestInputs"
      />
    </template>
    <!-- 调试功能已关闭，插槽保留避免布局报错 -->
    <template v-if="isStandardMode" #all-completed-extra>
      <el-button type="primary" size="small" class="guide-go-free-btn" @click="goToFreeMode">
        进入自由实验
      </el-button>
    </template>
    <template #toolbar>
      <!-- 标准演练工具栏 -->
      <el-button-group v-if="isStandardMode">
        <el-button @click="handleReset" type="danger" plain :loading="resetLoading">重置进度</el-button>
        <el-button @click="saveGraph" :loading="saveLoading">保存进度</el-button>
        <el-button @click="validateStep" :loading="validateLoading" :disabled="isAllStepsCompleted">校验本步</el-button>
        <el-button type="primary" @click="() => completeStep()" :loading="completeLoading" :disabled="isAllStepsCompleted">完成本步</el-button>
        <el-button type="success" :loading="submitLoading" :disabled="!canSubmit" @click="handleSubmitTask">提交任务</el-button>
      </el-button-group>
      <!-- 自由实验工具栏 -->
      <el-button-group v-else>
        <el-button @click="handleRestoreSaved" :icon="Refresh" :loading="restoreLoading" :disabled="experimentRunLoading">恢复保存</el-button>
        <el-button type="primary" @click="saveWorkflow" :loading="experimentSaveLoading" :disabled="experimentRunLoading" :icon="Check">保存</el-button>
        <el-dropdown trigger="click" @command="(cmd: string) => cmd === 'resetToTemplate' && handleResetToTemplate()">
          <el-button :disabled="experimentRunLoading || resetToTemplateLoading">
            更多 <el-icon class="el-icon--right"><ArrowDown /></el-icon>
          </el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="resetToTemplate" :disabled="resetToTemplateLoading">重置为模板</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </el-button-group>
    </template>
    <template #property-panel="{ node, difyAppMode }">
      <PropertyPanel
        :node="node"
        :task-id="isExperimentMode ? effectiveTaskId : taskId"
        :dify-app-mode="difyAppMode"
        :conversation-variables="conversationVariablesList"
        :step-allow-edit-node-ids="isExperimentMode ? [] : (isAllStepsCompleted ? [] : stepDerivedFromValidators.allowEditNodeIds)"
        :step-editable-fields-by-node-id="isExperimentMode ? {} : (isAllStepsCompleted ? {} : stepDerivedFromValidators.editableFieldsByNodeId)"
      />
    </template>
    <template #right-panel>
      <!-- 聊天工作流面板 -->
      <WorkflowChatPanel
        v-if="isChatWorkflow"
        v-model="rightPanelChatInput"
        :messages="rightPanelChatMessages"
        :loading="rightPanelRunLoading"
        speech-enabled
        :audio-playing-index="rightPanelChatAudioIndex"
        :stt-loading="rightPanelChatSttLoading"
        @send="rightPanelRunHandler"
        @stop="rightPanelStopHandler"
        @play-audio="rightPanelPlayAudioHandler"
        @stop-audio="rightPanelStopAudioHandler"
        @voice-input="handleChatVoiceInput"
      />
      <!-- 普通工作流输入/结果面板 -->
      <RunInputAndResultPanel
        v-else
        :input-list="rightPanelInputList"
        :last-run-result-text="rightPanelResultText"
        :last-run-error="lastRunError"
        :run-loading="rightPanelRunLoading"
        :can-run="rightPanelCanRun"
        :has-file-upload="hasFileUpload"
        :uploaded-file-name="uploadedFileName"
        :file-upload-loading="fileUploadLoading"
        :retrieval-context="isStandardMode ? lastRunRetrievalContext : undefined"
        :last-workflow-run-id="isStandardMode ? lastWorkflowRunId : undefined"
        :run-just-finished="isStandardMode ? runJustFinished : undefined"
        :stop-loading="isStandardMode ? stopLoading : undefined"
        :show-stop="isExperimentMode ? false : undefined"
        :show-view-result="isExperimentMode ? false : undefined"
        editable-params
        @run="rightPanelRunHandler"
        @stop="isStandardMode ? stopRunClick : undefined"
        @show-run-result="isStandardMode ? showRunResultByRunId : undefined"
        @add-param="isExperimentMode ? addInputParam : undefined"
        @remove-param="isExperimentMode ? removeInputParam : undefined"
        @file-upload="doUploadFile"
        @file-clear="clearUploadedFile"
      />
    </template>
    <template #run-history-drawer>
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
        :task-name="currentTaskName"
        :feedback-loading="feedbackLoading"
        :dify-app-mode="difyAppMode"
        @trace-page-change="onTracePageChange"
        @toggle-compare="toggleTraceForCompare"
        @open-run-detail="openRunDetail"
        @fill-inputs-from-trace="fillInputsFromTraceAndCloseDrawer"
        @set-feedback="onSetFeedback"
        @clear-detail-trace="localClearDetailTrace"
      />
    </template>
  </WorkflowWorkbenchLayout>
</template>

<script setup lang="ts">
/**
 * 标准演练视图。画布相关 UI 与逻辑（布局、节点库、属性面板、执行条、运行记录、Start 输入同步等）与自由实验共用，
 * 由 WorkflowWorkbenchLayout 与 useWorkbenchStartNodeInputs 等统一实现；此处仅保留标准演练独有逻辑（含「校验本步」）。
 */
import { computed, onMounted, onUnmounted, ref, watch, inject, nextTick } from 'vue'
import type { Ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Refresh, Check, ArrowDown } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import useAuth from '@/composables/useAuth'
import labApi from '@/api/labApi'
import executionTraceApi from '@/api/executionTraceApi'
import taskApi from '@/api/taskApi'
import type { ExecutionTrace } from '@/api/types'
import type { StandardTrainingView, StandardStep, StepValidationResult, StepValidationError, StudentWorkflow, ExecuteStudentWorkflowRequest, ExecuteChatWorkflowRequest, StandardStepProtocol, Task } from '@/api/types'
import type { GuideStep } from '@/components/workflow/TaskGuidePanel.vue'
import { useTaskStore } from '@/stores/taskStore'
import { generateDiff, processGraphData, validateDifyDSLGraph } from '@/utils/workflowSerializer'
import { useStandardTrainingTraceHistory } from '@/composables/useStandardTrainingTraceHistory'

import WorkflowWorkbenchLayout from '@/components/workflow/WorkflowWorkbenchLayout.vue'
import type { WorkbenchLayoutContext } from '@/components/workflow/WorkflowWorkbenchLayout.vue'
import PropertyPanel from '@/components/workflow/PropertyPanel.vue'
import RunInputAndResultPanel from '@/components/experiment-analysis/RunInputAndResultPanel.vue'
import WorkflowChatPanel from '@/components/experiment-analysis/WorkflowChatPanel.vue'
import TaskTestCasesPanel from '@/components/experiment-analysis/TaskTestCasesPanel.vue'
import { isRagStep, getRagChunks } from '@/composables/useRagStep'
import { useWorkbenchStartNodeInputs } from '@/composables/useWorkbenchStartNodeInputs'
import { useConversationVariables } from '@/composables/useConversationVariables'
import RunHistoryDrawerContent from '@/components/experiment-analysis/RunHistoryDrawerContent.vue'
import { isChatWorkflow as isChatWorkflowUtil } from '@/utils/workflowChatUtils'
import { getLabelForPath } from '@/components/task-manage/config/protocol/configurableFields'
import { WORKFLOW_NODE_LABEL_MAP } from '@/utils/workflowNodeMeta'
import { useExecutionLogEntries, type LogEntry } from '@/composables/useExecutionLogEntries'
import { processDifySSEEvent } from '@/utils/difySSE'
import { randomUUID } from '@/utils/uuid'
import labSpeechApi from '@/api/labSpeechApi'
import { base64ChunksToAudioBlob } from '@/composables/useSpeech'
import {
  useWorkflowPool,
  isPoolUnavailableError,
  isPoolQueuedError,
  isWorkflowRunningError,
  waitForPoolSlot,
  useWorkflowRunPreflight
} from '@/composables/useWorkflowRun'
import { useWorkflowStream } from '@/composables/useWorkflowStream'
import { useWorkflowRunAnimation } from '@/composables/useWorkflowRunAnimation'
import { normalizeStartNodeIdToSys } from '@/utils/workflowChatUtils'
import { useWorkflowChat } from '@/composables/useWorkflowChat'

const props = withDefaults(defineProps<{ taskId?: string; mode?: 'standard' | 'experiment' }>(), { taskId: '', mode: 'standard' })
const route = useRoute()
const router = useRouter()
const { user } = useAuth()
const taskStore = useTaskStore()

/** 支持由 WorkflowWorkbench 传入 taskId，否则用路由参数 */
const taskId = computed(() => (props.taskId || route.params.taskId || '') as string)
const effectiveMode = computed(() => props.mode ?? 'standard')
const isStandardMode = computed(() => effectiveMode.value === 'standard')
const isExperimentMode = computed(() => effectiveMode.value === 'experiment')
const currentUserId = computed(() => (user.value as any)?.id || (user.value as any)?.userId || '')

/** 由 WorkflowWorkbench 注入：当前任务、运行记录等，未注入时使用本地状态 */
const injectedTask = inject<Ref<Task | null>>('workbenchTask')

/** 支持由 WorkflowWorkbench 传入 taskId，否则用路由参数 */
const effectiveTaskId = computed(() => (props.taskId || route.params.taskId || '') as string)
/** 本地记录的当前任务 ID（实验模式用） */
const localTask = ref<Task | null>(null)
/** 当前任务：优先使用 WorkflowWorkbench 注入的 workbenchTask，否则用本地加载的 task */
const currentTask = computed<Task | null>(() => injectedTask?.value ?? localTask.value)

/** 进入同一任务的自由实验 */
function goToFreeMode() {
  const id = taskId.value
  if (!id) return
  router.push({ name: 'learning-training-experiment', params: { taskId: id } })
}

/** 返回同一任务的标准演练 */
function goToStandardMode() {
  const id = taskId.value
  if (!id) return
  router.push({ name: 'learning-training-standard', params: { taskId: id } })
}

const viewData = ref<StandardTrainingView | null>(null)
const selectedNode = ref<any | null>(null)
const inspectorAnchor = ref<{ left: number; top: number; width: number; height: number } | null>(null)
const showGuide = ref(true)

/** 实验模式：学员工作流数据 */
const studentWorkflow = ref<StudentWorkflow | null>(null)
/** 实验模式：本地记录的已完成步骤 ID（不调校验接口，仅前端标记） */
const freeModeCompletedSteps = ref<string[]>([])
const experimentSaveLoading = ref(false)
const restoreLoading = ref(false)
const resetToTemplateLoading = ref(false)

/** 是否为聊天工作流（仅根据 difyAppMode === 'advanced-chat'）；标准模式用 viewData，实验模式用 currentTask */
const isChatWorkflow = computed(() => isChatWorkflowUtil(isExperimentMode.value ? currentTask.value?.difyAppMode : viewData.value?.difyAppMode))

/** 运行记录用：当前任务名称 */
const currentTaskName = computed(() => isExperimentMode.value ? (currentTask.value?.name ?? '') : (viewData.value?.taskName ?? ''))

/** 运行记录用：当前 difyAppMode */
const difyAppMode = computed(() => isExperimentMode.value ? currentTask.value?.difyAppMode : viewData.value?.difyAppMode)

/** 全局变量（两模式共用 composable，布局内渲染按钮与抽屉） */
const {
  conversationVariablesList,
  globalVarsDrawerVisible,
  syncConversationVariablesFromGraph,
  addConversationVariable,
  removeConversationVariable,
  touchConversationVariables,
  openDrawer: openGlobalVarsDrawer,
  setDrawerVisible: setGlobalVarsDrawerVisible
} = useConversationVariables({
  getGraphData: () => isExperimentMode.value
    ? (studentWorkflow.value?.graphData ?? currentTask.value?.templateGraph)
    : (viewData.value?.state?.graphData ?? viewData.value?.taskGraphData),
  isChatWorkflow,
  getFallbackGraphData: () => isExperimentMode.value
    ? currentTask.value?.templateGraph
    : viewData.value?.taskGraphData
})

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
/** 由 WorkflowWorkbench 注入的运行记录，未注入时使用本地 composable */
const injectedRunHistory = inject<{
  runHistoryDrawerVisible: Ref<boolean>
  setRunHistoryDrawerVisible: (v: boolean) => void
  clearDetailTrace: () => void
  traceList: Ref<any[]>
  traceListLoading: Ref<boolean>
  traceTotal: Ref<number>
  tracePage: Ref<number>
  tracePageSize: Ref<number>
  detailTrace: Ref<any>
  runDetailData: Ref<any>
  loadTraceList: () => Promise<void>
  onTracePageChange: (p: number) => void
  openRunDetail: (trace: any) => void
  createFillInputsFromTraceAndCloseDrawer: (inputListRef: Ref<{ key: string; value: string }[]>) => (trace: any) => void
  selectedTraceIdsForCompare: Ref<Set<string>>
  compareTraces: Ref<[any, any] | null>
  compareTracesLoading: Ref<boolean>
  feedbackLoading: Ref<boolean>
  toggleTraceForCompare: (trace: any, selected: boolean) => void
  openCompareFromHistory: () => Promise<void>
  onSetFeedback: (traceId: string, feedback: 'satisfied' | 'unsatisfied') => Promise<void>
}>('workbenchRunHistory')

const localRunHistoryDrawerVisible = ref(false)
/** 仅声明用到的实例方法，避免 InstanceType<typeof WorkflowWorkbenchLayout> 导致堆栈深度过高 */
const layoutRef = ref<{ focusNodeById?: (nodeId: string) => void } | null>(null)
/** 运行刚结束，用于右侧回答区飞入高亮动效 */
const runJustFinished = ref(false)
const activeNodeId = ref<string | null>(null)
const focusNodeId = ref<string | null>(null)
const {
  traceList: localTraceList,
  traceListLoading: localTraceListLoading,
  traceTotal: localTraceTotal,
  tracePage: localTracePage,
  tracePageSize: localTracePageSize,
  selectedTraceForDetail: localSelectedTraceForDetail,
  detailTrace: localDetailTrace,
  runDetailData: localRunDetailData,
  runDetailLoading: localRunDetailLoading,
  nodeExecutionByNodeIdFromTrace: localNodeExecutionByNodeIdFromTrace,
  logEntriesFromTrace: localLogEntriesFromTrace,
  loadTraceList: localLoadTraceList,
  onTracePageChange: localOnTracePageChange,
  openRunDetail: localOpenRunDetail,
  fillInputsFromTrace: localFillInputsFromTrace
} = useStandardTrainingTraceHistory(taskId, currentUserId)

const localClearDetailTrace = () => {
  if (injectedRunHistory) {
    injectedRunHistory.clearDetailTrace()
  } else {
    localDetailTrace.value = null
    localSelectedTraceForDetail.value = null
  }
}

const localSelectedTraceIdsForCompare = ref<Set<string>>(new Set())
const localCompareTraces = ref<[ExecutionTrace, ExecutionTrace] | null>(null)
const localCompareTracesLoading = ref(false)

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

const runHistoryDrawerVisible = computed({
  get: () => injectedRunHistory ? injectedRunHistory.runHistoryDrawerVisible.value : localRunHistoryDrawerVisible.value,
  set: (v) => (injectedRunHistory ? injectedRunHistory.setRunHistoryDrawerVisible(v) : (localRunHistoryDrawerVisible.value = v))
})
const traceList = computed(() => injectedRunHistory?.traceList.value ?? localTraceList.value)
const traceListLoading = computed(() => injectedRunHistory?.traceListLoading.value ?? localTraceListLoading.value)
const traceTotal = computed(() => injectedRunHistory?.traceTotal.value ?? localTraceTotal.value)
const tracePage = computed(() => injectedRunHistory?.tracePage.value ?? localTracePage.value)
const tracePageSize = computed(() => injectedRunHistory?.tracePageSize.value ?? localTracePageSize.value)
const detailTrace = computed(() => injectedRunHistory?.detailTrace.value ?? localDetailTrace.value)
const runDetailData = computed(() => injectedRunHistory?.runDetailData.value ?? localRunDetailData.value)
const loadTraceList = () => (injectedRunHistory ? injectedRunHistory.loadTraceList() : localLoadTraceList())
const onTracePageChange = (p: number) => (injectedRunHistory ? injectedRunHistory.onTracePageChange(p) : localOnTracePageChange(p))
const openRunDetail = (t: any) => (injectedRunHistory ? injectedRunHistory.openRunDetail(t) : localOpenRunDetail(t))
const selectedTraceIdsForCompare = injectedRunHistory ? injectedRunHistory.selectedTraceIdsForCompare : localSelectedTraceIdsForCompare
const compareTraces = injectedRunHistory ? injectedRunHistory.compareTraces : localCompareTraces
const compareTracesLoading = injectedRunHistory ? injectedRunHistory.compareTracesLoading : localCompareTracesLoading
const localFeedbackLoading = ref(false)
const feedbackLoading = injectedRunHistory ? injectedRunHistory.feedbackLoading : localFeedbackLoading
const runDetailLoading = injectedRunHistory ? (injectedRunHistory as any).runDetailLoading : localRunDetailLoading
const nodeExecutionByNodeIdFromTrace = injectedRunHistory ? (injectedRunHistory as any).nodeExecutionByNodeIdFromTrace : localNodeExecutionByNodeIdFromTrace
const logEntriesFromTrace = computed(() => (injectedRunHistory ? (injectedRunHistory as any).logEntriesFromTrace?.value : localLogEntriesFromTrace.value) ?? [])
/** 可写 ref，用于在 showRunResultByRunId 等处赋值 */
const detailTraceRef = injectedRunHistory ? injectedRunHistory.detailTrace : localDetailTrace
const runDetailDataRef = injectedRunHistory ? injectedRunHistory.runDetailData : localRunDetailData
const selectedTraceForDetailRef = injectedRunHistory ? (injectedRunHistory as any).selectedTraceForDetail : localSelectedTraceForDetail
const tracePageRef = injectedRunHistory ? injectedRunHistory.tracePage : localTracePage
const toggleTraceForCompare = (trace: ExecutionTrace, selected: boolean) =>
  injectedRunHistory ? injectedRunHistory.toggleTraceForCompare(trace, selected) : localToggleTraceForCompare(trace, selected)
const onSetFeedback = (traceId: string, feedback: 'satisfied' | 'unsatisfied') =>
  injectedRunHistory ? injectedRunHistory.onSetFeedback(traceId, feedback) : localOnSetFeedback(traceId, feedback)
const fillInputsFromTraceAndCloseDrawer = injectedRunHistory
  ? injectedRunHistory.createFillInputsFromTraceAndCloseDrawer(inputList)
  : ((trace: ExecutionTrace) => {
      localFillInputsFromTrace(trace, inputList)
      localRunHistoryDrawerVisible.value = false
    })

async function localOpenCompareFromHistory() {
  const set = localSelectedTraceIdsForCompare.value
  if (set.size !== 2) return
  const [id1, id2] = Array.from(set)
  const t1 = localTraceList.value.find((t: any) => t.id === id1)
  const t2 = localTraceList.value.find((t: any) => t.id === id2)
  if (!t1 || !t2) return
  localCompareTraces.value = null
  localCompareTracesLoading.value = true
  try {
    const [full1, full2] = await Promise.all([
      executionTraceApi.getExecutionTraceById(t1.id),
      executionTraceApi.getExecutionTraceById(t2.id)
    ])
    localCompareTraces.value = [full1, full2]
  } catch (e) {
    localCompareTraces.value = [t1, t2]
  } finally {
    localCompareTracesLoading.value = false
  }
}
function localToggleTraceForCompare(trace: ExecutionTrace, selected: boolean) {
  const set = new Set(localSelectedTraceIdsForCompare.value)
  if (selected) {
    if (set.size >= 2) return
    set.add(trace.id)
  } else set.delete(trace.id)
  localSelectedTraceIdsForCompare.value = set
  if (set.size === 2) localOpenCompareFromHistory()
}
async function localOnSetFeedback(traceId: string, feedback: 'satisfied' | 'unsatisfied') {
  localFeedbackLoading.value = true
  try {
    const next = localDetailTrace.value?.id === traceId && localDetailTrace.value?.feedback === feedback ? null : feedback
    await executionTraceApi.updateFeedback(traceId, next)
    if (localDetailTrace.value?.id === traceId) localDetailTrace.value = { ...localDetailTrace.value, feedback: next ?? undefined }
  } finally {
    localFeedbackLoading.value = false
  }
}

/** 执行流日志（公共 composable，与自由实验共用 workbench 时保证实时刷新） */
const { logEntries, pushEntry, appendLog, clear: clearLogEntries } = useExecutionLogEntries()

/** 运行动画：从 logEntries 推导节点执行状态，实验模式专用 */
const {
  liveNodeExecutionByNodeId: experimentLiveNodeExecutionByNodeId,
  activeNodeId: experimentActiveNodeId,
  focusNodeId: experimentFocusNodeId,
  onStripNodeClick: experimentOnStripNodeClick,
  clearActiveOnFinish
} = useWorkflowRunAnimation(logEntries)
/** 本次运行累积的流式输出正文，用于结果展示 */
const lastRunResultText = ref('')
/** 本次运行失败时的错误信息（workflow_finished status 为 failed 时设置） */
const lastRunError = ref('')

/** 聊天工作流（两模式统一状态） */
const {
  chatMessages,
  chatInput,
  conversationId,
  parentMessageId,
  ttsAudioChunks,
  chatSttLoading,
  abortController: chatAbortController,
  chatSpeechAudioPlayingIndex,
  handleChatPlayAudio,
  handleChatStopAudio,
  clearTtsCache: _clearTtsCache,
  playBlobForIndex: _playBlobForIndex,
  pushUserMessage: _pushUserMessage,
  pushAssistantPlaceholder: _pushAssistantPlaceholder,
  clearChat: _clearChat,
  stopGeneration: chatStopGeneration
} = useWorkflowChat({ getUserId: () => currentUserId.value })

/** 池负载监控 */
const {
  poolLoadLabel, poolLoadBadgeClass,
  refreshPoolLoad, startPolling: startPoolPolling, stopPolling: stopPoolPolling
} = useWorkflowPool({ isChatWorkflow })

const { assertPreflightNotRunning } = useWorkflowRunPreflight({
  getUserId: () => currentUserId.value,
  onPreflightBlocked: (message) => appendLog(message, 'info')
})

async function handleChatVoiceInput(blob: Blob) {
  if (!currentUserId.value) {
    ElMessage.warning('未登录')
    return
  }
  chatSttLoading.value = true
  try {
    const text = await labSpeechApi.audioToText(currentUserId.value, blob)
    const t = (text || '').trim()
    if (t) {
      chatInput.value = chatInput.value ? `${chatInput.value.trimEnd()} ${t}` : t
    }
  } catch (e: any) {
    ElMessage.error(e?.message || '语音识别失败')
  } finally {
    chatSttLoading.value = false
  }
}

/** 统一的 SSE 事件处理器（标准/实验统一） */
function handleSSEEvent(eventData: any) {
  processDifySSEEvent(eventData, {
    pushEntry,
    appendLog,
    addChunkText: (text) => { lastRunResultText.value += text },
    appendStreamChunk: (text, assistantPlain) => {
      lastRunResultText.value += text
      if (isChatWorkflow.value) {
        const last = chatMessages.value[chatMessages.value.length - 1]
        if (last && last.role === 'assistant' && assistantPlain) last.content += assistantPlain
      }
    },
    setTaskId: (id) => { if (!currentDifyTaskId.value) currentDifyTaskId.value = id },
    setWorkflowRunId: (id) => { lastWorkflowRunId.value = id },
    setConversationId: (id) => { conversationId.value = id },
    setParentMessageId: (id) => { parentMessageId.value = id },
    onTtsAudioChunk: (b64) => {
      if (isChatWorkflow.value && b64) ttsAudioChunks.value.push(b64)
    },
    onTtsEnd: () => {
      if (!isChatWorkflow.value) return
      const chunks = [...ttsAudioChunks.value]
      ttsAudioChunks.value = []
      if (chunks.length === 0) return
      try {
        const blob = base64ChunksToAudioBlob(chunks)
        const idx = chatMessages.value.length - 1
        if (idx >= 0 && chatMessages.value[idx]?.role === 'assistant') {
          _playBlobForIndex(idx, blob)
        }
      } catch {
        /* ignore */
      }
    },
    onWorkflowFinished: () => { clearActiveOnFinish() },
    onWorkflowFinishedWithStatus: (status, error) => {
      if (status === 'failed') lastRunError.value = error || '执行失败'
    }
  })
}

const safeHandleEvent = (jsonStr: string) => {
  try {
    const eventData = JSON.parse(jsonStr)
    handleSSEEvent(eventData)
  } catch (e) {
    console.warn('JSON 解析错误', e)
  }
}

/** ========== 实验模式专用变量 ========== */
const experimentRunLoading = ref(false)
const experimentInputList = ref<InputParam[]>([])

/** ========== 右侧面板统一数据（两模式共用） ========== */
const rightPanelInputList = computed(() => isExperimentMode.value ? experimentInputList.value : inputList.value)
const rightPanelResultText = lastRunResultText
const rightPanelRunLoading = computed(() => isExperimentMode.value ? experimentRunLoading.value : runLoading.value)
const rightPanelCanRun = computed(() => isExperimentMode.value
  ? (!!studentWorkflow.value?.id && !!studentWorkflow.value?.graphData)
  : canRun.value)
const rightPanelRunHandler = computed(() => {
  if (isExperimentMode.value) return isChatWorkflow.value ? runChatWorkflow : runWorkflow
  return isChatWorkflow.value ? runStandardChat : runStandard
})
const rightPanelChatInput = chatInput
const rightPanelChatMessages = chatMessages
const rightPanelChatAudioIndex = chatSpeechAudioPlayingIndex
const rightPanelChatSttLoading = chatSttLoading
const rightPanelStopHandler = chatStopGeneration
const rightPanelPlayAudioHandler = handleChatPlayAudio
const rightPanelStopAudioHandler = handleChatStopAudio

/** useWorkflowStream */
const { runStream } = useWorkflowStream()

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

function getRunFailureMessage(error: any, contextText: string): string {
  const status = error?.status || error?.response?.status
  const code = error?.code || error?.response?.data?.error?.code || error?.response?.data?.code
  const raw = String(error?.message || '')
  if (status === 500) {
    return `${contextText}服务暂时异常（500），请稍后重试；若持续出现请联系教师。`
  }
  if (status === 502 || status === 503 || status === 504) {
    return `${contextText}服务繁忙（${status}），请稍后重试。`
  }
  if (code && code !== 'Unknown') {
    return `${contextText}失败：${code}`
  }
  return `${contextText}失败：${raw || '未知错误'}`
}

async function runWithPoolRetry(action: () => Promise<void>, contextText: string): Promise<void> {
  const delays = [3000, 6000, 12000]
  let attempt = 0
  while (true) {
    try {
      await action()
      return
    } catch (error: any) {
      if (isPoolQueuedError(error) && currentUserId.value && attempt < delays.length) {
        if (attempt === 0) {
          await ElMessageBox.alert(
            '当前执行环境繁忙，已进入队列。系统将在空闲 App 释放后自动重试，请保持页面打开。',
            '执行环境排队中',
            { confirmButtonText: '知道了', type: 'warning' }
          )
        }
        attempt++
        ElMessage.warning(`${contextText}已进入执行队列，轮到后将自动重试...`)
        appendLog(`${contextText}已进入执行队列，等待空闲 App...`, 'info')
        await waitForPoolSlot(currentUserId.value)
        appendLog('检测到空闲 App，正在重新发起执行...', 'info')
        continue
      }
      if (!isPoolUnavailableError(error) || attempt >= delays.length) throw error
      if (attempt === 0) {
        await ElMessageBox.alert(
          '当前执行环境暂无可用 App，系统将自动排队并重试，请稍候。',
          '执行环境繁忙',
          { confirmButtonText: '知道了', type: 'warning' }
        )
      }
      const waitMs = delays[attempt++]
      ElMessage.warning(`${contextText}执行环境繁忙，${Math.round(waitMs / 1000)} 秒后自动重试...`)
      await sleep(waitMs)
    }
  }
}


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
  if (!currentUserId.value) return
  if (isExperimentMode.value) {
    if (effectiveTaskId.value) loadTraceList()
  } else {
    if (taskId.value) loadTraceList()
  }
}

// 从实训首页「上次实验」跳转：打开运行记录 Drawer 并选中指定 trace
const pendingTraceIdFromQuery = ref<string | null>(null)
watch(
  () => route.query.traceId as string | undefined,
  (traceId) => {
    if (!traceId || route.params.taskId !== taskId.value) return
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
      if (full && full.taskId === taskId.value) {
        openRunDetail(full)
      }
      pendingTraceIdFromQuery.value = null
    }).catch(() => { pendingTraceIdFromQuery.value = null })
  }
)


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
  // 实验模式：使用实验模式专用的实时数据
  if (isExperimentMode.value) return experimentLiveNodeExecutionByNodeId.value
  if (runLoading.value) return liveNodeExecutionByNodeId.value
  if (detailTrace.value && Object.keys(nodeExecutionByNodeIdFromTrace.value).length > 0) return nodeExecutionByNodeIdFromTrace.value
  return liveNodeExecutionByNodeId.value
})

/** 底部执行流使用的 logEntries：运行中=实时流；选中历史记录=trace 推导 */
const effectiveLogEntries = computed<LogEntry[]>(() => {
  // 实验模式
  if (isExperimentMode.value) {
    if (experimentRunLoading.value) return logEntries.value
    if (detailTrace.value && logEntriesFromTrace.value.length > 0) return logEntriesFromTrace.value
    return logEntries.value
  }
  // 标准模式
  if (runLoading.value) return logEntries.value
  if (detailTrace.value && logEntriesFromTrace.value.length > 0) return logEntriesFromTrace.value
  return logEntries.value
})

/** 按 nodeId 的代码节点配置（画布 data），供执行流卡片展示代码，SSE 不返回代码 */
const nodeConfigByNodeId = computed<Record<string, { code?: string; code_language?: string }>>(() => {
  const nodes = taskStore.originalGraph?.nodes ?? []
  const map: Record<string, { code?: string; code_language?: string }> = {}
  for (const n of nodes) {
    const t = n.data?.type ?? n.data?.originalType ?? n.type
    if (t === 'code') {
      map[n.id] = { code: n.data?.code ?? '', code_language: n.data?.code_language ?? 'python3' }
    }
  }
  return map
})

/** 配置气泡打开时高亮与选中节点相连的边 */
const highlightEdgeIdsWhenConfigOpen = computed(() => {
  const node = selectedNode.value
  if (!node?.id) return [] as string[]
  const list = taskStore.currentEdges || []
  return list
    .filter((e: any) => e.source === node.id || e.target === node.id)
    .map((e: any) => e.id)
    .filter(Boolean)
})

/** 供 WorkflowWorkbenchLayout 复用的统一上下文（与自由模式共用同一布局） */
const workbenchContext = computed(() => {
  // ========== 实验模式上下文 ==========
  if (isExperimentMode.value) {
    const taskProtocolValue = normalizeProtocol((currentTask.value as any)?.standardStepProtocol)
    const taskStepsValue = (() => {
      const steps = taskProtocolValue?.steps || []
      if (steps.length === 0) return []
      const completed = freeModeCompletedSteps.value
      const sorted = [...steps].sort((a, b) => (a.index || 0) - (b.index || 0))
      const firstUndoneIndex = sorted.findIndex(s => !completed.includes(s.stepId))
      return sorted.map((s, idx) => {
        let status: 'wait' | 'done' | 'active' = 'wait'
        if (completed.includes(s.stepId)) status = 'done'
        else if (firstUndoneIndex === idx) status = 'active'
        return { id: s.stepId, title: s.title, guide: s.guide, status, canSkip: false }
      })
    })()
    return {
      hasContent: !!currentTask.value,
      isStandardMode: false,
      headerTitle: currentTask.value?.name || '自由实验',
      headerTagLabel: '自由实验',
      headerTagType: 'info' as const,
      canvasReadOnly: false,
      canvasStepPolicy: undefined,
      canvasCurrentStep: undefined,
      nodeExecutionByNodeId: nodeExecutionByNodeId.value,
      nodeConfigByNodeId: nodeConfigByNodeId.value,
      focusNodeId: experimentFocusNodeId.value,
      highlightNodeIds: [],
      highlightEdgeIds: highlightEdgeIdsWhenConfigOpen.value,
      difyAppMode: currentTask.value?.difyAppMode ?? undefined,
      stepAllowedNodeTypes: undefined,
      guideSteps: taskStepsValue,
      guideAllowComplete: true,
      guideShowReset: true,
      showGuide,
      selectedNode: selectedNode.value,
      inspectorAnchor: inspectorAnchor.value,
      setInspectorAnchor: (rect: { left: number; top: number; width: number; height: number } | null) => { inspectorAnchor.value = rect },
      effectiveLogEntries: effectiveLogEntries.value,
      activeNodeId: experimentActiveNodeId.value,
      pausedAtNodeId: null,
      trace: detailTrace.value ?? null,
      runHistoryDrawerVisible,
      onNodeSelect: handleNodeSelect,
      clearSelectedNode: () => { selectedNode.value = null; inspectorAnchor.value = null },
      onStepClick: (_step: any, _index: number) => {},
      focusNodeById: (nodeId: string) => { layoutRef.value?.focusNodeById?.(nodeId) },
      onStripNodeClick: (id: string) => experimentOnStripNodeClick(id),
      onGuideComplete: experimentHandleStepComplete,
      onGuideReset: experimentHandleStepsReset,
      onRunHistoryDrawerOpen: onRunHistoryDrawerOpen,
      taskDescription: currentTask.value?.description ?? '',
      guideAllCompleted: taskStepsValue.length === 0 ? true : taskStepsValue.every((s: any) => s.status === 'done'),
      conversationVariables: isChatWorkflow.value
        ? {
            list: conversationVariablesList,
            drawerVisible: globalVarsDrawerVisible,
            add: addConversationVariable,
            remove: removeConversationVariable,
            touch: touchConversationVariables,
            openDrawer: openGlobalVarsDrawer,
            setDrawerVisible: setGlobalVarsDrawerVisible
          }
        : undefined
    } as unknown as WorkbenchLayoutContext
  }

  // ========== 标准模式上下文 ==========
  return {
    hasContent: !!viewData.value,
    isStandardMode: true,
    headerTitle: viewData.value?.taskName || '标准演练',
    headerTagLabel: '标准演练',
    headerTagType: 'primary' as const,
    canvasReadOnly: isAllStepsCompleted.value,
    canvasStepPolicy: effectiveStepPolicy.value,
    canvasCurrentStep: currentStep.value,
    nodeExecutionByNodeId: nodeExecutionByNodeId.value,
    nodeConfigByNodeId: nodeConfigByNodeId.value,
    focusNodeId: focusNodeId.value,
    highlightNodeIds: [],
    highlightEdgeIds: highlightEdgeIdsWhenConfigOpen.value,
    difyAppMode: viewData.value?.difyAppMode ?? undefined,
    stepAllowedNodeTypes: isAllStepsCompleted.value ? [] : stepAllowedNodeTypesForSidebar.value,
    guideSteps: guidedSteps.value,
    guideShowReset: false,
    showGuide,
    selectedNode: selectedNode.value,
    inspectorAnchor: inspectorAnchor.value,
    setInspectorAnchor: (rect: { left: number; top: number; width: number; height: number } | null) => { inspectorAnchor.value = rect },
    effectiveLogEntries: effectiveLogEntries.value,
    activeNodeId: activeNodeId.value,
    pausedAtNodeId: null,
    trace: detailTrace.value ?? null,
    runHistoryDrawerVisible,
    onNodeSelect: handleNodeSelect,
    clearSelectedNode: () => { selectedNode.value = null; inspectorAnchor.value = null },
    onStepClick: (_step: any, _index: number) => { /* 步骤点击时由 Layout 内 focusNodeById 定位并打开检查器 */ },
    focusNodeById: (nodeId: string) => { layoutRef.value?.focusNodeById?.(nodeId) },
    onStripNodeClick: onStripNodeClick,
    onGuideComplete: handleStepComplete,
    onGuideReset: undefined,
    onRunHistoryDrawerOpen: onRunHistoryDrawerOpen,
    taskDescription: viewData.value?.taskDescription ?? '',
    guideAllCompleted: isAllStepsCompleted.value,
    conversationVariables: isChatWorkflow.value
      ? {
          list: conversationVariablesList,
          drawerVisible: globalVarsDrawerVisible,
          add: addConversationVariable,
          remove: removeConversationVariable,
          touch: touchConversationVariables,
          openDrawer: openGlobalVarsDrawer,
          setDrawerVisible: setGlobalVarsDrawerVisible
        }
      : undefined
  } as unknown as WorkbenchLayoutContext
})

/** 画布共用：Start 节点文件变量与输入同步（与 WorkflowWorkbenchLayout 两模式共用一致） */
const {
  startNodeHasFileVariable,
  startNodeFileVariableName,
  buildInputListFromStartNode,
  buildInputParamsFromStartNode
} = useWorkbenchStartNodeInputs()

const hasFileUpload = computed(() => {
  if (isExperimentMode.value) return startNodeHasFileVariable.value
  const fu = viewData.value?.parameters?.file_upload
  const fromParams = fu && typeof fu === 'object' && (fu.document?.enabled || fu.image?.enabled) === true
  return fromParams || startNodeHasFileVariable.value
})

const uploadedFileId = ref<string | null>(null)
const uploadedFileName = ref('')
const fileUploadLoading = ref(false)

const doUploadFile = async (file: File) => {
  if (!file || !currentUserId.value) return
  try {
    fileUploadLoading.value = true
    const res = await labApi.uploadFile(currentUserId.value, taskId.value, file, 'standard')
    uploadedFileId.value = res?.id ?? null
    uploadedFileName.value = file.name
  } catch (e: any) {
    ElMessage.error(e?.message || '上传失败')
  } finally {
    fileUploadLoading.value = false
  }
}

const clearUploadedFile = () => {
  uploadedFileId.value = null
  uploadedFileName.value = ''
}

const showRunResultByRunId = async (workflowRunId: string) => {
  if (!taskId.value || !workflowRunId) return
  runHistoryDrawerVisible.value = true
  selectedTraceForDetailRef.value = null
  detailTraceRef.value = null
  runDetailDataRef.value = null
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
  tracePageRef.value = 1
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

function fillTestInputs(variableValues: Record<string, string>) {
  if (isChatWorkflow.value) {
    chatInput.value = (variableValues.query ?? variableValues[Object.keys(variableValues)[0]] ?? '').trim()
    return
  }
  const list = inputList.value
  list.forEach((p) => {
    const key = (p.key || '').trim()
    if (key && variableValues[key] !== undefined) p.value = variableValues[key]
  })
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
    const targetNodeId = (s as any).validators?.find((v: any) => v.type === 'NODE_EXISTS')?.nodeId ?? (s as any).targetNodeId
    return {
      id: s.stepId || String(i + 1),
      title: s.title,
      guide: s.guide,
      status,
      canSkip: false,
      targetNodeId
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

/** 实训任务状态文案（未开始/进行中/已提交） */
const taskStatusLabel = computed(() => {
  const s = viewData.value?.state?.status ?? ''
  if (s === 'NOT_STARTED') return '未开始'
  if (s === 'IN_PROGRESS') return '进行中'
  if (s === 'SUBMITTED') return '已提交'
  return s || '未开始'
})

const taskStatusTagType = computed(() => {
  const s = viewData.value?.state?.status ?? ''
  if (s === 'SUBMITTED') return 'success'
  if (s === 'IN_PROGRESS') return 'primary'
  return 'info'
})

/** 可提交：进行中且步骤已完成 */
const canSubmit = computed(() => {
  return viewData.value?.state?.status === 'IN_PROGRESS' && canRun.value
})

const submitLoading = ref(false)
const handleSubmitTask = async () => {
  if (!currentUserId.value || !taskId.value || !canSubmit.value) return
  submitLoading.value = true
  try {
    await labApi.submitTask(currentUserId.value, taskId.value, 'standard')
    await loadView()
    ElMessage.success('提交成功')
  } catch (e: any) {
    const msg = e?.response?.data?.message ?? e?.message ?? '提交失败'
    ElMessage.error(msg)
  } finally {
    submitLoading.value = false
  }
}

const isAllStepsCompleted = computed(() => {
  // 完成所有步骤后，画布与属性面板应整体锁定，避免“步骤已结束但又能编辑”的割裂体验
  return canRun.value
})

// 标准模式全部完成后仅提示，不自动跳转；用户可点击「进入自由实验」
const didCompleteToastRef = ref(false)
watch(isAllStepsCompleted, (completed) => {
  if (!completed || !taskId.value || didCompleteToastRef.value) return
  didCompleteToastRef.value = true
  ElMessage.success({ message: '标准演练已完成', duration: 2000 })
}, { flush: 'post' })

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

// 当前画布上的节点 ID 集合（原图未删 + 本步新加），用于「按需解锁」节点库
const currentCanvasNodeIds = computed(() => {
  const orig = taskStore.originalGraph?.nodes ?? []
  const deleted = new Set(taskStore.deletedNodes ?? [])
  const fromOrig = orig.filter((n: any) => n?.id && !deleted.has(n.id)).map((n: any) => n.id)
  const fromAdded = (taskStore.addedNodes ?? []).map((n: any) => n.id).filter(Boolean)
  return new Set([...fromOrig, ...fromAdded])
})

// 本步允许添加的节点类型：仅当存在「尚未满足」的 NODE_EXISTS 时才解锁该类型（添加后锁定，删除后再解锁）
const stepAllowedNodeTypesForSidebar = computed(() => {
  const step = currentStep.value
  if (!step?.validators?.length) return []
  const nodeIdsOnCanvas = currentCanvasNodeIds.value
  const types = new Set<string>()
  for (const v of step.validators) {
    if (v.type !== 'NODE_EXISTS' || !v.nodeType) continue
    const requiredNodeId = (v as any).nodeId ?? (v as any).node_id
    if (!requiredNodeId) {
      types.add(v.nodeType)
      continue
    }
    if (!nodeIdsOnCanvas.has(requiredNodeId)) types.add(v.nodeType)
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
    await labApi.resetState(currentUserId.value, taskId.value, 'standard')
    ElMessage.success('重置成功')
    
    // 清空日志
    clearLogEntries()
    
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


/** 从 Dify parameters 中仅提取变量默认值 Map，不用于决定有哪些变量（变量以开始节点为准） */
const getDefaultValueMapFromParameters = (parameters: any): Map<string, string> => {
  const map = new Map<string, string>()
  try {
    const form = Array.isArray(parameters?.user_input_form) ? parameters.user_input_form : []
    const allowedControlTypes = ['text-input', 'paragraph', 'select'] as const
    for (const item of form) {
      if (!item || typeof item !== 'object') continue
      const [rawControlType] = Object.keys(item)
      if (!allowedControlTypes.includes(rawControlType as any)) continue
      const config = (item as any)[rawControlType]
      if (!config?.variable) continue
      const variable = String(config.variable).trim()
      if (!variable) continue
      map.set(variable, config.default ?? '')
    }
  } catch (e) {
    console.warn('从 parameters 提取默认值失败', e)
  }
  return map
}

/** 从 Dify parameters.user_input_form 构建实验输入列表，变量名与发布态 API 一致，避免「X is required in input form」 */
function buildInputListFromParameters(parameters: any, valueMap: Map<string, string>): Array<{ key: string; value: string; fixedKey?: boolean; label?: string; required?: boolean; controlType?: 'text-input' | 'paragraph' | 'select'; options?: string[] }> {
  const list: Array<{ key: string; value: string; fixedKey?: boolean; label?: string; required?: boolean; controlType?: 'text-input' | 'paragraph' | 'select'; options?: string[] }> = []
  const form = Array.isArray(parameters?.user_input_form) ? parameters.user_input_form : []
  const allowedControlTypes = ['text-input', 'paragraph', 'select'] as const
  const normalizeOptions = (raw: unknown): string[] | undefined => {
    if (!Array.isArray(raw)) return undefined
    const items = raw
      .map((item) => {
        if (typeof item === 'string' || typeof item === 'number' || typeof item === 'boolean') {
          return String(item).trim()
        }
        if (item && typeof item === 'object') {
          const anyItem = item as Record<string, unknown>
          const fromLabel = anyItem.label
          const fromValue = anyItem.value
          if (fromLabel != null && String(fromLabel).trim()) return String(fromLabel).trim()
          if (fromValue != null && String(fromValue).trim()) return String(fromValue).trim()
        }
        return ''
      })
      .filter((x) => x.length > 0)
    return items.length > 0 ? items : undefined
  }
  for (const item of form) {
    if (!item || typeof item !== 'object') continue
    const rawControlType = Object.keys(item).find((k) => allowedControlTypes.includes(k as any))
    if (!rawControlType) continue
    const config = (item as any)[rawControlType]
    if (!config || typeof config !== 'object') continue
    const variable = config.variable != null ? String(config.variable).trim() : ''
    if (!variable) continue
    const controlType = rawControlType as 'text-input' | 'paragraph' | 'select'
    list.push({
      key: variable,
      value: valueMap.get(variable) ?? config.default ?? '',
      fixedKey: true,
      label: (config.label ?? variable).trim(),
      required: config.required === true,
      controlType,
      options: normalizeOptions(config.options)
    })
  }
  return list
}

const loadView = async () => {
  if (!currentUserId.value) return
  viewData.value = await labApi.getView(currentUserId.value, taskId.value)

  const baseGraph = viewData.value?.state?.graphData || viewData.value?.taskGraphData
  const graphObj = processGraphData(baseGraph)
  const valueMap = viewData.value?.parameters
    ? getDefaultValueMapFromParameters(viewData.value.parameters)
    : new Map<string, string>()
  // 标准模式：实验输入以当前图的 Start 节点为准，与画布一致；教师修改模板并保存后，实验输入会同步为新变量。
  // 仅当图中无 Start 或 Start 无 variables 时，才回退到 Dify parameters.user_input_form。
  const fromStartNode = buildInputListFromStartNode(graphObj, valueMap, isChatWorkflow.value)
  if (fromStartNode.length > 0) {
    inputList.value = fromStartNode
  } else {
    const fromParams = buildInputListFromParameters(viewData.value?.parameters, valueMap)
    inputList.value = fromParams
  }

  taskStore.setTaskData(graphObj, undefined, [])
  taskStore.setStepPolicy(effectiveStepPolicy.value || null, stepDerivedFromValidators.value)
  syncConversationVariablesFromGraph()
}

onMounted(async () => {
  if (isExperimentMode.value) {
    // 实验模式：加载学员工作流
    if (effectiveTaskId.value) {
      await experimentHandleTaskSelect(effectiveTaskId.value)
    }
  } else {
    // 标准模式：加载视图数据
    await loadView()
  }
  await refreshPoolLoad()
  startPoolPolling()
  const reRun = (window.history.state as any)?.reRunInputs
  if (reRun && typeof reRun === 'object') {
    if (isExperimentMode.value) {
      if (experimentInputList.value.length > 0) {
        const map = new Map(Object.entries(reRun).map(([k, v]) => [k, String(v ?? '')]))
        experimentInputList.value.forEach((p) => {
          if (map.has(p.key)) p.value = map.get(p.key)!
        })
      }
    } else if (inputList.value.length > 0) {
      const map = new Map(Object.entries(reRun).map(([k, v]) => [k, String(v ?? '')]))
      inputList.value.forEach((p) => {
        if (map.has(p.key)) p.value = map.get(p.key)!
      })
    }
  }
})

onUnmounted(() => {
  taskStore.setStepPolicy(null)
  stopPoolPolling()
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
    const graphDiff = generateDiff()
    const base = viewData.value?.state?.graphData ?? viewData.value?.taskGraphData ?? {}
    const baseObj = typeof base === 'string' ? (base ? JSON.parse(base) : {}) : { ...base }
    const graphData: Record<string, unknown> = {
      ...baseObj,
      graph: { ...(baseObj.graph as object), ...graphDiff }
    }
    if (isChatWorkflow.value && conversationVariablesList.value.length > 0) {
      graphData.conversation_variables = conversationVariablesList.value.map((v) => ({
        id: v.id ?? randomUUID(),
        name: v.name || '',
        value_type: v.value_type || 'string',
        value: v.value ?? '',
        description: v.description ?? ''
      }))
    }
    const state = await labApi.saveWorkflow({
      userId: currentUserId.value,
      taskId: taskId.value,
      graphData
    }, 'standard')
    if (viewData.value) viewData.value.state = state as any
    taskStore.setTaskData(processGraphData(state.graphData), undefined, [])
    taskStore.setStepPolicy(effectiveStepPolicy.value || null, stepDerivedFromValidators.value)
    // 保存后按新图的 Start 节点刷新实验输入，与画布一致
    const newGraphObj = processGraphData(state.graphData)
    const valueMapFromCurrent = new Map(inputList.value.map((p) => [p.key, p.value]))
    const fromStartNode = buildInputListFromStartNode(newGraphObj, valueMapFromCurrent, isChatWorkflow.value)
    if (fromStartNode.length > 0) {
      inputList.value = fromStartNode
    } else {
      const valueMapParams = viewData.value?.parameters ? getDefaultValueMapFromParameters(viewData.value.parameters) : new Map<string, string>()
      inputList.value = buildInputListFromParameters(viewData.value?.parameters ?? null, valueMapParams)
    }
    ElMessage.success('已保存标准演练进度')
  } catch (e) {
    ElMessage.error('保存失败')
  } finally {
    saveLoading.value = false
  }
}

/** 节点类型 key 转展示标签（如 llm → LLM 节点），统一用类型名不展示节点 id */
function getNodeTypeLabel(typeKey: string | undefined): string {
  if (!typeKey) return '该节点'
  const norm = (typeKey || '').toLowerCase().replace(/_/g, '-')
  return WORKFLOW_NODE_LABEL_MAP[norm] || typeKey
}

/** 用 code + 节点类型标签拼出校验错误展示文案（如「请添加节点「LLM」」「请连接「LLM」→「知识库检索」」），一律不展示节点 id */
function formatValidationErrorMessage(err: StepValidationError): string {
  if (!err?.message) return '本步校验未通过'
  const { code, nodeType, sourceNodeType, targetNodeType } = err

  if (code === 'NODE_EXISTS' && nodeType) {
    return `请添加节点「${getNodeTypeLabel(nodeType)}」`
  }
  if (code === 'EDGE_EXISTS' && (sourceNodeType || targetNodeType)) {
    return `请连接「${getNodeTypeLabel(sourceNodeType)}」→「${getNodeTypeLabel(targetNodeType)}」`
  }
  if (code === 'FIELD_EQUALS') {
    const nodeId = err.nodeId
    const fieldPath = err.fieldPath
    if (nodeId && fieldPath) {
      const nodes = [
        ...(taskStore.addedNodes || []),
        ...(taskStore.originalGraph?.nodes || []).filter((n: any) => !taskStore.deletedNodes?.includes(n?.id))
      ]
      const node = nodes.find((n: any) => n?.id === nodeId)
      const nt = node?.data?.type || node?.data?.originalType || nodeType || ''
      const nodeName = node?.data?.title || node?.data?.label || getNodeTypeLabel(nt) || getNodeTypeLabel(nodeType) || '该节点'
      const fieldLabel = getLabelForPath(fieldPath, nt) || fieldPath
      return `请配置节点「${nodeName}」的「${fieldLabel}」`
    }
    if (nodeType) {
      const fieldLabel = fieldPath ? (getLabelForPath(fieldPath, nodeType) || fieldPath) : '字段'
      return `请配置节点「${getNodeTypeLabel(nodeType)}」的「${fieldLabel}」`
    }
  }
  return stripNodeIdFromMessage(err.message, err.nodeId)
}

/** 从校验提示文案中移除节点 id，替换为通用表述；连线类文案用「源节点」「目标节点」，其余用「本步要求的节点」（与参数校验一致） */
function stripNodeIdFromMessage(message: string, nodeId?: string | null): string {
  if (!message) return message
  const isEdgeMessage = /连接|连线|→|->/.test(message)
  const placeholder = '本步要求的节点'
  const sourceLabel = '源节点'
  const targetLabel = '目标节点'

  let out = message
  // 先处理「」内的长数字：连线类第一处→源节点、第二处→目标节点；非连线类→本步要求的节点
  if (isEdgeMessage) {
    let count = 0
    out = out.replace(/「\d{10,}」/g, () => (++count === 1 ? `「${sourceLabel}」` : `「${targetLabel}」`))
    let countSpace = 0
    out = out.replace(/(\s)\d{10,}(?=\s|$|→|->)/g, (_, space) =>
      ++countSpace === 1 ? `${space}${sourceLabel}` : `${space}${targetLabel}`
    )
  } else {
    out = out.replace(/「\d{10,}」/g, `「${placeholder}」`)
    out = out.replace(/(\s)\d{10,}(?=\s|$)/g, `$1${placeholder}`)
  }
  // 再替换已知的 nodeId（可能非数字）
  if (nodeId && out.includes(nodeId)) {
    const firstIdx = out.indexOf(nodeId)
    out = out.slice(0, firstIdx) + sourceLabel + out.slice(firstIdx + nodeId.length)
    if (isEdgeMessage) {
      const secondIdx = out.indexOf(nodeId)
      if (secondIdx !== -1) out = out.slice(0, secondIdx) + targetLabel + out.slice(secondIdx + nodeId.length)
    } else {
      out = out.replace(new RegExp(escapeRegex(nodeId), 'g'), placeholder)
    }
  }
  return out.trim() || '本步校验未通过'
}

function escapeRegex(s: string): string {
  return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

const validateStep = async () => {
  if (!currentUserId.value) return
  try {
    validateLoading.value = true
    const graphData = generateDiff()
    const res: StepValidationResult = await labApi.validateStep({
      userId: currentUserId.value,
      taskId: taskId.value,
      graphData
    }, 'standard')
    if (res.passed) {
      ElMessage.success('本步校验通过')
    } else {
      const first = res.errors?.[0]
      ElMessage.error(first ? formatValidationErrorMessage(first) : '本步校验未通过')
    }
  } catch (e) {
    ElMessage.error('校验失败')
  } finally {
    validateLoading.value = false
  }
}

const completeStep = async (mode: 'standard' | 'experiment' = 'standard') => {
  if (!currentUserId.value) {
    ElMessage.error('用户未登录或登录已过期')
    return
  }
  if (!taskId.value) {
    ElMessage.error('任务 ID 无效')
    return
  }
  try {
    completeLoading.value = true
    const graphData = generateDiff()
    const state = await labApi.completeStep({
      userId: currentUserId.value,
      taskId: taskId.value,
      graphData
    }, mode) as any

    if (!state) {
      ElMessage.error('服务器返回数据异常')
      return
    }

    if (mode === 'standard') {
      if (viewData.value) viewData.value.state = state as any
    } else {
      if (studentWorkflow.value) {
        studentWorkflow.value.graphData = state.graphData
        studentWorkflow.value.completedSteps = state.completedSteps
      }
    }
    taskStore.setTaskData(processGraphData(state.graphData), undefined, [])
    taskStore.setStepPolicy(effectiveStepPolicy.value || null, stepDerivedFromValidators.value)
    freeModeCompletedSteps.value = state.completedSteps ?? []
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

const runStandard = async (retryAttempt = 0) => {
  if (!currentUserId.value) return
  if (!canRun.value) {
    ElMessage.warning('请先完成所有步骤')
    return
  }
  if (!(await assertPreflightNotRunning())) return

  runLoading.value = true
  currentDifyTaskId.value = null
  lastWorkflowRunId.value = null
  runAbortController.value = null
  detailTraceRef.value = null
  selectedTraceForDetailRef.value = null
  clearLogEntries()
  lastRunResultText.value = ''
  lastRunError.value = ''
  activeNodeId.value = null
  focusNodeId.value = null
  appendLog('开始执行（发布态）...', 'info')

  const inputs: Record<string, any> = {}
  inputList.value.forEach(param => {
    if (param.key) inputs[param.key] = param.value
  })
  if (uploadedFileId.value) {
    const fileKey = startNodeFileVariableName.value
    inputs[fileKey] = [{ type: 'document', transfer_method: 'local_file', upload_file_id: uploadedFileId.value }]
  }

  const controller = labApi.executeStream(
    { userId: currentUserId.value, taskId: taskId.value, inputs },
    'standard',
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
      if (isWorkflowRunningError(err)) {
        ElMessage.warning('该学生已有正在运行的实验，请稍后重试')
        appendLog('该学生已有正在运行的实验，请稍后重试', 'info')
        runLoading.value = false
        currentDifyTaskId.value = null
        runAbortController.value = null
        return
      }
      if (isPoolQueuedError(err) && retryAttempt < 3 && currentUserId.value) {
        if (retryAttempt === 0) {
          ElMessageBox.alert(
            '当前执行环境繁忙，已进入队列。系统将在空闲 App 释放后自动重试，请保持页面打开。',
            '执行环境排队中',
            { confirmButtonText: '知道了', type: 'warning' }
          ).catch(() => undefined)
        }
        ElMessage.warning('已进入执行队列，轮到后将自动重试...')
        appendLog('已进入执行队列，等待空闲 App...', 'info')
        runLoading.value = false
        currentDifyTaskId.value = null
        runAbortController.value = null
        waitForPoolSlot(currentUserId.value)
          .then(() => {
            appendLog('检测到空闲 App，正在重新发起执行...', 'info')
            void runStandard(retryAttempt + 1)
          })
          .catch((queueErr) => {
            ElMessage.error(queueErr?.message || '排队通知失败，请稍后重试')
            appendLog(`排队通知失败: ${queueErr?.message || '未知错误'}`, 'error')
          })
        return
      }
      if (isPoolUnavailableError(err) && retryAttempt < 3) {
        if (retryAttempt === 0) {
          ElMessageBox.alert(
            '当前执行环境暂无可用 App，系统将自动重试，请稍候。',
            '执行环境繁忙',
            { confirmButtonText: '知道了', type: 'warning' }
          ).catch(() => undefined)
        }
        const waitMs = [3000, 6000, 12000][retryAttempt]
        ElMessage.warning(`执行环境繁忙，${Math.round(waitMs / 1000)} 秒后自动重试...`)
        runLoading.value = false
        setTimeout(() => { void runStandard(retryAttempt + 1) }, waitMs)
        return
      }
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

/** 聊天工作流：发送消息并流式接收回复（复用 runStandardStream，传 query/conversation_id/parent_message_id） */
const runStandardChat = async (retryAttempt = 0) => {
  if (!currentUserId.value || !canRun.value) return
  const query = chatInput.value?.trim() || ''
  if (!query) return
  if (!(await assertPreflightNotRunning())) return
  chatMessages.value.push({ role: 'user', content: query })
  chatMessages.value.push({ role: 'assistant', content: '' })
  chatInput.value = ''
  ttsAudioChunks.value = []
  runLoading.value = true
  currentDifyTaskId.value = null
  lastWorkflowRunId.value = null
  runAbortController.value = null
  detailTraceRef.value = null
  selectedTraceForDetailRef.value = null
  clearLogEntries()
  lastRunResultText.value = ''
  lastRunError.value = ''
  appendLog('开始对话...', 'info')
  const payload: import('@/api/labApi').LabRunRequest = {
    userId: currentUserId.value,
    taskId: taskId.value,
    inputs: {},
    query,
    conversation_id: conversationId.value ?? undefined,
    parent_message_id: parentMessageId.value ?? undefined,
    conversation_variables: isChatWorkflow.value && conversationVariablesList.value.length > 0
      ? conversationVariablesList.value.map((v) => ({
          id: v.id,
          name: v.name,
          value_type: v.value_type ?? 'string',
          value: v.value ?? '',
          description: v.description ?? ''
        }))
      : undefined
  }
  const controller = labApi.executeChatStream(
    payload as any,
    'standard',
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
      if (isWorkflowRunningError(err)) {
        ElMessage.warning('该学生已有正在运行的实验，请稍后重试')
        appendLog('该学生已有正在运行的实验，请稍后重试', 'info')
        runLoading.value = false
        currentDifyTaskId.value = null
        runAbortController.value = null
        const last = chatMessages.value[chatMessages.value.length - 1]
        if (last && last.role === 'assistant' && !last.content.trim()) {
          last.content = '该学生已有正在运行的实验，请稍后重试'
        }
        return
      }
      if (isPoolQueuedError(err) && retryAttempt < 3 && currentUserId.value) {
        if (retryAttempt === 0) {
          ElMessageBox.alert(
            '当前执行环境繁忙，已进入队列。系统将在空闲 App 释放后自动重试，请保持页面打开。',
            '执行环境排队中',
            { confirmButtonText: '知道了', type: 'warning' }
          ).catch(() => undefined)
        }
        ElMessage.warning('已进入执行队列，轮到后将自动重试...')
        appendLog('已进入执行队列，等待空闲 App...', 'info')
        runLoading.value = false
        currentDifyTaskId.value = null
        runAbortController.value = null
        waitForPoolSlot(currentUserId.value)
          .then(() => {
            appendLog('检测到空闲 App，正在重新发起执行...', 'info')
            void runStandardChat(retryAttempt + 1)
          })
          .catch((queueErr) => {
            ElMessage.error(queueErr?.message || '排队通知失败，请稍后重试')
            appendLog(`排队通知失败: ${queueErr?.message || '未知错误'}`, 'error')
            const last = chatMessages.value[chatMessages.value.length - 1]
            if (last && last.role === 'assistant' && !last.content.trim()) {
              last.content = queueErr?.message || '排队通知失败，请稍后重试'
            }
          })
        return
      }
      if (isPoolUnavailableError(err) && retryAttempt < 3) {
        if (retryAttempt === 0) {
          ElMessageBox.alert(
            '当前执行环境暂无可用 App，系统将自动重试，请稍候。',
            '执行环境繁忙',
            { confirmButtonText: '知道了', type: 'warning' }
          ).catch(() => undefined)
        }
        const waitMs = [3000, 6000, 12000][retryAttempt]
        ElMessage.warning(`执行环境繁忙，${Math.round(waitMs / 1000)} 秒后自动重试...`)
        runLoading.value = false
        setTimeout(() => { void runStandardChat(retryAttempt + 1) }, waitMs)
        return
      }
      appendLog(`执行失败: ${err?.message || '未知错误'}`, 'error')
      runLoading.value = false
      currentDifyTaskId.value = null
      runAbortController.value = null
      const last = chatMessages.value[chatMessages.value.length - 1]
      if (last && last.role === 'assistant') last.content = last.content || `错误: ${err?.message || '未知错误'}`
    },
    () => {
      appendLog('对话完成', 'success')
      runLoading.value = false
      currentDifyTaskId.value = null
      runAbortController.value = null
      const last = chatMessages.value[chatMessages.value.length - 1]
      if (last && last.role === 'assistant' && !last.content.trim()) {
        last.content = lastRunResultText.value?.trim() || '(无回复内容)'
      }
    }
  )
  runAbortController.value = controller ?? null
}

const stopRunClick = async () => {
  if (!currentUserId.value || !currentDifyTaskId.value) return
  try {
    stopLoading.value = true
    await labApi.stopRun(currentUserId.value, taskId.value, currentDifyTaskId.value, 'standard')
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

/** ========== 实验模式（Experiment Mode）函数 ========== */

/** 实验模式：深拷贝图数据 */
function toStoreGraph(g: any) {
  if (!g) return g
  return typeof g === 'object' ? JSON.parse(JSON.stringify(g)) : g
}

/** 实验模式：同步输入参数 */
const syncInputParams = () => {
  try {
    const graphData = generateDiff()
    const currentMap = new Map(experimentInputList.value.map((i) => [i.key, i.value]))
    const newInputs = buildInputParamsFromStartNode(graphData, currentMap, isChatWorkflow.value)
    experimentInputList.value = newInputs.length > 0 ? newInputs : []
  } catch (e) {
    console.error('自动同步 Start 节点参数失败', e)
  }
}

const addInputParam = () => {
  experimentInputList.value.push({ key: '', value: '' })
}

const removeInputParam = (index: number) => {
  experimentInputList.value.splice(index, 1)
}

/** 监听路由参数变化 */
watch(() => route.params.taskId, (newId) => {
  if (!props.taskId && newId && newId !== effectiveTaskId.value) {
    experimentHandleTaskSelect(newId as string)
  }
}, { immediate: true })

/** 监听模式变化，切换模式时加载对应数据 */
watch(() => effectiveMode.value, (newMode) => {
  if (newMode === 'experiment') {
    experimentHandleTaskSelect(effectiveTaskId.value)
  } else {
    loadView()
  }
})

/** 处理任务选择（实验模式） */
const experimentHandleTaskSelect = async (id: string) => {
  clearLogEntries()
  experimentInputList.value = []
  studentWorkflow.value = null
  selectedNode.value = null
  freeModeCompletedSteps.value = []
  conversationVariablesList.value = []
  setGlobalVarsDrawerVisible(false)
  chatMessages.value = []
  conversationId.value = null
  parentMessageId.value = null
  chatInput.value = ''
  taskStore.clearChanges()
  taskStore.setStepPolicy(null)

  try {
    if (!injectedTask) {
      const task = await taskApi.getTaskById(id)
      localTask.value = task
    } else {
      localTask.value = null
    }
    await fetchStudentWorkflow()
    const reRun = (window.history.state as any)?.reRunInputs
    if (reRun && typeof reRun === 'object') {
      const map = new Map(Object.entries(reRun).map(([k, v]) => [k, String(v ?? '')]))
      experimentInputList.value.forEach((p) => {
        if (map.has(p.key)) p.value = map.get(p.key)!
      })
      if (experimentInputList.value.length === 0 && map.size > 0) {
        experimentInputList.value = [...map.entries()].map(([key, value]) => ({ key, value }))
      }
    }
  } catch (error) {
    console.error('获取任务详情失败', error)
  }
}

const fetchStudentWorkflow = async () => {
  if (!effectiveTaskId.value) return
  try {
    const res = await labApi.getOrCreateWorkflow(currentUserId.value, effectiveTaskId.value, 'experiment')
    if (res) studentWorkflow.value = res as any
    freeModeCompletedSteps.value = studentWorkflow.value?.completedSteps ?? []
    const graphData = studentWorkflow.value?.graphData || currentTask.value?.templateGraph
    const graphObj = graphData ? processGraphData(graphData) : null
    taskStore.setTaskData(toStoreGraph(graphObj) ?? { nodes: [], edges: [] }, undefined, [])
    taskStore.setStepPolicy(null)
    syncInputParams()
    syncConversationVariablesFromGraph()
  } catch (error) {
    console.error('获取学员工作流失败', error)
    if (currentTask.value) {
      const graphObj = processGraphData(currentTask.value.templateGraph)
      taskStore.setTaskData(toStoreGraph(graphObj) ?? { nodes: [], edges: [] }, undefined, [])
      taskStore.setStepPolicy(null)
      syncInputParams()
      syncConversationVariablesFromGraph()
    }
  }
}

/** 恢复保存：从服务端拉取上次保存的内容 */
const handleRestoreSaved = async () => {
  if (!effectiveTaskId.value) {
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

/** 重置为模板 */
const handleResetToTemplate = async () => {
  if (!effectiveTaskId.value) {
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
      { confirmButtonText: '确定重置', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  resetToTemplateLoading.value = true
  try {
    const templateGraph = currentTask.value!.templateGraph
    const graphObj = processGraphData(templateGraph)
    taskStore.setTaskData(toStoreGraph(graphObj) ?? { nodes: [], edges: [] }, undefined, [])
    taskStore.setStepPolicy(null)
    syncInputParams()

    let workflow = studentWorkflow.value
    if (!workflow) {
      const res = await labApi.getOrCreateWorkflow(currentUserId.value, effectiveTaskId.value, 'experiment') as any
      workflow = res || null
      studentWorkflow.value = workflow as any
    }
    if (workflow) {
      const graphData = typeof templateGraph === 'string'
        ? templateGraph
        : JSON.parse(JSON.stringify(templateGraph))
      const res = await labApi.saveWorkflow({
        userId: currentUserId.value,
        taskId: effectiveTaskId.value,
        graphData
      }, 'experiment') as any
      if (res) studentWorkflow.value = res
      syncConversationVariablesFromGraph()
    }
    ElMessage.success('已重置为任务初始模板')
  } catch (e) {
    console.error('重置为模板失败', e)
    ElMessage.error('重置为模板失败，请稍后重试')
  } finally {
    resetToTemplateLoading.value = false
  }
}

/** 保存学员工作流 */
const saveWorkflow = async () => {
  if (!studentWorkflow.value) return
  experimentSaveLoading.value = true
  try {
    let graphDiff = generateDiff()
    if (isChatWorkflow.value) graphDiff = normalizeStartNodeIdToSys(graphDiff)
    if (!validateDifyDSLGraph(graphDiff)) {
      ElMessage.warning('图结构校验未完全通过，请检查节点 id、类型与位置后重试')
    }
    let baseData: any = {}
    try {
      if (studentWorkflow.value.graphData) {
        baseData = typeof studentWorkflow.value.graphData === 'string'
          ? JSON.parse(studentWorkflow.value.graphData)
          : studentWorkflow.value.graphData
      } else if (currentTask.value?.templateGraph) {
        baseData = typeof currentTask.value.templateGraph === 'string'
          ? JSON.parse(currentTask.value.templateGraph)
          : currentTask.value.templateGraph
      }
    } catch (e) {
      console.warn('解析基础数据失败，将创建新结构', e)
    }
    if (!baseData) baseData = {}
    let finalData = { ...baseData }
    if (finalData.workflow?.graph) {
      finalData.workflow.graph = {
        ...finalData.workflow.graph,
        ...graphDiff,
        ...(graphDiff.viewport && { viewport: graphDiff.viewport })
      }
    } else {
      if (!finalData.graph) finalData.graph = {}
      finalData.graph = {
        ...finalData.graph,
        ...graphDiff,
        ...(graphDiff.viewport && { viewport: graphDiff.viewport })
      }
      if (!finalData.features) {
        finalData.features = {
          opening_statement: '',
          suggested_questions: [],
          sensitive_word_avoidance: { enabled: false },
          file_upload: { enabled: false }
        }
      }
    }
    if (isChatWorkflow.value) {
      finalData.conversation_variables = conversationVariablesList.value.length > 0
        ? conversationVariablesList.value.map((v) => ({
            id: v.id || randomUUID(),
            name: v.name || '',
            value_type: v.value_type || 'string',
            value: v.value ?? '',
            description: v.description ?? ''
          }))
        : []
    }
    studentWorkflow.value.graphData = finalData
    const res = await labApi.saveWorkflow({ userId: currentUserId.value, taskId: effectiveTaskId.value, graphData: studentWorkflow.value.graphData }, 'experiment') as any
    if (res) {
      studentWorkflow.value = res
      const graphObj = processGraphData(res.graphData)
      taskStore.setTaskData(toStoreGraph(graphObj) ?? { nodes: [], edges: [] }, undefined, [])
      taskStore.setStepPolicy(null)
      syncInputParams()
      ElMessage.success('保存成功')
    }
  } catch (error) {
    console.error('保存失败', error)
    ElMessage.error('保存失败')
  } finally {
    experimentSaveLoading.value = false
  }
}

/** 实验模式：普通工作流执行 */
const runWorkflow = async () => {
  if (!studentWorkflow.value?.id || !studentWorkflow.value?.graphData) {
    ElMessage.warning(studentWorkflow.value?.id ? '请先保存配置' : '工作流未初始化')
    return
  }
  if (!(await assertPreflightNotRunning('experiment'))) return
  clearLogEntries()
  lastRunResultText.value = ''
  lastRunError.value = ''
  clearActiveOnFinish()
  appendLog('开始执行（自由实验）...', 'info')
  const inputs: Record<string, any> = {}
  experimentInputList.value.forEach(param => { if (param.key) inputs[param.key] = param.value })
  if (uploadedFileId.value) {
    const fileKey = startNodeFileVariableName.value
    inputs[fileKey] = [{ type: 'document', transfer_method: 'local_file', upload_file_id: uploadedFileId.value }]
  }
  const req: ExecuteStudentWorkflowRequest = {
    workflowId: studentWorkflow.value.id,
    inputs,
    userId: currentUserId.value,
    taskId: effectiveTaskId.value,
    graph: generateDiff()
  }
  try {
    await runWithPoolRetry(
      () => runStream('', req, (eventData) => handleSSEEvent(eventData), { mode: 'experiment' }),
      '工作流'
    )
    appendLog('执行完成', 'success')
  } catch (error: any) {
    ElMessage.error(getRunFailureMessage(error, '工作流执行'))
    appendLog(`执行失败: ${error?.message || '未知错误'}`, 'error')
  }
}

/** 实验模式：聊天工作流执行 */
const runChatWorkflow = async () => {
  if (experimentRunLoading.value) return
  if (!studentWorkflow.value?.id) {
    ElMessage.warning('工作流未初始化')
    return
  }
  if (!studentWorkflow.value?.graphData) {
    ElMessage.warning('请先保存配置')
    return
  }
  if (!(await assertPreflightNotRunning('experiment'))) return
  const query = chatInput.value?.trim() || ''
  if (!query) {
    ElMessage.warning('请输入消息')
    return
  }
  chatMessages.value.push({ role: 'user', content: query })
  chatMessages.value.push({ role: 'assistant', content: '' })
  chatInput.value = ''
  ttsAudioChunks.value = []
  experimentRunLoading.value = true
  detailTraceRef.value = null
  selectedTraceForDetailRef.value = null
  clearLogEntries()
  lastRunResultText.value = ''
  lastRunError.value = ''
  clearActiveOnFinish()
  appendLog('开始对话...', 'info')
  const graphDiff = normalizeStartNodeIdToSys(generateDiff())
  const graphPayload: Record<string, unknown> = { ...graphDiff }
  if (isChatWorkflow.value && conversationVariablesList.value.length > 0) {
    graphPayload.conversation_variables = conversationVariablesList.value.map((v) => ({
      id: v.id || randomUUID(),
      name: v.name || '',
      value_type: v.value_type || 'string',
      value: v.value ?? '',
      description: v.description ?? ''
    }))
  }
  const req: ExecuteChatWorkflowRequest = {
    workflowId: studentWorkflow.value.id,
    userId: currentUserId.value,
    taskId: effectiveTaskId.value,
    graph: graphPayload,
    query,
    inputs: {},
    files: [],
    conversation_id: conversationId.value ?? undefined,
    parent_message_id: parentMessageId.value ?? undefined
  }
  chatAbortController.value = new AbortController()
  try {
    await runWithPoolRetry(
      () => runStream('', req, (eventData) => handleSSEEvent(eventData), {
        signal: chatAbortController.value?.signal,
        mode: 'experiment'
      }),
      '对话'
    )
    await nextTick()
    const lastMsg = chatMessages.value[chatMessages.value.length - 1]
    if (lastMsg && lastMsg.role === 'assistant') {
      if (!lastMsg.content.trim()) {
        const replyText = lastRunResultText.value?.trim() || ''
        lastMsg.content = replyText || '(无回复内容)'
      }
    }
    appendLog('对话完成', 'success')
  } catch (error: any) {
    if ((error?.name === 'AbortError') || (error?.message?.includes?.('abort'))) {
      appendLog('已停止生成', 'info')
    } else {
      ElMessage.error(getRunFailureMessage(error, '对话执行'))
      appendLog(`执行失败: ${error?.message || '未知错误'}`, 'error')
      const lastMsg = chatMessages.value[chatMessages.value.length - 1]
      if (lastMsg && lastMsg.role === 'assistant') lastMsg.content = `错误: ${error?.message || '未知错误'}`
    }
  } finally {
    experimentRunLoading.value = false
    chatAbortController.value = null
  }
}

/** 实验模式：步骤完成（保存到数据库） */
const experimentHandleStepComplete = () => {
  void completeStep('experiment')
}

/** 实验模式：重置步骤（调用后端 API 重置进度） */
const experimentHandleStepsReset = async () => {
  if (!currentUserId.value) {
    ElMessage.error('用户未登录或登录已过期')
    return
  }
  try {
    await labApi.resetState(currentUserId.value, taskId.value, 'experiment')
    freeModeCompletedSteps.value = []
    // 重置后重新获取工作流数据
    const res = await labApi.getOrCreateWorkflow(currentUserId.value, taskId.value, 'experiment')
    if (res) {
      studentWorkflow.value = res as any
      freeModeCompletedSteps.value = (res as any).completedSteps ?? []
      const graphData = (res as any).graphData || currentTask.value?.templateGraph
      const graphObj = graphData ? processGraphData(graphData) : null
      taskStore.setTaskData(toStoreGraph(graphObj) ?? { nodes: [], edges: [] }, undefined, [])
    }
    ElMessage.success('已重置')
  } catch (e: any) {
    ElMessage.error(e?.message || '重置失败')
  }
}

/** normalizeProtocol */
const normalizeProtocol = (raw: any): StandardStepProtocol | null => {
  if (!raw) return null
  try {
    const p = typeof raw === 'string' ? JSON.parse(raw) : raw
    if (!p || typeof p !== 'object') return null
    const steps = Array.isArray(p.steps) ? p.steps : []
    return {
      mode: 'STANDARD',
      taskId: String(p.taskId || effectiveTaskId.value || ''),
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
</script>

<style scoped>
.text-secondary {
  color: var(--text-color-secondary);
  font-size: 13px;
}

.guide-go-free-btn {
  flex-shrink: 0;
}

.workflow-container {
  display: flex;
  flex-direction: column;
  height: 100%;
  width: 100%;
  background-color: var(--panel-bg);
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
  background: var(--panel-surface, #fdfcfa);
  padding: 12px 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid var(--panel-border, #e8e4dd);
  z-index: 5;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

.pool-load-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  border-radius: 999px;
  border: 1px solid transparent;
  font-size: 12px;
  font-weight: 600;
  line-height: 1;
}

.pool-load-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  display: inline-block;
}

.pool-load-badge.is-normal {
  color: var(--status-success-color);
  background: var(--status-success-bg);
  border-color: var(--status-success-border);
}

.pool-load-badge.is-normal .pool-load-dot {
  background: var(--status-success-color);
}

.pool-load-badge.is-busy {
  color: #92400e;
  background: rgba(255, 153, 0, 0.12);
  border-color: rgba(255, 153, 0, 0.35);
}

.pool-load-badge.is-busy .pool-load-dot {
  background: var(--el-color-warning);
}

.pool-load-badge.is-critical {
  color: var(--status-fail-color);
  background: var(--status-fail-bg);
  border-color: var(--status-fail-border);
}

.pool-load-badge.is-critical .pool-load-dot {
  background: var(--status-fail-color);
}

.current-task-title {
  margin: 0;
  font-size: 18px;
  font-weight: 700;
  color: var(--panel-text);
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
  width: clamp(320px, 32vw, 420px);
  min-width: min(320px, 42vw);
  background: var(--panel-bg);
  border-left: 1px solid var(--panel-border);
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
  border-top: 1px solid var(--panel-border);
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
  width: min(360px, calc(100% - 40px));
  height: calc(100% - 40px);
  background: var(--panel-surface, #fdfcfa);
  border-radius: 12px;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.08);
  border: 1px solid var(--panel-border, #e8e4dd);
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

@media (max-width: 980px) {
  .workbench-top {
    flex-direction: column;
  }

  .run-panel {
    width: 100%;
    min-width: 0;
    height: min(42vh, 360px);
    border-left: 0;
    border-top: 1px solid var(--panel-border);
  }
}

</style>
