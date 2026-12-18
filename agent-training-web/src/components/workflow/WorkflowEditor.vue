<template>
  <el-result v-if="experimentLoadError" icon="warning" title="画布暂时无法打开" :sub-title="experimentLoadError">
    <template #extra>
      <el-button v-if="practice" @click="router.push(problemRoute(taskId))">返回题面</el-button>
      <el-button type="primary" @click="experimentHandleTaskSelect(effectiveTaskId)">重新加载</el-button>
    </template>
  </el-result>
  <WorkflowWorkbenchLayout ref="layoutRef" v-else-if="taskId" :workbench="workbenchContext">
    <template #header-actions>
      <el-tag v-if="isStandardMode && viewData?.state?.status" :type="taskStatusTagType" effect="plain" class="header-status-tag">{{ taskStatusLabel }}</el-tag>
      <el-button
        v-if="isStandardMode && (showEvaluation || (evaluationLoadFailed && viewData?.state?.status === 'SUBMITTED'))"
        plain
        :icon="DocumentChecked"
        :type="evaluationResult ? evaluationTagType(evaluationResult.status) : 'default'"
        @click="openEvaluation"
      >{{ evaluationResult && evaluationResult.status !== 'NOT_SUBMITTED' ? evaluationStatusLabels[evaluationResult.status] : '自动判题' }}</el-button>
      <el-button v-if="!examId" type="default" plain :disabled="isStandardMode ? !viewData : !studentWorkflow?.id" @click="runHistoryDrawerVisible = true">运行记录</el-button>
      <el-button v-if="examId" plain :icon="ArrowLeft" @click="router.push({ name: 'learning-exam', params: { examId } })">返回测试</el-button>
      <el-button v-else-if="isStandardMode" type="success" plain @click="goToFreeMode">进入自由实验</el-button>
      <template v-else-if="practice">
        <el-button plain @click="router.push(problemRoute(taskId))">返回题面</el-button>
        <el-button class="practice-submit" type="success" :disabled="!draftReady||experimentRunLoading||practiceBusy||experimentVersionOutdated"
          @click="bench?.submit()">提交评测</el-button>
      </template>
      <el-button v-else type="info" plain @click="goToStandardMode">返回标准演练</el-button>
    </template>
    <template v-if="practice && currentTask" #problem>
      <div class="oj"><ProblemStatement :task="currentTask" compact :readonly="!canFillSample || practiceBusy" @try="bench?.choose($event)" /></div>
    </template>
    <template v-if="practice && currentTask" #practice-bench>
      <PracticeBench ref="bench" v-model:note="draftNote" :task="currentTask" :source="source"
        :sample-index="practiceSampleIndex" :disabled="!canFillSample" :run-full="runForPractice"
        @fill="fillPractice" @busy="practiceBusy=$event" @focus="locatePracticeNode" />
    </template>
    <template #guide-suggested-input>
      <TaskTestCasesPanel
        :test-case-groups="(viewData as any)?.testCaseGroups ?? []"
        :test-cases="viewData?.testCases ?? []"
        :expected-output="(viewData as any)?.expectedOutput ?? ''"
        @fillInputs="fillTestInputs"
      />
    </template>
    <template #dialogs>
      <el-drawer v-model="evaluationOpen" title="评测结果" size="min(460px, 100vw)" append-to-body>
        <EvaluationSummary :result="evaluationResult" :loading="evaluationLoading"
          :failed="evaluationLoadFailed" @refresh="refreshEvaluation" />
      </el-drawer>
    </template>
    <!-- 调试功能已关闭，插槽保留避免布局报错 -->
    <template v-if="isStandardMode && !examId" #all-completed-extra>
      <el-button type="primary" size="small" class="guide-go-free-btn" @click="goToFreeMode">
        进入自由实验
      </el-button>
    </template>
    <template #toolbar>
      <el-tag v-if="isStandardMode && protocolOutdated" type="warning">教学内容已更新，请重置进度后继续；历史运行记录仍可查看</el-tag>
      <!-- 标准演练工具栏 -->
      <el-button-group v-if="isStandardMode">
        <el-button @click="handleReset" type="danger" plain :loading="resetLoading" :disabled="runLoading">重置进度</el-button>
        <el-button @click="saveGraph" :loading="saveLoading" :disabled="protocolOutdated">保存进度</el-button>
        <el-button @click="validateStep" :loading="validateLoading" :disabled="protocolOutdated || isAllStepsCompleted">校验本步</el-button>
        <el-button type="primary" @click="() => completeStep()" :loading="completeLoading" :disabled="protocolOutdated || isAllStepsCompleted">完成本步</el-button>
        <el-button type="success" :loading="submitLoading" :disabled="!canSubmit" @click="handleSubmitTask">提交任务</el-button>
      </el-button-group>
      <el-tag v-if="isExperimentMode && experimentVersionOutdated" type="warning">任务已发布新版本，请在“更多”中重置为模板；历史运行记录仍可查看</el-tag>
      <!-- 自由实验工具栏 -->
      <template v-if="practice && !experimentVersionOutdated">
        <el-dropdown trigger="click">
          <el-button :disabled="experimentRunLoading||practiceBusy||!draftReady">
            {{ source==='blank'?'自主搭建':'初始画布' }} <el-icon><ArrowDown /></el-icon>
          </el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item @click="switchStart">{{ source==='blank'?'切换到初始画布':'切换到自主搭建' }}</el-dropdown-item>
              <el-dropdown-item @click="draft.reset">重置当前草稿</el-dropdown-item>
              <el-dropdown-item @click="bench?.notes()">实验笔记</el-dropdown-item>
              <el-dropdown-item @click="draft.save">保存到服务器</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-button-group>
          <el-button title="撤销 Ctrl+Z" :disabled="!draft.undoable.value" @click="draft.undo()">撤销</el-button>
          <el-button title="重做 Ctrl+Y" :disabled="!draft.redoable.value" @click="draft.redo()">重做</el-button>
        </el-button-group>
        <el-dropdown trigger="click" @command="(id: string) => layoutRef?.focusNodeById?.(id)">
          <el-button :disabled="!draftReady || !locatable.length">定位节点<el-icon><ArrowDown /></el-icon></el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item v-for="item in locatable" :key="item.id" :command="item.id">
                {{ item.parentId ? '↳ ' : '' }}{{ item.title }}
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-button text class="draft-state" :disabled="!draftReady || practiceBusy || experimentRunLoading"
          :type="['conflict','offline'].includes(draft.sync.state.value)?'warning':'default'"
          :title="draft.sync.reason.value||'立即同步草稿与笔记'" @click="draft.save">{{ draft.sync.status.value }}</el-button>
      </template>
      <el-button-group v-else-if="isExperimentMode">
        <el-button @click="handleRestoreSaved" :icon="Refresh" :loading="restoreLoading" :disabled="experimentRunLoading">恢复保存</el-button>
        <el-button type="primary" @click="saveWorkflow" :loading="experimentSaveLoading" :disabled="experimentRunLoading || experimentVersionOutdated" :icon="Check">保存</el-button>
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
    <template #property-panel="{ node, workflowMode }">
      <PropertyPanel
        :node="node"
        :task-id="isExperimentMode ? effectiveTaskId : taskId"
        :workflow-mode="workflowMode"
        :step-allow-edit-node-ids="isExperimentMode ? [] : (isAllStepsCompleted ? [] : stepDerivedFromValidators.allowEditNodeIds)"
        :step-editable-fields-by-node-id="isExperimentMode ? {} : (isAllStepsCompleted ? {} : stepDerivedFromValidators.editableFieldsByNodeId)"
      />
    </template>
    <template #right-panel>
      <el-alert v-if="currentRunStatus === 'QUEUED' || currentRunStatus === 'CLAIMED'"
        title="正在排队，开始后会自动展示运行进展；可点击停止取消等待" type="info" :closable="false" show-icon />
      <!-- 聊天工作流面板 -->
      <WorkflowChatPanel
        v-if="isChatWorkflow"
        v-model="rightPanelChatInput"
        :messages="rightPanelChatMessages"
        :can-run="rightPanelCanRun"
        :run-hint="rightPanelRunHint"
        :loading="rightPanelRunLoading"
        :input-list="rightPanelInputList"
        :has-file-upload="hasFileUpload"
        :uploaded-file-name="uploadedFileName"
        :file-upload-loading="fileUploadLoading"
        @new-chat="_clearChat"
        @send="rightPanelRunHandler"
        @stop="rightPanelStopHandler"
        @file-upload="doUploadFile"
        @file-clear="clearUploadedFile"
      />
      <!-- 普通工作流输入/结果面板 -->
      <RunInputAndResultPanel
        v-else
        :input-list="rightPanelInputList"
        :practice="!!practice"
        :last-run-result-text="rightPanelResultText"
        :output-fields="lastRunOutputFields"
        :last-run-error="lastRunError"
        :user-input-summary="lastRunInputSummary"
        :run-loading="rightPanelRunLoading"
        :allow-replay="!!baselineRunId && !examId && !hasFileUpload"
        :reused-count="reusedCount"
        :require-full-run="!isExperimentMode"
        @replay="runIncremental"
        :run-queued="currentRunStatus === 'QUEUED' || currentRunStatus === 'CLAIMED'"
        :can-run="rightPanelCanRun"
        :run-hint="rightPanelRunHint"
        :has-file-upload="hasFileUpload"
        :uploaded-file-name="uploadedFileName"
        :file-upload-loading="fileUploadLoading"
        :retrieval-context="isStandardMode ? lastRunRetrievalContext : undefined"
        :run-just-finished="isStandardMode ? runJustFinished : undefined"
        :stop-loading="stopLoading"
        :show-stop="true"
        :editable-params="isExperimentMode && !practice"
        @run="rightPanelRunHandler"
        @stop="stopRunClick()"
        @add-param="isExperimentMode && addInputParam()"
        @remove-param="isExperimentMode && removeInputParam($event)"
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
        :detail-trace="detailTrace"
        :task-name="currentTaskName"
        :workflow-mode="workflowMode"
        :resume-mode="!examId && isChatWorkflow ? effectiveMode : undefined"
        :resume-disabled="resumingChat || rightPanelRunLoading"
        @resume-conversation="resumeConversation"
        @trace-page-change="onTracePageChange"
        @open-run-detail="openRunDetail"
        @clear-detail-trace="clearDetailTrace"
      />
    </template>
  </WorkflowWorkbenchLayout>
