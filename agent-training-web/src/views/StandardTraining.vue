<template>
  <WorkflowWorkbenchLayout ref="layoutRef" v-if="taskId" :workbench="workbenchContext">
    <template #debug-dialog-body>
      <p class="debug-dialog-hint">不选断点则执行完<strong>第一个节点</strong>后自动暂停，可用「只运行下一个节点」单步执行；也可勾选节点作为断点，执行到该节点后暂停。</p>
      <div class="debug-breakpoint-list">
        <el-checkbox
          v-for="n in graphNodeIdsForDebug"
          :key="n.id"
          :model-value="debugRun.breakpoints.value.includes(n.id)"
          class="debug-node-cb"
          @update:model-value="(v: boolean) => debugRun.setBreakpoint(n.id, v)"
        >
          {{ n.id }} <span v-if="n.title" class="debug-node-title">{{ n.title }}</span>
        </el-checkbox>
        <p v-if="graphNodeIdsForDebug.length === 0" class="text-secondary">当前图中无节点，请先完成步骤并保存。</p>
      </div>
    </template>
    <template #header-actions>
      <span class="pool-load-badge" :class="poolLoadBadgeClass">
        <i class="pool-load-dot"></i>
        <span>{{ poolLoadLabel }}</span>
      </span>
      <el-tag v-if="viewData?.state?.status" :type="taskStatusTagType" effect="plain" class="header-status-tag">{{ taskStatusLabel }}</el-tag>
      <el-button type="default" plain :disabled="!viewData" @click="runHistoryDrawerVisible = true">运行记录</el-button>
      <el-button type="success" plain @click="goToFreeMode">进入自由实验</el-button>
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
    <template #guide-all-completed-extra>
      <el-button type="primary" size="small" class="guide-go-free-btn" @click="goToFreeMode">
        进入自由实验
      </el-button>
    </template>
    <template #toolbar>
      <el-button-group>
        <el-button @click="handleReset" type="danger" plain :loading="resetLoading">重置进度</el-button>
        <el-button @click="saveGraph" :loading="saveLoading">保存进度</el-button>
        <el-button @click="validateStep" :loading="validateLoading" :disabled="isAllStepsCompleted">校验本步</el-button>
        <el-button type="primary" @click="completeStep" :loading="completeLoading" :disabled="isAllStepsCompleted">完成本步</el-button>
        <el-button type="success" :loading="submitLoading" :disabled="!canSubmit" @click="handleSubmitTask">提交任务</el-button>
      </el-button-group>
    </template>
    <template #property-panel="{ node, difyAppMode }">
      <PropertyPanel
        :node="node"
        :task-id="taskId"
        :dify-app-mode="difyAppMode"
        :conversation-variables="conversationVariablesList"
        :step-allow-edit-node-ids="isAllStepsCompleted ? [] : stepDerivedFromValidators.allowEditNodeIds"
        :step-editable-fields-by-node-id="isAllStepsCompleted ? {} : stepDerivedFromValidators.editableFieldsByNodeId"
        :hide-debug-tab="true"
      />
    </template>
    <template #right-panel>
      <!-- 聊天工作流：使用公共聊天区组件 -->
      <WorkflowChatPanel
        v-if="isChatWorkflow"
        v-model="chatInput"
        :messages="chatMessages"
        :loading="runLoadingEffective"
        speech-enabled
        :audio-playing-index="chatSpeechAudioPlayingIndex"
        :stt-loading="chatSttLoading"
        @send="runStandardChat"
        @stop="stopChatGeneration"
        @play-audio="handleChatPlayAudio"
        @stop-audio="handleChatStopAudio"
        @voice-input="handleChatVoiceInput"
      />
      <template v-else>
        <div class="run-panel-compare-bar">
          <span>对比实验</span>
          <el-switch v-model="compareMode" @change="onCompareModeChange" />
        </div>
        <RunInputAndResultPanel
              v-if="!compareMode"
              :input-list="inputList"
              :last-run-result-text="lastRunResultText"
              :last-run-error="lastRunError"
              :run-loading="runLoadingEffective"
              :stop-loading="stopLoading"
              :can-run="canRun"
              :show-debug="false"
              :debug-run-loading="debugRun.runLoading.value"
              :has-file-upload="hasFileUpload"
              :uploaded-file-name="uploadedFileName"
              :file-upload-loading="fileUploadLoading"
              :last-workflow-run-id="lastWorkflowRunId"
              :run-just-finished="runJustFinished"
              :retrieval-context="lastRunRetrievalContext"
              @run="runStandard"
              @stop="stopRunClick"
              @show-run-result="showRunResultByRunId"
              @open-breakpoints="debugRun.openDialog()"
              @debug-run="debugRun.startDebugRun()"
              @file-upload="doUploadFile"
              @file-clear="clearUploadedFile"
      />
      <div v-else class="compare-run-box">
              <div class="compare-inputs">
                <div class="compare-input-col">
                  <h4 class="compare-input-title">输入 A</h4>
                  <div v-for="(p, i) in inputList" :key="'a-' + i" class="param-row">
                    <el-input v-model="p.key" placeholder="Key" class="param-key" disabled />
                    <span class="separator">:</span>
                    <el-input v-model="p.value" placeholder="Value" class="param-value" clearable />
                  </div>
                </div>
                <div class="compare-input-col">
                  <h4 class="compare-input-title">输入 B</h4>
                  <div v-for="(p, i) in inputListB" :key="'b-' + i" class="param-row">
                    <el-input v-model="p.key" placeholder="Key" class="param-key" disabled />
                    <span class="separator">:</span>
                    <el-input v-model="p.value" placeholder="Value" class="param-value" clearable />
                  </div>
                </div>
              </div>
              <div class="compare-actions">
                <el-button type="primary" :disabled="!canRun" :loading="runLoadingEffective" @click="runShadow">运行对比</el-button>
              </div>
              <div v-if="compareMode && (runLoading || shadowResult)" class="compare-result panel-section result-section">
                <h4 class="section-title">回答</h4>
                <div class="compare-result-cols">
                  <div class="compare-result-col">
                    <div class="compare-result-label">分支 A</div>
                    <div v-if="shadowResult && (shadowHasDisplayableA || shadowThinkPartsA.length)" class="result-content markdown-body">
                      <ResultWithThinkSection
                        :result-html="shadowResultHtmlA"
                        :think-parts="shadowThinkPartsA"
                        :loading="false"
                        think-hint="点击展开 · 理解模型推理逻辑"
                      >
                        <template #before-result>
                          <div v-if="shadowDisplayUserInputA || shadowRetrievalContextA" class="result-context-blocks">
                            <div v-if="shadowDisplayUserInputA" class="result-context-block result-context-block--user">
                              <span class="result-context-block__label"><i class="result-context-block__dot result-context-block__dot--user"></i> 用户输入</span>
                              <div class="result-context-block__content">{{ shadowDisplayUserInputA }}</div>
                            </div>
                            <div v-if="shadowRetrievalContextA" class="result-context-block result-context-block--knowledge">
                              <span class="result-context-block__label"><i class="result-context-block__dot result-context-block__dot--knowledge"></i> 检索到的知识</span>
                              <div class="result-context-block__content">{{ shadowRetrievalContextA }}</div>
                            </div>
                          </div>
                        </template>
                      </ResultWithThinkSection>
                    </div>
                    <div v-else-if="shadowResult" class="result-content markdown-body">{{ shadowOutputText(shadowResult.branchA) }}</div>
                    <div v-else class="result-placeholder">执行完成后将在此展示结果</div>
                  </div>
                  <div class="compare-result-col">
                    <div class="compare-result-label">分支 B</div>
                    <div v-if="shadowResult && (shadowHasDisplayableB || shadowThinkPartsB.length)" class="result-content markdown-body">
                      <ResultWithThinkSection
                        :result-html="shadowResultHtmlB"
                        :think-parts="shadowThinkPartsB"
                        :loading="false"
                        think-hint="点击展开 · 理解模型推理逻辑"
                      >
                        <template #before-result>
                          <div v-if="shadowDisplayUserInputB || shadowRetrievalContextB" class="result-context-blocks">
                            <div v-if="shadowDisplayUserInputB" class="result-context-block result-context-block--user">
                              <span class="result-context-block__label"><i class="result-context-block__dot result-context-block__dot--user"></i> 用户输入</span>
                              <div class="result-context-block__content">{{ shadowDisplayUserInputB }}</div>
                            </div>
                            <div v-if="shadowRetrievalContextB" class="result-context-block result-context-block--knowledge">
                              <span class="result-context-block__label"><i class="result-context-block__dot result-context-block__dot--knowledge"></i> 检索到的知识</span>
                              <div class="result-context-block__content">{{ shadowRetrievalContextB }}</div>
                            </div>
                          </div>
                        </template>
                      </ResultWithThinkSection>
                    </div>
                    <div v-else-if="shadowResult" class="result-content markdown-body">{{ shadowOutputText(shadowResult.branchB) }}</div>
                    <div v-else class="result-placeholder">执行完成后将在此展示结果</div>
                  </div>
                </div>
              </div>
            </div>
      </template>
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
        :feedback-loading="feedbackLoading"
        :dify-app-mode="viewData?.difyAppMode"
        @trace-page-change="onTracePageChange"
        @toggle-compare="toggleTraceForCompare"
        @open-run-detail="openRunDetail"
        @fill-inputs-from-trace="fillInputsFromTraceAndCloseDrawer"
        @set-feedback="onSetFeedback"
      />
    </template>
    <template #dialogs>
      <el-dialog v-model="rollbackDialogVisible" title="回溯到此节点并重新执行" width="520px" append-to-body>
        <div v-if="rollbackSnapshot" class="rollback-panel">
          <p class="rollback-hint">将使用该节点完成时的快照数据作为输入，可修改后重新执行工作流。</p>
          <el-form label-position="top" class="rollback-form">
            <el-form-item v-for="(val, key) in rollbackInputs" :key="key" :label="key">
              <el-input v-if="typeof val === 'string'" v-model="rollbackInputs[key]" type="textarea" :rows="2" />
              <el-input v-else v-model="rollbackInputs[key]" placeholder="JSON 或文本" />
            </el-form-item>
            <p v-if="Object.keys(rollbackInputs).length === 0" class="text-secondary">该节点快照无 inputs 或需从 outputs 查看。</p>
          </el-form>
        </div>
        <template #footer>
          <el-button @click="rollbackDialogVisible = false">取消</el-button>
          <el-button type="primary" :loading="runLoadingEffective" :disabled="!rollbackSnapshot" @click="confirmRollback">重新执行</el-button>
        </template>
      </el-dialog>
    </template>
  </WorkflowWorkbenchLayout>