</template>

<script setup lang="ts">
/**
 * 标准演练视图。画布相关 UI 与逻辑（布局、节点库、属性面板、执行条、运行记录、Start 输入同步等）与自由实验共用，
 * 由 WorkflowWorkbenchLayout 与 useWorkbenchStartNodeInputs 等统一实现；此处仅保留标准演练独有逻辑（含「校验本步」）。
 */
import { computed, onMounted, onUnmounted, ref, watch, inject, nextTick, provide } from 'vue'
import { experimentTrialKey } from './trial/experimentTrial'
import type { Ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Refresh, Check, ArrowDown, ArrowLeft, DocumentChecked } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import useAuth from '@/composables/useAuth'
import { createLabApi, type LabRunRequest } from '@/api/labApi'
import executionTraceApi from '@/api/executionTraceApi'
import taskApi from '@/api/taskApi'
import type { StandardTrainingView, StandardStep, StepValidationResult, StepValidationError, StudentWorkflow, StandardStepProtocol, Task } from '@/api/types'
import type { GuideStep } from '@/components/workflow/TaskGuidePanel.vue'
import { useTaskStore } from '@/stores/taskStore'
import { generateDiff, processGraphData, validateWorkflowGraph } from '@/utils/workflowSerializer'
import { useRunHistory, type InputParam } from '@/components/experiment-analysis/composables/useRunHistory'

import WorkflowWorkbenchLayout from '@/components/workflow/WorkflowWorkbenchLayout.vue'
import { providePracticeContext } from './composables/usePracticeContext'
import PracticeBench from '@/views/practice/PracticeBench.vue'
import ProblemStatement from '@/views/practice/ProblemStatement.vue'
import { problemRoute, solveRoute } from '@/views/practice/practice'
import { nodeGuide } from './nodeGuide'
import { provideVariableDrag } from './composables/useVariableDrag'
import { usePracticeDraft } from '@/views/practice/usePracticeDraft'
import type { PracticeSample, StartFrom } from '@/types/Practice'
import EvaluationSummary from '@/components/workflow/EvaluationSummary.vue'
import type { WorkbenchLayoutContext } from '@/components/workflow/WorkflowWorkbenchLayout.vue'
import PropertyPanel from '@/components/workflow/PropertyPanel.vue'
import RunInputAndResultPanel from '@/components/experiment-analysis/RunInputAndResultPanel.vue'
import WorkflowChatPanel from '@/components/experiment-analysis/WorkflowChatPanel.vue'
import TaskTestCasesPanel from '@/components/experiment-analysis/TaskTestCasesPanel.vue'
import { isRagStep, getRagChunks } from '@/components/experiment-analysis/shared/ragStep'
import { buildInputsFromParams, useWorkbenchStartNodeInputs } from '@/components/workflow/composables/useWorkbenchStartNodeInputs'
import RunHistoryDrawerContent from '@/components/experiment-analysis/RunHistoryDrawerContent.vue'
import { isChatWorkflow as isChatWorkflowUtil } from '@/utils/workflowChatUtils'
import { getLabelForPath } from '@/components/task-manage/config/protocol/configurableFields'
import { WORKFLOW_NODE_LABEL_MAP } from '@/utils/workflowNodeMeta'
import { useExecutionLogEntries, type LogEntry } from '@/components/experiment-analysis/composables/useExecutionLogEntries'
import { processWorkflowEvent, type WorkflowOutputField } from '@/utils/workflowEvents'
import {
  isWorkflowRunningError,
  useWorkflowRunPreflight
} from '@/components/workflow/composables/useWorkflowRun'
import { parseWorkflowStreamData } from '@/utils/workflowEvents'
import { useWorkflowRunAnimation } from '@/components/workflow/composables/useWorkflowRunAnimation'
import { useWorkflowChat } from '@/components/workflow/composables/useWorkflowChat'
import {
  evaluationStatusLabels, evaluationTagType, useEvaluationResult
} from '@/components/workflow/composables/useEvaluationResult'
import { deepClone, stableStringify } from '@/utils/workflowGraph'
import { workflowErrorToChinese } from '@/utils/workflowErrorI18n'

const props = withDefaults(defineProps<{ taskId?: string; examId?: string; mode?: 'standard' | 'experiment' }>(), { taskId: '', mode: 'standard' })
const labApi = createLabApi(props.examId ? { id: props.examId, taskId: props.taskId } : undefined)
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
const currentTask = computed<Task | null>(() => localTask.value ?? injectedTask?.value ?? null)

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
const evaluationTaskId = computed(() => isStandardMode.value && currentUserId.value ? taskId.value : '')
const {
  result: evaluationResult,
  loading: evaluationLoading,
  loadFailed: evaluationLoadFailed,
  refresh: refreshEvaluation
} = useEvaluationResult(evaluationTaskId, labApi.getStandardEvaluation)
const evaluationOpen = ref(false)
const showEvaluation = computed(() => evaluationResult.value !== null && evaluationResult.value.status !== 'DISABLED')

function openEvaluation() {
  evaluationOpen.value = true
  void refreshEvaluation()
}

watch(evaluationTaskId, () => { evaluationOpen.value = false })
const selectedNode = ref<any | null>(null)
const inspectorAnchor = ref<{ left: number; top: number; width: number; height: number } | null>(null)
const showGuide = ref(true)

/** 实验模式：学员工作流数据 */
const studentWorkflow = ref<StudentWorkflow | null>(null)
const experimentLoadError = ref('')
/** 实验模式：本地记录的已完成步骤 ID（不调校验接口，仅前端标记） */
const freeModeCompletedSteps = ref<string[]>([])
const experimentSaveLoading = ref(false)
const restoreLoading = ref(false)
const resetToTemplateLoading = ref(false)

/** 是否为聊天工作流（仅根据 workflowMode === 'chat'）；标准模式用 viewData，实验模式用 currentTask */
const isChatWorkflow = computed(() => isChatWorkflowUtil(isExperimentMode.value ? currentTask.value?.workflowMode : viewData.value?.workflowMode))

/** 运行记录用：当前任务名称 */
const currentTaskName = computed(() => isExperimentMode.value ? (currentTask.value?.name ?? '') : (viewData.value?.taskName ?? ''))

/** 运行记录用：当前 workflowMode */
const workflowMode = computed(() => isExperimentMode.value ? currentTask.value?.workflowMode : viewData.value?.workflowMode)
// 保存、交卷和两类运行传递完全相同的图。会话和附件只属于本次请求。
function currentWorkflow() {
  return { graph: generateDiff() }
}

// 同屏实验台：右侧 Insight Panel 常驻，不再使用弹窗/抽屉显隐

const saveLoading = ref(false)
const validateLoading = ref(false)
const completeLoading = ref(false)
const runLoading = ref(false)
const resetLoading = ref(false)
const currentRunId = ref<string | null>(null)
const currentRunStatus = ref('')
const baselineRunId = ref<string>()
const reusedCount = ref<number>()
let baselineTimer: ReturnType<typeof setTimeout> | undefined

function clearBaseline() {
  clearTimeout(baselineTimer)
  baselineRunId.value = undefined
  reusedCount.value = undefined
}

watch([currentUserId, effectiveTaskId, effectiveMode, () => props.examId], clearBaseline)
onUnmounted(clearBaseline)

function runIncremental() {
  const base = baselineRunId.value
  if (!base || isChatWorkflow.value || props.examId || hasFileUpload.value) return
  return isExperimentMode.value ? runWorkflow(base) : runStandard(base)
}
const runAbortController = ref<AbortController | null>(null)
const stopLoading = ref(false)
const {
  drawerVisible: runHistoryDrawerVisible,
  traceList, traceListLoading, traceTotal, tracePage, tracePageSize,
  detailTrace, detailTraceRef,
  selectedTraceForDetailRef,
  loadTraceList, onTracePageChange, openRunDetail, clearDetailTrace,
  nodeExecutionByNodeIdFromTrace, logEntriesFromTrace
} = useRunHistory(taskId, currentUserId)

	/** 仅声明用到的实例方法，避免 InstanceType<typeof WorkflowWorkbenchLayout> 导致堆栈深度过高 */
	const layoutRef = ref<{ focusNodeById?: (nodeId: string) => void; showRunPanel?: () => void } | null>(null)
	/** 运行刚结束，用于右侧回答区飞入高亮动效 */
	const runJustFinished = ref(false)
	const activeNodeId = ref<string | null>(null)
	const focusNodeId = ref<string | null>(null)

	const inputList = ref<InputParam[]>([])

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
const lastRunOutputFields = ref<WorkflowOutputField[]>([])
function resetRunOutput() {
  lastRunResultText.value = ''
  lastRunOutputFields.value = []
}
const lastRunInputSummary = ref('')
/** 本次运行失败时的错误信息（workflow_finished status 为 failed 时设置） */
const lastRunError = ref('')

/** 聊天工作流（两模式统一状态） */
const {
  chatMessages,
  chatInput,
  conversationId,
  parentMessageId,
  abortController: chatAbortController,
  pushUserMessage: _pushUserMessage,
  pushAssistantPlaceholder: _pushAssistantPlaceholder,
  clearChat: _clearChat
} = useWorkflowChat()

const { assertPreflightNotRunning } = useWorkflowRunPreflight({
  getUserId: () => currentUserId.value,
  onPreflightBlocked: (message) => appendLog(message, 'info')
})