</template>

<script setup lang="ts">
/**
 * 标准演练视图。画布相关 UI 与逻辑（布局、节点库、属性面板、执行条、运行记录、Start 输入同步等）与自由实验共用，
 * 由 WorkflowWorkbenchLayout 与 useWorkbenchStartNodeInputs 等统一实现；此处仅保留标准演练独有逻辑（含「校验本步」）。
 */
import { computed, onMounted, onUnmounted, ref, watch, inject } from 'vue'
import type { Ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import useAuth from '@/composables/useAuth'
import standardTrainingApi from '@/api/standardTrainingApi'
import executionTraceApi from '@/api/executionTraceApi'
import type { ExecutionTrace } from '@/api/types'
import type { StandardTrainingView, StandardStep, StepValidationResult, StepValidationError } from '@/api/types'
import type { GuideStep } from '@/components/workflow/TaskGuidePanel.vue'
import { useTaskStore } from '@/stores/taskStore'
import { generateDiff, processGraphData } from '@/utils/workflowSerializer'
import { useStandardTrainingTraceHistory } from '@/composables/useStandardTrainingTraceHistory'

import WorkflowWorkbenchLayout from '@/components/workflow/WorkflowWorkbenchLayout.vue'
import type { WorkbenchLayoutContext } from '@/components/workflow/WorkflowWorkbenchLayout.vue'
import PropertyPanel from '@/components/workflow/PropertyPanel.vue'
import RunInputAndResultPanel from '@/components/experiment-analysis/RunInputAndResultPanel.vue'
import WorkflowChatPanel from '@/components/experiment-analysis/WorkflowChatPanel.vue'
import TaskTestCasesPanel from '@/components/experiment-analysis/TaskTestCasesPanel.vue'
import ResultWithThinkSection from '@/components/experiment-analysis/ResultWithThinkSection.vue'
import { isRagStep, getRagChunks } from '@/composables/useRagStep'
import { useWorkbenchStartNodeInputs } from '@/composables/useWorkbenchStartNodeInputs'
import { useConversationVariables } from '@/composables/useConversationVariables'
import RunHistoryDrawerContent from '@/components/experiment-analysis/RunHistoryDrawerContent.vue'
import { isChatWorkflow as isChatWorkflowUtil } from '@/utils/workflowChatUtils'
import { getLabelForPath } from '@/components/task-manage/config/protocol/configurableFields'
import { WORKFLOW_NODE_LABEL_MAP } from '@/utils/workflowNodeMeta'
import { renderMarkdown } from '@/utils/markdown'
import { extractAllThinkBlocks, getDisplayableResultText } from '@/utils/traceOutput'
import { useExecutionLogEntries, type LogEntry } from '@/composables/useExecutionLogEntries'
import { useStandardDebugRun } from '@/composables/useStandardDebugRun'
import { processDifySSEEvent, processDifySSEEventForBranch } from '@/utils/difySSE'
import { randomUUID } from '@/utils/uuid'
import labSpeechApi from '@/api/labSpeechApi'
import workflowPoolApi from '@/api/workflowPoolApi'
import { base64ChunksToAudioBlob, playAudioBlob } from '@/composables/useSpeech'

const props = withDefaults(defineProps<{ taskId?: string }>(), { taskId: '' })
const route = useRoute()
const router = useRouter()
const { user } = useAuth()
const taskStore = useTaskStore()

/** 支持由 WorkflowWorkbench 传入 taskId，否则用路由参数 */
const taskId = computed(() => (props.taskId || route.params.taskId || '') as string)
const currentUserId = computed(() => user.value?.id || '')

/** 进入同一任务的自由实验 */
function goToFreeMode() {
  const id = taskId.value
  if (!id) return
  router.push({ name: 'learning-training-experiment', params: { taskId: id } })
}

const viewData = ref<StandardTrainingView | null>(null)
const selectedNode = ref<any | null>(null)
const inspectorAnchor = ref<{ left: number; top: number; width: number; height: number } | null>(null)
const showGuide = ref(true)

/** 是否为聊天工作流（仅根据 difyAppMode === 'advanced-chat'） */
const isChatWorkflow = computed(() => isChatWorkflowUtil(viewData.value?.difyAppMode))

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
  getGraphData: () => viewData.value?.state?.graphData ?? viewData.value?.taskGraphData,
  isChatWorkflow,
  getFallbackGraphData: () => viewData.value?.taskGraphData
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
const openCompareFromHistory = () => (injectedRunHistory ? injectedRunHistory.openCompareFromHistory() : localOpenCompareFromHistory())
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
/** 对比实验：分支 A / 分支 B 的实时执行流条目，用于双列实时展示 */
const logEntriesA = ref<LogEntry[]>([])
const logEntriesB = ref<LogEntry[]>([])
/** 本次运行累积的流式输出正文，用于结果展示 */
const lastRunResultText = ref('')
/** 本次运行失败时的错误信息（workflow_finished status 为 failed 时设置） */
const lastRunError = ref('')

/** 聊天工作流：对话消息列表、输入框、会话 ID（与自由实验共用同一公共组件） */
const chatMessages = ref<{ role: 'user' | 'assistant'; content: string }[]>([])
const chatInput = ref('')
const conversationId = ref<string | null>(null)
const parentMessageId = ref<string | null>(null)

/** 聊天工作流：TTS/STT（Console + Pool） */
const ttsAudioChunks = ref<string[]>([])
const chatSpeechAudioPlayingIndex = ref(-1)
const chatSttLoading = ref(false)
const ttsBlobCache = ref<Map<number, Blob>>(new Map())
let currentSpeechAudio: HTMLAudioElement | null = null
const poolLoadLevel = ref<'normal' | 'busy' | 'critical'>('normal')
let poolPollTimer: ReturnType<typeof setInterval> | null = null

const poolLoadLabel = computed(() => {
  if (poolLoadLevel.value === 'critical') return '执行环境繁忙'
  if (poolLoadLevel.value === 'busy') return '执行环境较忙'
  return '执行环境正常'
})
const poolLoadBadgeClass = computed(() => {
  if (poolLoadLevel.value === 'critical') return 'is-critical'
  if (poolLoadLevel.value === 'busy') return 'is-busy'
  return 'is-normal'
})

const POOL_ERROR_CODES = new Set(['app_pool_unavailable', 'workflow_pool_exhausted', 'app_pool_queued'])

function isPoolUnavailableError(error: any): boolean {
  const code = error?.code || error?.response?.data?.error?.code || error?.response?.data?.code
  const msg = String(error?.message || '')
  return POOL_ERROR_CODES.has(code) || /执行环境|app pool|workflow_pool/i.test(msg)
}

function isWorkflowRunningError(error: any): boolean {
  const code = String(error?.code || error?.response?.data?.error?.code || error?.response?.data?.code || '')
  const msg = String(error?.message || '')
  return code === 'workflow_running' || /已有正在运行|正在执行其他工作流/i.test(msg)
}

/** 后端预检：是否已有进行中的实验；未通过时不应发起 SSE POST */
async function assertPreflightNotRunning(): Promise<boolean> {
  if (!currentUserId.value) return false
  try {
    const pre = await standardTrainingApi.getRunPreflight(currentUserId.value)
    if (pre.running) {
      ElMessage.warning('该学生已有正在运行的实验，请稍后重试')
      appendLog('该学生已有正在运行的实验，请稍后重试', 'info')
      return false
    }
    return true
  } catch (e: any) {
    ElMessage.error(e?.message || '无法检查运行状态')
    return false
  }
}

async function refreshPoolLoad() {
  try {
    const appMode = isChatWorkflow.value ? 'advanced-chat' : 'workflow'
    const stats = await workflowPoolApi.getStats(appMode)
    const s = stats?.[0]
    if (!s) return
    const total = (s.idleCount || 0) + (s.busyCount || 0)
    if (total <= 0) {
      poolLoadLevel.value = 'normal'
      return
    }
    const idleRatio = s.idleCount / total
    poolLoadLevel.value = idleRatio < 0.2 ? 'critical' : idleRatio < 0.5 ? 'busy' : 'normal'
  } catch {
    // ignore
  }
}

function handleChatStopAudio() {
  currentSpeechAudio?.pause()
  currentSpeechAudio = null
  chatSpeechAudioPlayingIndex.value = -1
}

function normalizeTtsText(raw: string): string {
  const display = getDisplayableResultText(raw || '')
  const plain = (display || '')
    .replace(/```[\s\S]*?```/g, ' ')
    .replace(/`([^`]+)`/g, '$1')
    .replace(/!\[[^\]]*]\([^)]*\)/g, ' ')
    .replace(/\[([^\]]+)\]\([^)]*\)/g, '$1')
    .replace(/[#>*_~]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
  return plain
}

function splitForTts(text: string, maxLen = 260): string[] {
  const t = (text || '').trim()
  if (!t) return []
  if (t.length <= maxLen) return [t]
  const parts: string[] = []
  let rest = t
  while (rest.length > maxLen) {
    const chunk = rest.slice(0, maxLen + 1)
    const breakPos = Math.max(
      chunk.lastIndexOf('。'),
      chunk.lastIndexOf('！'),
      chunk.lastIndexOf('？'),
      chunk.lastIndexOf('.'),
      chunk.lastIndexOf('!'),
      chunk.lastIndexOf('?'),
      chunk.lastIndexOf('，'),
      chunk.lastIndexOf(',')
    )
    const cut = breakPos > maxLen * 0.4 ? breakPos + 1 : maxLen
    parts.push(rest.slice(0, cut).trim())
    rest = rest.slice(cut).trim()
  }
  if (rest) parts.push(rest)
  return parts.filter(Boolean)
}

async function synthesizeTtsBlob(userId: string, text: string): Promise<Blob> {
  const segments = splitForTts(text)
  if (segments.length === 0) return new Blob([], { type: 'audio/mpeg' })
  const chunks: Uint8Array[] = []
  let total = 0
  for (const seg of segments) {
    const ab = await labSpeechApi.textToAudio(userId, seg)
    const u8 = new Uint8Array(ab)
    chunks.push(u8)
    total += u8.length
  }
  const merged = new Uint8Array(total)
  let offset = 0
  for (const c of chunks) {
    merged.set(c, offset)
    offset += c.length
  }
  return new Blob([merged], { type: 'audio/mpeg' })
}

async function handleChatPlayAudio(idx: number) {
  const msg = chatMessages.value[idx]
  if (!msg || msg.role !== 'assistant') return
  const content = normalizeTtsText(msg.content)
  if (!content || !currentUserId.value) return
  handleChatStopAudio()
  const cached = ttsBlobCache.value.get(idx)
  if (cached) {
    currentSpeechAudio = playAudioBlob(cached)
    chatSpeechAudioPlayingIndex.value = idx
    currentSpeechAudio.addEventListener(
      'ended',
      () => {
        chatSpeechAudioPlayingIndex.value = -1
        currentSpeechAudio = null
      },
      { once: true }
    )
    return
  }
  try {
    chatSpeechAudioPlayingIndex.value = idx
    const blob = await synthesizeTtsBlob(currentUserId.value, content)
    const m = new Map(ttsBlobCache.value)
    m.set(idx, blob)
    ttsBlobCache.value = m
    currentSpeechAudio = playAudioBlob(blob)
    currentSpeechAudio.addEventListener(
      'ended',
      () => {
        chatSpeechAudioPlayingIndex.value = -1
        currentSpeechAudio = null
      },
      { once: true }
    )
  } catch (e: any) {
    ElMessage.error(e?.message || '朗读失败')
    chatSpeechAudioPlayingIndex.value = -1
  }
}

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

/** 从 logEntries 取最后一次 RAG 节点输出，用于对比实验分支的「检索到的知识」 */
function getRetrievalContextFromEntries(entries: LogEntry[]): string {
  const stepEntries = entries.filter((e) => e.type === 'step') as { type: 'step'; step: Record<string, unknown> }[]
  for (let i = stepEntries.length - 1; i >= 0; i--) {
    const step = stepEntries[i].step
    if (isRagStep(step)) {
      const chunks = getRagChunks(step)
      if (chunks.length === 0) return ''
      const parts = chunks.map((c) => (c.content ?? c.text ?? '').trim()).filter(Boolean)
      return parts.length ? parts.join('\n\n---\n\n') : ''
    }
  }
  return ''
}

/** 从参数列表取用户输入摘要（与正常执行 displayUserInput 逻辑一致） */
function getDisplayUserInputFromParams(params: InputParam[]): string {
  const queryKeys = ['query', 'expression', 'message', 'input', 'user_message', 'text']
  for (const key of queryKeys) {
    const p = params.find((x) => (x.key || '').toLowerCase() === key.toLowerCase())
    if (p?.value?.trim()) return p.value.trim()
  }
  return params.length > 0 && params[0].value?.trim() ? params[0].value.trim() : ''
}

/** 对比实验分支 A：用户输入、检索知识、正文 HTML、思考过程块（与正常执行回答区结构一致） */
const shadowDisplayUserInputA = computed(() => getDisplayUserInputFromParams(inputList.value))
const shadowDisplayUserInputB = computed(() => getDisplayUserInputFromParams(inputListB.value))
const shadowRetrievalContextA = computed(() => getRetrievalContextFromEntries(logEntriesA.value))
const shadowRetrievalContextB = computed(() => getRetrievalContextFromEntries(logEntriesB.value))

const shadowRawTextA = computed(() =>
  shadowResult.value ? shadowOutputText(shadowResult.value.branchA) : ''
)
const shadowRawTextB = computed(() =>
  shadowResult.value ? shadowOutputText(shadowResult.value.branchB) : ''
)

const shadowResultHtmlA = computed(() => {
  const text = getDisplayableResultText(shadowRawTextA.value)
  return text ? renderMarkdown(text) : ''
})
const shadowResultHtmlB = computed(() => {
  const text = getDisplayableResultText(shadowRawTextB.value)
  return text ? renderMarkdown(text) : ''
})

const shadowThinkPartsA = computed(() => {
  const blocks = extractAllThinkBlocks(shadowRawTextA.value)
  return blocks.map((t) => renderMarkdown(t))
})
const shadowThinkPartsB = computed(() => {
  const blocks = extractAllThinkBlocks(shadowRawTextB.value)
  return blocks.map((t) => renderMarkdown(t))
})

const shadowHasDisplayableA = computed(() => getDisplayableResultText(shadowRawTextA.value).length > 0)
const shadowHasDisplayableB = computed(() => getDisplayableResultText(shadowRawTextB.value).length > 0)

// 运行记录 Drawer 打开时加载列表
function onRunHistoryDrawerOpen() {
  if (currentUserId.value && taskId.value) loadTraceList()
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
const workbenchContext = computed(() => ({
  hasContent: !!viewData.value,
  isStandardMode: true,
  headerTitle: viewData.value?.taskName || '标准演练',
  headerTagLabel: 'STANDARD',
  headerTagType: 'primary' as const,
  canvasReadOnly: isAllStepsCompleted.value,
  canvasStepPolicy: effectiveStepPolicy.value,
  canvasCurrentStep: currentStep.value,
  nodeExecutionByNodeId: nodeExecutionByNodeId.value,
  nodeConfigByNodeId: nodeConfigByNodeId.value,
  focusNodeId: focusNodeId.value,
  breakpointNodeIds: debugRun.breakpoints.value,
  highlightNodeIds: rollbackDialogVisible.value && rollbackNodeId.value ? [rollbackNodeId.value] : [],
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
  pausedAtNodeId: debugRun.isPaused.value ? debugRun.pausedNodeId.value : null,
  detailTraceId: detailTrace.value?.id ?? null,
  trace: detailTrace.value ?? null,
  compareMode: compareMode.value,
  logEntriesA: logEntriesA.value,
  logEntriesB: logEntriesB.value,
  runHistoryDrawerVisible,
  debug: debugRun,
  onNodeSelect: handleNodeSelect,
  clearSelectedNode: () => { selectedNode.value = null; inspectorAnchor.value = null },
  onStepClick: (_step: any, _index: number) => { /* 步骤点击时由 Layout 内 focusNodeById 定位并打开检查器 */ },
  focusNodeById: (nodeId: string) => { layoutRef.value?.focusNodeById?.(nodeId) },
  onStripNodeClick: onStripNodeClick,
  onRollbackToNode: onRollbackToNode,
  showRollback: false,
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
}) as unknown as WorkbenchLayoutContext)

/** 画布共用：Start 节点文件变量与输入同步（与 WorkflowWorkbenchLayout 两模式共用一致） */
const {
  startNodeHasFileVariable,
  startNodeFileVariableName,
  buildInputListFromStartNode
} = useWorkbenchStartNodeInputs()

const hasFileUpload = computed(() => {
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
    const res = await standardTrainingApi.uploadFile(currentUserId.value, taskId.value, file)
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

const graphNodeIdsForDebug = computed(() => {
  const base = viewData.value?.state?.graphData || viewData.value?.taskGraphData
  const obj = processGraphData(base)
  const nodes = obj?.nodes || []
  return nodes.map((n: any) => ({ id: n.id || n.data?.id, title: n.data?.title || n.title || n.type })).filter((n: any) => n.id)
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
    await standardTrainingApi.submitTask({ userId: currentUserId.value, taskId: taskId.value })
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
    await standardTrainingApi.resetState(currentUserId.value, taskId.value)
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

const rollbackDialogVisible = ref(false)
/** 调试运行：由 composable 统一管理状态与行为，此处仅保存「实际发起 runDebugStream」的 runner 供 onStart 调用 */
const runDebugStreamRunner = ref<((breakpoints: string[]) => void) | null>(null)
const debugRun = useStandardDebugRun({
  onStart: (breakpoints) => runDebugStreamRunner.value?.(breakpoints),
  appendLog,
  canRun
})
/** 普通运行与调试运行共用：任一侧 loading 时按钮均显示加载 */
const runLoadingEffective = computed(() => runLoading.value || debugRun.runLoading.value)
const rollbackTraceId = ref<string | null>(null)
const rollbackNodeId = ref<string | null>(null)
const rollbackSnapshot = ref<import('@/api/standardTrainingApi').ExecutionSnapshotDTO | null>(null)
const rollbackInputs = ref<Record<string, any>>({})
const compareMode = ref(false)
const inputListB = ref<InputParam[]>([])
const shadowResult = ref<{ branchA: any; branchB: any } | null>(null)

const handleSSEEvent = (eventData: any) => {
  processDifySSEEvent(eventData, {
    pushEntry,
    appendLog,
    addChunkText: (text) => { lastRunResultText.value += text },
    appendStreamChunk: (text) => {
      lastRunResultText.value += text
      if (isChatWorkflow.value) {
        const last = chatMessages.value[chatMessages.value.length - 1]
        if (last && last.role === 'assistant') last.content += text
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
          const m = new Map(ttsBlobCache.value)
          m.set(idx, blob)
          ttsBlobCache.value = m
        }
        handleChatStopAudio()
        currentSpeechAudio = playAudioBlob(blob)
        chatSpeechAudioPlayingIndex.value = idx >= 0 ? idx : -1
        currentSpeechAudio.addEventListener(
          'ended',
          () => {
            chatSpeechAudioPlayingIndex.value = -1
            currentSpeechAudio = null
          },
          { once: true }
        )
      } catch {
        /* ignore */
      }
    },
    ...debugRun.getSSEHandlers(),
    onShadowResult: (branchA, branchB) => { shadowResult.value = { branchA, branchB } },
    onHookWarning: (warnings) => {
      ElMessageBox.alert(warnings.join('\n'), '实验质检提示', {
        type: 'warning',
        confirmButtonText: '知道了'
      }).catch(() => {})
    },
    onWorkflowFinishedWithStatus: (status, error) => {
      if (status === 'failed') lastRunError.value = error || '执行失败'
    }
  })
}

/** 对比实验：将带 branch 的 SSE 事件追加到指定分支的 logEntries，用于双列实时展示 */
function handleSSEEventForBranch(eventData: any, entriesRef: { value: LogEntry[] }) {
  processDifySSEEventForBranch(eventData, entriesRef)
}

const safeHandleEvent = (jsonStr: string) => {
  try {
    const eventData = JSON.parse(jsonStr)
    handleSSEEvent(eventData)
  } catch (e) {
    console.warn('JSON 解析错误', e)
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
      options: Array.isArray(config.options) ? config.options : undefined
    })
  }
  return list
}

const loadView = async () => {
  if (!currentUserId.value) return
  viewData.value = await standardTrainingApi.getView(currentUserId.value, taskId.value)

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
  await loadView()
  await refreshPoolLoad()
  poolPollTimer = setInterval(() => { void refreshPoolLoad() }, 10000)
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
  if (poolPollTimer) clearInterval(poolPollTimer)
  poolPollTimer = null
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
    const state = await standardTrainingApi.saveGraph({
      userId: currentUserId.value,
      taskId: taskId.value,
      graphData
    })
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
    const res: StepValidationResult = await standardTrainingApi.validateCurrentStep({
      userId: currentUserId.value,
      taskId: taskId.value,
      graphData
    })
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

const completeStep = async () => {
  if (!currentUserId.value) return
  try {
    completeLoading.value = true
    const graphData = generateDiff()
    const state = await standardTrainingApi.completeCurrentStep({
      userId: currentUserId.value,
      taskId: taskId.value,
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
  debugRun.reset()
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

  const controller = standardTrainingApi.runStandardStream(
    { userId: currentUserId.value, taskId: taskId.value, inputs },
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
      if (isPoolUnavailableError(err) && retryAttempt < 3) {
        if (retryAttempt === 0) {
          ElMessageBox.alert(
            '当前执行环境暂无可用 App，系统将自动排队并重试，请稍候。',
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
  clearLogEntries()
  lastRunResultText.value = ''
  lastRunError.value = ''
  appendLog('开始对话...', 'info')
  const payload: import('@/api/standardTrainingApi').RunStandardRequest = {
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
  const controller = standardTrainingApi.runStandardStream(
    payload,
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
      if (isPoolUnavailableError(err) && retryAttempt < 3) {
        if (retryAttempt === 0) {
          ElMessageBox.alert(
            '当前执行环境暂无可用 App，系统将自动排队并重试，请稍候。',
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

function stopChatGeneration() {
  runAbortController.value?.abort()
}

const stopRunClick = async () => {
  if (!currentUserId.value || !currentDifyTaskId.value) return
  try {
    stopLoading.value = true
    await standardTrainingApi.stopRun({
      userId: currentUserId.value,
      taskId: taskId.value,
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

runDebugStreamRunner.value = (breakpointsToUse: string[]) => {
  void (async () => {
    if (!currentUserId.value || !canRun.value) {
      debugRun.runLoading.value = false
      return
    }
    if (!(await assertPreflightNotRunning())) {
      debugRun.runLoading.value = false
      return
    }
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

  const inputs: Record<string, any> = {}
  inputList.value.forEach(param => {
    if (param.key) inputs[param.key] = param.value
  })
  if (uploadedFileId.value) {
    const fileKey = startNodeFileVariableName.value
    inputs[fileKey] = [{ type: 'document', transfer_method: 'local_file', upload_file_id: uploadedFileId.value }]
  }

  const controller = standardTrainingApi.runDebugStream(
    { userId: currentUserId.value, taskId: taskId.value, inputs, breakpoints: breakpointsToUse },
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
      debugRun.runLoading.value = false
      runAbortController.value = null
    },
    () => {
      if (!debugRun.isPaused.value) {
        appendLog('执行完成', 'success')
        debugRun.runLoading.value = false
        runJustFinished.value = true
        setTimeout(() => { runJustFinished.value = false }, 700)
      }
      runAbortController.value = null
    }
  )
  runAbortController.value = controller ?? null
  })()
}

async function onRollbackToNode(nodeId: string) {
  const traceId = detailTrace.value?.id
  if (!traceId || !currentUserId.value || !taskId.value) return
  rollbackTraceId.value = traceId
  rollbackNodeId.value = nodeId
  rollbackSnapshot.value = null
  rollbackInputs.value = {}
  try {
    const list = await standardTrainingApi.listSnapshots(traceId)
    const snap = list.find((s) => s.nodeId === nodeId)
    if (snap) {
      rollbackSnapshot.value = snap
      const data = snap.snapshotData as { inputs?: Record<string, any> } | undefined
      rollbackInputs.value = data?.inputs ? { ...data.inputs } : {}
    }
  } catch (e: any) {
    ElMessage.error(e?.message || '获取快照失败')
    return
  }
  rollbackDialogVisible.value = true
}

function onCompareModeChange() {
  if (compareMode.value && inputListB.value.length === 0) {
    inputListB.value = inputList.value.map((p) => ({ ...p, value: '' }))
  }
}

function shadowOutputText(branch: any): string {
  if (!branch?.outputs) return ''
  const o = branch.outputs
  if (typeof o.text === 'string') return o.text
  if (typeof o.result === 'string') return o.result
  if (typeof o.answer === 'string') return o.answer
  if (typeof o === 'string') return o
  return JSON.stringify(o, null, 2)
}

async function runShadow() {
  if (!currentUserId.value || !taskId.value || !canRun.value) return
  if (!(await assertPreflightNotRunning())) return
  const inputsA: Record<string, any> = {}
  inputList.value.forEach((p) => { if (p.key) inputsA[p.key] = p.value })
  const inputsB: Record<string, any> = {}
  inputListB.value.forEach((p) => { if (p.key) inputsB[p.key] = p.value })
  shadowResult.value = null
  logEntriesA.value = []
  logEntriesB.value = []
  runLoading.value = true
  appendLog('开始对比实验...', 'info')
  const controller = standardTrainingApi.runShadowStream(
    { userId: currentUserId.value, taskId: taskId.value, variantInputs: [inputsA, inputsB] },
    (msg: string) => {
      if (!msg) return
      try {
        const data = JSON.parse(msg)
        if (data?.__shadow_result === true && data?.branchA != null && data?.branchB != null) {
          shadowResult.value = { branchA: data.branchA, branchB: data.branchB }
          appendLog('对比实验完成', 'success')
          return
        }
        const branch = data?.branch
        if (branch === 'A') {
          handleSSEEventForBranch(data, logEntriesA)
        } else if (branch === 'B') {
          handleSSEEventForBranch(data, logEntriesB)
        }
      } catch (_) {}
    },
    (err: any) => {
      appendLog(`执行失败: ${err?.message || '未知错误'}`, 'error')
      runLoading.value = false
    },
    () => { runLoading.value = false }
  )
  runAbortController.value = controller ?? null
}

async function confirmRollback() {
  if (!currentUserId.value || !taskId.value || !rollbackTraceId.value || !rollbackNodeId.value) return
  if (!(await assertPreflightNotRunning())) return
  rollbackDialogVisible.value = false
  runLoading.value = true
  currentDifyTaskId.value = null
  lastWorkflowRunId.value = null
  debugRun.reset()
  detailTraceRef.value = null
  selectedTraceForDetailRef.value = null
  clearLogEntries()
  lastRunResultText.value = ''
  lastRunError.value = ''
  activeNodeId.value = null
  focusNodeId.value = null
  appendLog('从回溯节点重新执行...', 'info')

  const payload: import('@/api/standardTrainingApi').RollbackRequest = {
    userId: currentUserId.value,
    taskId: taskId.value,
    traceId: rollbackTraceId.value,
    nodeId: rollbackNodeId.value,
    modifiedInputs: Object.keys(rollbackInputs.value).length ? rollbackInputs.value : undefined
  }

  const controller = standardTrainingApi.rollbackStream(
    payload,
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
      runAbortController.value = null
    },
    () => {
      appendLog('执行完成', 'success')
      runLoading.value = false
      runAbortController.value = null
      runJustFinished.value = true
      setTimeout(() => { runJustFinished.value = false }, 700)
    }
  )
  runAbortController.value = controller ?? null
}
</script>

<style scoped>
.debug-paused-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px 16px;
  background: #fef3c7;
  border-bottom: 1px solid #fcd34d;
  font-size: 13px;
}
.debug-paused-label {
  font-weight: 600;
  color: #b45309;
}
.debug-paused-hint {
  color: #92400e;
  flex: 1;
}
.debug-dialog-hint {
  font-size: 13px;
  color: #64748b;
  margin-bottom: 12px;
}
.debug-breakpoint-list {
  max-height: 240px;
  overflow-y: auto;
}
.debug-node-cb {
  display: block;
  margin-bottom: 8px;
}
.debug-node-title {
  color: #64748b;
  font-size: 12px;
  margin-left: 4px;
}
.text-secondary {
  color: #94a3b8;
  font-size: 13px;
}

.guide-debug-inner {
  padding: 4px 0;
}
.guide-debug-hint {
  font-size: 12px;
  color: var(--guide-text-muted, #6b6560);
  margin: 0 0 10px;
  line-height: 1.45;
}
.guide-go-free-btn {
  flex-shrink: 0;
}

.rollback-panel {
  max-height: 360px;
  overflow-y: auto;
}
.rollback-hint {
  font-size: 13px;
  color: #64748b;
  margin-bottom: 12px;
}
.rollback-form {
  margin-top: 8px;
}

.run-panel-compare-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  font-size: 13px;
  background: var(--auth-surface, #fdfcfa);
  border: 1px solid var(--auth-border, #e8e4dd);
  border-radius: 8px;
}
.compare-run-box {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 12px;
}
.compare-inputs {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}
.compare-input-col {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.compare-input-title {
  margin: 0 0 4px 0;
  font-size: 12px;
  color: #64748b;
}
.compare-input-col .param-row {
  display: flex;
  align-items: center;
  gap: 6px;
}
.compare-input-col .param-key { width: 80px; flex-shrink: 0; }
.compare-input-col .param-value { flex: 1; }
.compare-input-col .separator { color: #94a3b8; }
.compare-actions { margin-top: 4px; }
/* 对比结果区：样式参考正常执行的回答区 */
.compare-result.panel-section.result-section {
  margin-top: 12px;
}
.compare-result .section-title {
  margin: 0 0 12px;
  font-size: var(--section-title-font-size);
  font-weight: 700;
  color: var(--section-title-color);
  padding-bottom: 8px;
  border-bottom: 2px solid var(--section-title-border);
  letter-spacing: -0.01em;
}
.compare-result-cols {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0;
  max-height: 400px;
  overflow-y: auto;
}
.compare-result-col {
  padding: 12px;
  border-right: 1px solid #e2e8f0;
}
.compare-result-col:last-child { border-right: none; }
.compare-result-label {
  font-size: 11px;
  font-weight: 600;
  color: #64748b;
  margin-bottom: 8px;
}
.compare-result .result-content {
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
  font-size: 14.5px;
  line-height: 1.72;
  word-break: break-word;
  white-space: pre-wrap;
}
.compare-result .result-placeholder {
  color: var(--result-placeholder-color);
  font-size: var(--placeholder-font-size);
  padding: 12px 0;
}

/* 对比结果区：用户输入 / 检索到的知识（与正常执行 result-context-block 一致） */
.compare-result .result-context-blocks {
  margin-bottom: 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.compare-result .result-context-block {
  padding: 10px 12px;
  border-radius: 8px;
  border-left: 4px solid transparent;
}
.compare-result .result-context-block--user {
  background: var(--context-user-bg);
  border-left-color: var(--context-user-border);
}
.compare-result .result-context-block--knowledge {
  background: var(--context-knowledge-bg);
  border-left-color: var(--context-knowledge-border);
}
.compare-result .result-context-block__label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 11px;
  font-weight: 700;
  color: #475569;
  text-transform: uppercase;
  letter-spacing: 0.04em;
  margin-bottom: 6px;
}
.compare-result .result-context-block__dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  display: inline-block;
}
.compare-result .result-context-block__dot--user {
  background: var(--context-user-border);
}
.compare-result .result-context-block__dot--knowledge {
  background: var(--context-knowledge-border);
}
.compare-result .result-context-block__content {
  font-size: 13px;
  line-height: 1.5;
  color: #1e293b;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 120px;
  overflow-y: auto;
}
.compare-result .result-context-legend-desc {
  font-size: 11px;
  color: #64748b;
  margin: 4px 0 0;
}

/* 底部双栏执行流：对比模式下两路同时展示 */
.execution-log-strip-dual {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  width: 100%;
}
.execution-log-strip-half {
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.execution-log-strip-half-label {
  font-size: 11px;
  font-weight: 600;
  color: #64748b;
  margin-bottom: 6px;
}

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
  color: #166534;
  background: #dcfce7;
  border-color: #86efac;
}

.pool-load-badge.is-normal .pool-load-dot {
  background: #16a34a;
}

.pool-load-badge.is-busy {
  color: #92400e;
  background: #fef3c7;
  border-color: #fcd34d;
}

.pool-load-badge.is-busy .pool-load-dot {
  background: #f59e0b;
}

.pool-load-badge.is-critical {
  color: #991b1b;
  background: #fee2e2;
  border-color: #fca5a5;
}

.pool-load-badge.is-critical .pool-load-dot {
  background: #ef4444;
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

</style>