/** 统一的 SSE 事件处理器（标准/实验统一） */
function handleSSEEvent(eventData: any) {
  if (eventData.event === 'run_receipt') {
    currentRunId.value = eventData.data.runId
    currentRunStatus.value = eventData.data.status
    // 将受理阶段与真实节点事件分开，排队不能显示为引擎已经执行。
    pushEntry({ type: 'step', step: { event: 'run_receipt', status: eventData.data.status } })
    return
  }
  if (eventData.event === 'error') {
    lastRunError.value = workflowErrorToChinese(eventData.message || eventData.data?.message || '执行失败')
  }
  processWorkflowEvent(eventData, {
    pushEntry,
    appendLog,
    onOutputFields: (fields) => { lastRunOutputFields.value = fields },
    onText: (text) => {
      lastRunResultText.value = text
      if (isChatWorkflow.value) {
        const last = chatMessages.value[chatMessages.value.length - 1]
        if (last?.role === 'assistant') last.content = text
      }
    },
    onChatTurn: (thread, parent) => {
      conversationId.value = thread
      parentMessageId.value = parent
    },
    onFinished: (status, error) => {
      clearActiveOnFinish()
      if (status === 'succeeded' && !isChatWorkflow.value && !props.examId && currentRunId.value) {
        clearBaseline()
        baselineRunId.value = currentRunId.value
        if (eventData.data?.base_run_id) reusedCount.value = Number(eventData.data.reused_nodes) || 0
        // 服务端保留 55 分钟选择窗口，提前关闭入口；后端仍须独立校验时效和所有权。
        baselineTimer = setTimeout(() => { baselineRunId.value = undefined }, 54 * 60 * 1000)
      }
      if (status === 'failed') lastRunError.value = workflowErrorToChinese(error || '执行失败')
      if (status === 'unknown') lastRunError.value = '运行结果待核对，请先查看运行记录，避免重复调用外部服务。'
      if (stopLoading.value) {
        if (status === 'stopped') ElMessage.success(eventData.data?.reason === 'queue_cancelled' ? '已取消排队' : '引擎已确认停止')
        else ElMessage.info('运行已结束，以实际运行结果为准')
        stopLoading.value = false
      }
    }
  })
}

/** ========== 实验模式专用变量 ========== */
const experimentRunLoading = ref(false)
// 对比本次运行提交的图。撤销到运行时的版本后，原有的结果仍然有效。
const practiceRunGraph = ref('')
const experimentInputList = ref<InputParam[]>([])
const bench = ref<InstanceType<typeof PracticeBench>>()
const practiceBusy = ref(false)
const practice = computed(() => isExperimentMode.value && !props.examId ? currentTask.value?.practice : null)
// 切换起点时工作台按 fullPath 重建。卸载时不能把旧图写入新起点的草稿。
const source: StartFrom = route.query.from === 'blank' ? 'blank' : 'starter'
const draft = usePracticeDraft(currentUserId, currentTask, source, () => {
  selectedNode.value = null
  clearBaseline()
  syncInputParams()
})
const { note: draftNote, ready: draftReady } = draft
const practiceSampleIndex = ref(Number(route.query.sample ?? 0))
const canFillSample = computed(() => draftReady.value && !experimentVersionOutdated.value && !experimentRunLoading.value)
providePracticeContext(computed(() => practice.value ? { student: true, datasetId: practice.value.datasetId } : null))
provideVariableDrag(computed(() => !!practice.value && draftReady.value && !practiceBusy.value && !experimentRunLoading.value))
// 仅从学生可见的起始图和样例推荐工具。切到自主搭建也保留这些提示。
const preferredTools = computed(() => {
  if (!practice.value) return []
  const names = new Set<string>()
  for (const sample of practice.value.samples) {
    const action = sample.action?.match(/^tools?:(.+)$/)
    action?.[1]?.split(',').forEach(name => names.add(name))
  }
  for (const { data } of processGraphData(currentTask.value?.templateGraph)?.nodes ?? []) {
    if (data.type === 'tool' && data.tool) names.add(data.tool)
    if (data.type === 'agent' && Array.isArray(data.tools)) {
      for (const name of data.tools) if (typeof name === 'string') names.add(name)
    }
  }
  return Array.from(names)
})
// 大图可以直接跳到容器内步骤，避免先找小节点再放大。
const locatable = computed(() => !draftReady.value ? [] : generateDiff().nodes
  .filter(n=>!['iteration-start','loop-start'].includes(n.data.type))
  .map(n=>({id:n.id, parentId:n.parentId, title:n.data.title || nodeGuide[n.data.type]?.[0] || n.data.type})))
function switchStart() {
  draft.flush()
  void router.push(solveRoute(taskId.value, source === 'blank' ? 'starter' : 'blank'))
}
async function locatePracticeNode(id: string) {
  await nextTick()
  if (!generateDiff().nodes?.some((n: any) => n.id === id)) {
    ElMessage.info('当前草稿中已没有这个节点，可在原提交中回放')
    return
  }
  layoutRef.value?.focusNodeById?.(id)
}

function fillPractice(sample: PracticeSample) {
  syncInputParams()
  experimentInputList.value.forEach(p => { p.value = sample.inputs[p.key] ?? '' })
  // 草稿加载、手动选样例和提交前的完整运行共用此入口，保证高亮与填入的样例一致。
  practiceSampleIndex.value = sample.index
  layoutRef.value?.showRunPanel?.()
}
async function runForPractice() {
  const sample = practice.value?.samples[0]
  if (!sample || experimentRunLoading.value || experimentVersionOutdated.value || !studentWorkflow.value?.id) return
  if (!(await assertPreflightNotRunning('experiment')) || experimentRunLoading.value) return
  fillPractice(sample)
  draft.flush()
  // 保留发起运行这一刻的图，等待 SSE 确认成功后提交同一版本。运行中的编辑仍属于下一版。
  const graph = deepClone(currentWorkflow())
  const previous = baselineRunId.value
  await executeWorkflowRun({ userId: currentUserId.value, taskId: taskId.value, graph, inputs: sample.inputs }, 'experiment', false)
  if (!baselineRunId.value || baselineRunId.value === previous || reusedCount.value != null) return
  return { runId: baselineRunId.value, graph }
}

/** ========== 右侧面板统一数据（两模式共用） ========== */
const rightPanelInputList = computed(() => isExperimentMode.value ? experimentInputList.value : inputList.value)
const rightPanelResultText = lastRunResultText
const rightPanelRunLoading = computed(() => isExperimentMode.value ? experimentRunLoading.value : runLoading.value)
const rightPanelCanRun = computed(() => isExperimentMode.value
  ? (!practiceBusy.value && !experimentVersionOutdated.value && !!studentWorkflow.value?.id && !!studentWorkflow.value?.graphData)
  : canRun.value)
// 只解释已有的运行条件，运行前仍由各模式的处理函数进行校验。
const rightPanelRunHint = computed(() => {
  if (rightPanelCanRun.value || rightPanelRunLoading.value) return ''
  if (isExperimentMode.value) {
    if (experimentVersionOutdated.value) return '重置为新模板后即可运行'
    return studentWorkflow.value?.id ? '请先保存工作流配置' : '请先加载工作流'
  }
  if (protocolOutdated.value) return '重置进度后即可使用新版步骤'
  return viewData.value?.protocol ? '完成全部演练步骤后即可运行' : '请先加载演练步骤'
})
const rightPanelRunHandler = computed(() => {
  if (isExperimentMode.value) return isChatWorkflow.value ? runChatWorkflow : runWorkflow
  return isChatWorkflow.value ? runStandardChat : runStandard
})
const resumingChat = ref(false)
let resumeEpoch = 0
watch([taskId, effectiveMode, runHistoryDrawerVisible], () => {
  // 切换课程或关闭抽屉时，迟到的请求不得替换当前对话。
  resumeEpoch++
  resumingChat.value = false
})

async function resumeConversation(id: string) {
  if (resumingChat.value || rightPanelRunLoading.value || props.examId || !isChatWorkflow.value) return
  const ticket = ++resumeEpoch
  resumingChat.value = true
  try {
    const snapshot = await labApi.resumeConversation(effectiveMode.value, taskId.value, id)
    if (ticket !== resumeEpoch || rightPanelRunLoading.value || !runHistoryDrawerVisible.value) return
    if (!snapshot?.parentMessageId || snapshot.conversationId !== id || !snapshot.messages?.length) {
      ElMessage.warning('本会话暂时不可继续，请新建对话')
      return
    }
    // 不从执行预览拼接提示词，不提交历史正文。保留输入框里尚未发出的草稿。
    const draft = chatInput.value
    _clearChat()
    chatInput.value = draft
    chatMessages.value = snapshot.messages.flatMap(pair => [
      { role: 'user' as const, content: pair.question },
      { role: 'assistant' as const, content: pair.answer }
    ])
    conversationId.value = snapshot.conversationId
    parentMessageId.value = snapshot.parentMessageId
    clearDetailTrace()
    runHistoryDrawerVisible.value = false
    layoutRef.value?.showRunPanel?.()
    if (snapshot.turn > snapshot.messages.length) ElMessage.info('已载入最近 ' + snapshot.messages.length + ' 轮问答')
  } catch (error: any) {
    if (ticket === resumeEpoch) ElMessage.warning(error?.message || '会话不可用，请新建对话')
  } finally {
    if (ticket === resumeEpoch) resumingChat.value = false
  }
}

const rightPanelChatInput = chatInput
const rightPanelChatMessages = chatMessages
const rightPanelStopHandler = () => stopRunClick()

function getRunFailureMessage(error: any, contextText: string): string {
  const status = error?.status || error?.response?.status
  const code = error?.code || error?.response?.data?.error?.code || error?.response?.data?.code
  const raw = String(error?.message || '')
  if (code === 'runtime_busy') {
    return '当前运行数量已达上限，请稍后重试'
  }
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

/** 四种运行组合共用状态与清理流程；聊天消息入列仍由聊天入口负责。 */
async function executeWorkflowRun(payload: LabRunRequest, mode: 'standard' | 'experiment', chat: boolean): Promise<void> {
  const loading = mode === 'standard' ? runLoading : experimentRunLoading
  if (practice.value) practiceRunGraph.value = stableStringify(payload.graph)
  // 结果只引用发起这次请求时的表单入参；之后编辑草稿不能改写旧输出的上下文。
  const formKeys = new Set(rightPanelInputList.value.map(field => field.key.trim()))
  const fields = Object.entries(payload.inputs ?? {}).filter(([key]) => formKeys.has(key))
  lastRunInputSummary.value = fields.map(([key, value]) => {
    const text = typeof value === 'string' ? value : JSON.stringify(value)
    return fields.length === 1 ? text : `${key}：${text}`
  }).join('\n')
  loading.value = true
  reusedCount.value = undefined
  currentRunId.value = null
  runAbortController.value = null
  detailTraceRef.value = null
  selectedTraceForDetailRef.value = null
  clearLogEntries()
  resetRunOutput()
  lastRunError.value = ''
  clearActiveOnFinish()
  focusNodeId.value = null
  appendLog(chat ? '开始对话...' : '开始执行工作流...', 'info')
  chatAbortController.value = chat ? new AbortController() : null
  try {
    await new Promise<void>((resolve, reject) => {
      const execute = chat ? labApi.executeChatStream : labApi.executeStream
      runAbortController.value = execute(payload, mode,
        (data: string) => parseWorkflowStreamData(data, handleSSEEvent),
        reject, resolve, chatAbortController.value?.signal) ?? null
    })
    await nextTick()
    if (chat) {
      const last = chatMessages.value[chatMessages.value.length - 1]
      if (last?.role === 'assistant' && !last.content.trim()) {
        last.content = lastRunError.value || lastRunResultText.value?.trim() || '(无回复内容)'
      }
    }
    appendLog(chat ? '对话响应已结束' : '运行响应已结束', 'info')
  } catch (error: any) {
    // 断开浏览器连接不等于引擎停止；真实停止仍由运行单终态确认。
    if (error?.name === 'AbortError' || /abort/i.test(error?.message || '')) {
      appendLog('连接已断开，可在运行记录中查看执行结果', 'info')
      return
    }
    const message = isWorkflowRunningError(error)
      ? '该学生已有正在运行的实验，请稍后重试'
      : getRunFailureMessage(error, chat ? '对话执行' : '工作流执行')
    if (isWorkflowRunningError(error)) ElMessage.warning(message)
    else ElMessage.error(message)
    appendLog(message, 'error')
    const last = chatMessages.value[chatMessages.value.length - 1]
    if (chat && last?.role === 'assistant' && !last.content.trim()) last.content = message
  } finally {
    loading.value = false
    currentRunId.value = null
    currentRunStatus.value = ''
    runAbortController.value = null
    chatAbortController.value = null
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

/** 回看历史记录时，状态、详情与事件必须来自同一条记录。新运行优先显示实时事件。 */
const displayedTrace = computed(() => {
  const running = isExperimentMode.value ? experimentRunLoading.value : runLoading.value
  return running ? null : detailTrace.value
})
const effectiveLogEntries = computed<LogEntry[]>(() =>
  displayedTrace.value ? logEntriesFromTrace.value : logEntries.value
)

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
      // 先恢复学生所选起点的草稿。提前展示通用进度会短暂出现另一张图，还可能丢失刚做的修改。
      hasContent: !!currentTask.value && (!practice.value || draftReady.value || experimentVersionOutdated.value),
      isStandardMode: false,
      headerTitle: currentTask.value?.name || '自由实验',
      headerTagLabel: practice.value?.settings.code || '自由实验',
      practice: !!practice.value,
      practiceGraphChanged: !!practice.value && !!practiceRunGraph.value && !experimentRunLoading.value &&
        !displayedTrace.value && stableStringify(currentWorkflow()) !== practiceRunGraph.value,
      preferredTools: preferredTools.value,
      headerTagType: 'info' as const,
      canvasReadOnly: experimentVersionOutdated.value,
      canvasStepPolicy: undefined,
      canvasCurrentStep: undefined,
      nodeExecutionByNodeId: nodeExecutionByNodeId.value,
      focusNodeId: experimentFocusNodeId.value,
      highlightNodeIds: [],
      highlightEdgeIds: highlightEdgeIdsWhenConfigOpen.value,
      workflowMode: currentTask.value?.workflowMode ?? undefined,
      stepAllowedNodeTypes: undefined,
      guideSteps: taskStepsValue,
      guideAllowComplete: !experimentVersionOutdated.value,
      guideShowReset: true,
      showGuide,
      selectedNode: selectedNode.value,
      inspectorAnchor: inspectorAnchor.value,
      setInspectorAnchor: (rect: { left: number; top: number; width: number; height: number } | null) => { inspectorAnchor.value = rect },
      effectiveLogEntries: effectiveLogEntries.value,
      activeNodeId: experimentActiveNodeId.value,
      pausedAtNodeId: null,
      trace: displayedTrace.value,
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
    } as unknown as WorkbenchLayoutContext
  }

  // ========== 标准模式上下文 ==========
  return {
    hasContent: !!viewData.value,
    isStandardMode: true,
    headerTitle: viewData.value?.taskName || '标准演练',
    headerTagLabel: '标准演练',
    headerTagType: 'primary' as const,
    canvasReadOnly: protocolOutdated.value || isAllStepsCompleted.value,
    canvasStepPolicy: effectiveStepPolicy.value,
    canvasCurrentStep: currentStep.value,
    nodeExecutionByNodeId: nodeExecutionByNodeId.value,
    focusNodeId: focusNodeId.value,
    highlightNodeIds: [],
    highlightEdgeIds: highlightEdgeIdsWhenConfigOpen.value,
    workflowMode: viewData.value?.workflowMode ?? undefined,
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
    trace: displayedTrace.value,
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
  } as unknown as WorkbenchLayoutContext
})

/** 画布共用：Start 节点文件变量与输入同步（与 WorkflowWorkbenchLayout 两模式共用一致） */
const {
  startNodeHasFileVariable,
  startNodeFileVariable,
  buildInputListFromStartNode,
  buildInputParamsFromStartNode
} = useWorkbenchStartNodeInputs()

const hasFileUpload = computed(() => startNodeHasFileVariable.value)

const uploadedFileId = ref<string | null>(null)
const uploadedFileName = ref('')
const fileUploadLoading = ref(false)
let uploadGeneration = 0

const doUploadFile = async (file: File) => {
  const uploadTaskId = isStandardMode.value ? taskId.value : effectiveTaskId.value
  if (!file || !currentUserId.value || !uploadTaskId || fileUploadLoading.value) return
  const generation = ++uploadGeneration
  try {
    fileUploadLoading.value = true
    const mode = isStandardMode.value ? 'standard' : 'experiment'
    const res = await labApi.uploadFile(currentUserId.value, uploadTaskId, file, mode)
    if (generation !== uploadGeneration) return
    if (!res?.id) throw new Error('上传未返回文件 ID')
    uploadedFileId.value = res.id
    uploadedFileName.value = file.name
  } catch (e: any) {
    if (generation === uploadGeneration) ElMessage.error(e?.message || '上传失败')
  } finally {
    if (generation === uploadGeneration) fileUploadLoading.value = false
  }
}

const clearUploadedFile = () => {
  uploadGeneration++
  fileUploadLoading.value = false
  uploadedFileId.value = null
  uploadedFileName.value = ''
}

watch([effectiveTaskId, currentUserId, effectiveMode, () => startNodeFileVariable.value?.name], clearUploadedFile)

function attachmentReady() {
  if (fileUploadLoading.value) {
    ElMessage.warning('请等待附件上传完成')
    return false
  }
  if (startNodeFileVariable.value?.required && !uploadedFileId.value) {
    ElMessage.warning('请先上传附件')
    return false
  }
  return true
}

function addUploadedFile(inputs: Record<string, unknown>) {
  const variable = startNodeFileVariable.value
  if (!variable || !uploadedFileId.value) return
  inputs[variable.name] = { attachmentId: uploadedFileId.value }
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
  if (!protocol || !state || protocolOutdated.value) return null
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
    if (!protocolOutdated.value && i < idx) status = 'done'
    else if (!protocolOutdated.value && i === idx) status = 'active'
    const targetNodeId = s.validators?.find(v => v.type === 'NODE_EXISTS')?.nodeId ?? s.policy?.targetNodeId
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

// 后端返回按协议内容计算的版本；步骤数量相同也可能是另一套教学要求。
const experimentVersionOutdated = computed(() => !!studentWorkflow.value && !!currentTask.value &&
  (studentWorkflow.value.taskVersionId ?? null) !== (currentTask.value.publishedVersionId ?? null))

watch([practice, studentWorkflow, currentUserId, experimentVersionOutdated], async () => {
  if (!practice.value || !studentWorkflow.value?.id || !currentUserId.value || experimentVersionOutdated.value || draftReady.value) return
  await nextTick()
  if (currentTask.value?.id !== taskId.value || !practice.value || experimentVersionOutdated.value) return
  await draft.initialize()
  if (!draftReady.value || !practice.value) return
  await nextTick()
  const sample = practice.value.samples.find(s => String(s.index) === route.query.sample) || practice.value.samples[0]
  if (sample) fillPractice(sample)
  if (typeof route.query.focus === 'string') await locatePracticeNode(route.query.focus)
}, { flush: 'post' })

// 只有独立的自由实验向检索节点提供调试上下文，公开测试、标准演练和教师画布不提供。
provide(experimentTrialKey, computed(() => {
  const versionId = studentWorkflow.value?.taskVersionId
  if (!isExperimentMode.value || props.examId || !versionId || !effectiveTaskId.value || experimentVersionOutdated.value) return null
  return { taskId: effectiveTaskId.value, versionId }
}))

const protocolOutdated = computed(() => !!viewData.value?.state &&
  viewData.value.state.protocolVersion !== viewData.value.protocol?.version)

const canRun = computed(() => {
  const protocol = viewData.value?.protocol
  const state = viewData.value?.state
  if (!protocol || !state || protocolOutdated.value) return false
  const total = protocol.steps?.length || 0
  if (total === 0) return true
  return (state.currentStepIndex || 0) >= total &&
    protocol.steps.every(step => state.completedSteps?.includes(step.stepId))
})

/** 实训任务状态文案（未开始/进行中/已提交） */
const taskStatusLabel = computed(() => {
  if (protocolOutdated.value) return '步骤已更新'
  const s = viewData.value?.state?.status ?? ''
  if (s === 'NOT_STARTED') return '未开始'
  if (s === 'IN_PROGRESS') return '进行中'
  if (s === 'SUBMITTED') return '已提交'
  return s || '未开始'
})

const taskStatusTagType = computed(() => {
  if (protocolOutdated.value) return 'warning'
  const s = viewData.value?.state?.status ?? ''
  if (s === 'SUBMITTED') return 'success'
  if (s === 'IN_PROGRESS') return 'primary'
  return 'info'
})

/** 可提交：进行中且步骤已完成 */
const canSubmit = computed(() => {
  return viewData.value?.state?.status === 'IN_PROGRESS' && canRun.value && reusedCount.value == null
})

const submitLoading = ref(false)
const handleSubmitTask = async () => {
  if (!currentUserId.value || !taskId.value || !canSubmit.value || submitLoading.value) return
  submitLoading.value = true
  try {
    const submissionGraph = currentWorkflow()
    await labApi.submitTask(taskId.value, 'standard', submissionGraph)
    await loadView()
    void refreshEvaluation()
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
    if (v.nodeId && !nodeIdsOnCanvas.has(v.nodeId)) types.add(v.nodeType)
  }
  return Array.from(types)
})

// 从本步 validators 推导「允许的操作」，与验证策略一一对应，用于每步只限制这些操作
const stepDerivedFromValidators = computed(() => {
  const step = currentStep.value
  if (!step?.validators?.length) {
    return {
      allowedAddNodeTypes: [] as string[],
      allowedConnect: [] as Array<{ sourceNodeId: string; targetNodeId: string; sourceHandle?: string }>,
      allowEditNodeIds: [] as string[],
      editableFieldsByNodeId: {} as Record<string, string[]>
    }
  }
  const allowedAddNodeTypes = new Set<string>()
  const allowedConnect: Array<{ sourceNodeId: string; targetNodeId: string; sourceHandle?: string }> = []
  const editableFieldsByNodeId: Record<string, string[]> = {}
  for (const v of step.validators) {
    if (v.type === 'NODE_EXISTS' && v.nodeType) allowedAddNodeTypes.add(v.nodeType)
    if (v.type === 'EDGE_EXISTS') {
      const { sourceNodeId, targetNodeId, sourceHandle } = v
      if (sourceNodeId && targetNodeId) allowedConnect.push({ sourceNodeId, targetNodeId, sourceHandle })
    }
    const fieldPath = v.fieldPath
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
    
  // 重置进度后，旧会话中的消息与当前图不再匹配。
    _clearChat()
    clearBaseline()
    resetRunOutput()
    lastRunInputSummary.value = ''
    lastRunError.value = ''
    clearLogEntries()
    
    // 重新加载页面数据
    await loadView()
    evaluationOpen.value = false
    void refreshEvaluation()
  } catch (e: any) {
    if (e !== 'cancel') {
      console.error('Reset failed', e)
      ElMessage.error('重置失败: ' + (e.message || '未知错误'))
    }
  } finally {
    resetLoading.value = false
  }
}

const loadView = async () => {
  if (!currentUserId.value) return
  viewData.value = await labApi.getView(currentUserId.value, taskId.value)

  const baseGraph = viewData.value?.state?.graphData || viewData.value?.taskGraphData
  const graphObj = processGraphData(baseGraph)
  const fromStartNode = buildInputListFromStartNode(graphObj, new Map(), isChatWorkflow.value)
  if (fromStartNode.length > 0) {
    inputList.value = fromStartNode
  }

  taskStore.setTaskData(graphObj, undefined, [])
  taskStore.setStepPolicy(effectiveStepPolicy.value || null, stepDerivedFromValidators.value)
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
    const graphData = currentWorkflow()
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

const runStandard = async (baseRunId?: string) => {
  if (!currentUserId.value || runLoading.value) return
  if (!canRun.value) {
    ElMessage.warning('请先完成所有步骤')
    return
  }
  if (!attachmentReady() || !(await assertPreflightNotRunning()) || runLoading.value) return

  const inputs = buildInputsFromParams(inputList.value)
  addUploadedFile(inputs)
  const runtimeGraph = currentWorkflow()

  await executeWorkflowRun(
    { userId: currentUserId.value, taskId: taskId.value, inputs, graph: runtimeGraph, baseRunId }, 'standard', false)
}

/** 聊天工作流：发送消息并流式接收回复（使用同一运行生命周期，保留 query 和会话标识） */
const runStandardChat = async () => {
  if (!currentUserId.value || !canRun.value || runLoading.value) return
  const query = chatInput.value?.trim() || ''
  if (!query) return
  if (!attachmentReady() || !(await assertPreflightNotRunning()) || runLoading.value) return
  chatMessages.value.push({ role: 'user', content: query })
  chatMessages.value.push({ role: 'assistant', content: '' })
  chatInput.value = ''
  const inputs = buildInputsFromParams(inputList.value)
  addUploadedFile(inputs)
  const runtimeGraph = currentWorkflow()
  const payload: import('@/api/labApi').LabRunRequest = {
    userId: currentUserId.value,
    taskId: taskId.value,
    inputs,
    graph: runtimeGraph,
    query,
    conversation_id: conversationId.value ?? undefined,
    parent_message_id: parentMessageId.value ?? undefined
  }
  await executeWorkflowRun(payload, 'standard', true)
}

const stopRunClick = async () => {
  if (stopLoading.value) return
  if (!currentRunId.value) {
    ElMessage.info('正在等待运行受理，请稍后停止')
    return
  }
  const runId = currentRunId.value
  const mode = isExperimentMode.value ? 'experiment' : 'standard'
  try {
    stopLoading.value = true
    let receipt = await labApi.stopRun(runId, mode)
    if (receipt.status === 'STOPPED' && !receipt.stopCommandAccepted) {
      ElMessage.success(['QUEUED', 'CLAIMED'].includes(currentRunStatus.value) ? '已取消排队' : '运行已停止')
      return
    }
    ElMessage.info('已记录停止请求，正在等待引擎确认')
    // 保持 SSE 打开以收集真实终态；轮询作为终态通知丢失时的查询途径。
    const deadline = Date.now() + 15000
    while (stopLoading.value && currentRunId.value === runId && Date.now() < deadline) {
      if (['STOPPED', 'SUCCEEDED', 'FAILED'].includes(receipt.status)) {
        if (receipt.status === 'STOPPED') ElMessage.success('引擎已确认停止')
        else ElMessage.info('运行已结束，以实际运行结果为准')
        return
      }
      await new Promise((resolve) => setTimeout(resolve, 500))
      receipt = await labApi.getRun(runId, mode)
    }
    if (stopLoading.value && currentRunId.value === runId) {
      ElMessage.warning('尚未确认停止，请稍后查询运行结果')
    }
  } catch (e: any) {
    ElMessage.error(e?.message || '停止失败')
  } finally {
    stopLoading.value = false
  }
}

/** ========== 实验模式（Experiment Mode）函数 ========== */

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
  experimentLoadError.value = ''
  clearLogEntries()
  experimentInputList.value = []
  studentWorkflow.value = null
  selectedNode.value = null
  freeModeCompletedSteps.value = []
  chatMessages.value = []
  conversationId.value = null
  parentMessageId.value = null
  chatInput.value = ''
  taskStore.clearChanges()
  taskStore.setStepPolicy(null)

  try {
    if (!injectedTask) {
      const task = await taskApi.getTaskById(id, props.examId)
      localTask.value = task
    } else {
      localTask.value = null
    }
    await fetchStudentWorkflow()
    if (practice.value && (!studentWorkflow.value || !currentTask.value?.publishedVersionId)) {
      experimentLoadError.value = '未能读取本题进度，请检查网络后重新加载。已保存的草稿仍会保留。'
      return
    }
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
    experimentLoadError.value = '未能读取题目，请检查网络和访问权限后重试。'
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
    taskStore.setTaskData(graphObj ? deepClone(graphObj) : { nodes: [], edges: [] }, undefined, [])
    taskStore.setStepPolicy(null)
    syncInputParams()
  } catch (error) {
    console.error('获取学员工作流失败', error)
    if (currentTask.value) {
      const graphObj = processGraphData(currentTask.value.templateGraph)
      taskStore.setTaskData(graphObj ? deepClone(graphObj) : { nodes: [], edges: [] }, undefined, [])
      taskStore.setStepPolicy(null)
      syncInputParams()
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
    // 重置必须走后端原子更新，保存图不能代替版本与步骤的重新绑定。
    await labApi.resetState(currentUserId.value, effectiveTaskId.value, 'experiment')
    localTask.value = await taskApi.getTaskById(effectiveTaskId.value)
    await fetchStudentWorkflow()
    syncInputParams()
    _clearChat()
    clearBaseline()
    resetRunOutput()
    lastRunError.value = ''
    clearLogEntries()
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
  if (experimentVersionOutdated.value) {
    ElMessage.warning('任务已更新，请先重置为模板')
    return
  }
  if (!studentWorkflow.value) return
  experimentSaveLoading.value = true
  try {
    const graphDiff = generateDiff()
    if (!validateWorkflowGraph(graphDiff)) {
      ElMessage.warning('图结构校验未完全通过，请检查节点 id、类型与位置后重试')
      return
    }
    const finalData = { graph: graphDiff }
    studentWorkflow.value.graphData = finalData
    const res = await labApi.saveWorkflow({ userId: currentUserId.value, taskId: effectiveTaskId.value, graphData: studentWorkflow.value.graphData }, 'experiment') as any
    if (res) {
      studentWorkflow.value = res
      const graphObj = processGraphData(res.graphData)
      taskStore.setTaskData(graphObj ? deepClone(graphObj) : { nodes: [], edges: [] }, undefined, [])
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
const runWorkflow = async (baseRunId?: string) => {
  if (experimentVersionOutdated.value) {
    ElMessage.warning('任务已更新，请先重置为模板')
    return
  }
  if (experimentRunLoading.value) return
  if (!studentWorkflow.value?.id || !studentWorkflow.value?.graphData) {
    ElMessage.warning(studentWorkflow.value?.id ? '请先保存配置' : '工作流未初始化')
    return
  }
  if (!attachmentReady() || !(await assertPreflightNotRunning('experiment')) || experimentRunLoading.value) return
  const inputs = buildInputsFromParams(experimentInputList.value)
  addUploadedFile(inputs)
  const req: LabRunRequest = {
    inputs,
    baseRunId,
    userId: currentUserId.value,
    taskId: effectiveTaskId.value,
    graph: currentWorkflow()
  }
  await executeWorkflowRun(req, 'experiment', false)
}

/** 实验模式：聊天工作流执行 */
const runChatWorkflow = async () => {
  if (experimentVersionOutdated.value) {
    ElMessage.warning('任务已更新，请先重置为模板')
    return
  }
  if (experimentRunLoading.value) return
  if (!studentWorkflow.value?.id) {
    ElMessage.warning('工作流未初始化')
    return
  }
  if (!studentWorkflow.value?.graphData) {
    ElMessage.warning('请先保存配置')
    return
  }
  if (!attachmentReady() || !(await assertPreflightNotRunning('experiment')) || experimentRunLoading.value) return
  const query = chatInput.value?.trim() || ''
  if (!query) {
    ElMessage.warning('请输入消息')
    return
  }
  chatMessages.value.push({ role: 'user', content: query })
  chatMessages.value.push({ role: 'assistant', content: '' })
  chatInput.value = ''
  const graphPayload = currentWorkflow()
  const inputs = buildInputsFromParams(experimentInputList.value)
  addUploadedFile(inputs)
  const req: LabRunRequest = {
    userId: currentUserId.value,
    taskId: effectiveTaskId.value,
    graph: graphPayload,
    query,
    inputs,
    conversation_id: conversationId.value ?? undefined,
    parent_message_id: parentMessageId.value ?? undefined
  }
  await executeWorkflowRun(req, 'experiment', true)
}

/** 实验模式：步骤完成（保存到数据库） */
const experimentHandleStepComplete = () => {
  void completeStep('experiment')
}

/** 两个实验重置入口共用确认、版本刷新和会话清理。 */
const experimentHandleStepsReset = () => {
  void handleResetToTemplate()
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
.draft-state { color:var(--student-muted); font-size:12px; white-space:nowrap; }
.practice-submit { --el-button-text-color:var(--practice-on-solid); --el-button-hover-text-color:var(--practice-on-solid);
  --el-button-bg-color:var(--practice-accent); --el-button-border-color:var(--practice-accent);
  --el-button-hover-bg-color:var(--practice-deep); --el-button-hover-border-color:var(--practice-deep); }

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
