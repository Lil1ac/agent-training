<template>
  <WorkflowWorkbenchLayout ref="layoutRef" :workbench="workbenchContext">
    <template #header-actions>
      <span class="pool-load-badge" :class="poolLoadBadgeClass">
        <i class="pool-load-dot"></i>
        <span>{{ poolLoadLabel }}</span>
      </span>
      <el-button type="primary" plain :disabled="!studentWorkflow?.id" @click="layoutRef?.runPanelRef?.scrollIntoView?.({ behavior: 'smooth', block: 'nearest' })">运行</el-button>
      <el-button type="default" plain :disabled="!currentTaskId" @click="runHistoryDrawerVisible = true">运行记录</el-button>
      <el-button type="info" plain :disabled="!currentTaskId" @click="goToStandardMode">返回标准演练</el-button>
    </template>
    <template #guide-suggested-input>
      <TaskTestCasesPanel
        :test-case-groups="testCaseGroups"
        :test-cases="testCases"
        :expected-output="currentTask?.expectedOutput ?? ''"
        @fillInputs="fillTestInputs"
      />
    </template>
    <template #toolbar>
      <el-button-group>
        <el-button @click="handleRestoreSaved" :icon="Refresh" :loading="restoreLoading" :disabled="experimentRunLoading">恢复保存</el-button>
        <el-button type="primary" @click="saveWorkflow" :loading="saveLoading" :disabled="experimentRunLoading" :icon="Check">保存</el-button>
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
        :task-id="currentTaskId"
        :dify-app-mode="difyAppMode"
        :conversation-variables="conversationVariablesList"
      />
    </template>
    <template #right-panel>
      <!-- 聊天工作流：仅对话区，全局变量通过工具栏「全局变量」打开抽屉管理 -->
      <WorkflowChatPanel
        v-if="isChatWorkflow"
        v-model="chatInput"
        :messages="chatMessages"
        :loading="experimentRunLoading"
        speech-enabled
        :audio-playing-index="chatSpeechAudioPlayingIndex"
        :stt-loading="chatSttLoading"
        @send="runChatWorkflow"
        @stop="stopChatGeneration"
        @play-audio="handleChatPlayAudio"
        @stop-audio="handleChatStopAudio"
        @voice-input="handleChatVoiceInput"
      />
      <!-- 非聊天工作流：输入 + 运行 + 结果（有文件变量时显示文件上传） -->
      <RunInputAndResultPanel
        v-else
        :input-list="inputList"
        :last-run-result-text="lastRunResultTextStudent"
        :last-run-error="lastRunError"
        :run-loading="experimentRunLoading"
        :can-run="!!studentWorkflow?.id && !!studentWorkflow?.graphData"
        :has-file-upload="hasFileUpload"
        :uploaded-file-name="uploadedFileName"
        :file-upload-loading="fileUploadLoading"
        editable-params
        :show-stop="false"
        :show-view-result="false"
        @run="runWorkflow"
        @add-param="addInputParam"
        @remove-param="removeInputParam"
        @file-upload="doUploadFile"
        @file-clear="clearUploadedFile"
      />
    </template>
    <template #run-history-drawer>
      <ChatRunHistoryContent
        v-if="isChatWorkflow"
        :trace-list="traceList"
        :trace-list-loading="traceListLoading"
        :trace-total="traceTotal"
        :trace-page="tracePage"
        :trace-page-size="tracePageSize"
        :detail-trace="detailTrace"
        :feedback-loading="feedbackLoading"
        :dify-app-mode="currentTask?.difyAppMode"
        :workflow-nodes="workflowNodesForRunHistory"
        @trace-page-change="onTracePageChange"
        @open-run-detail="openRunDetail"
        @fill-inputs-from-trace="fillInputsFromTraceAndCloseDrawer"
        @set-feedback="onSetFeedback"
      />
      <RunHistoryDrawerContent
        v-else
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
        :dify-app-mode="currentTask?.difyAppMode"
        :workflow-nodes="workflowNodesForRunHistory"
        @trace-page-change="onTracePageChange"
        @toggle-compare="toggleTraceForCompare"
        @open-run-detail="openRunDetail"
        @fill-inputs-from-trace="fillInputsFromTraceAndCloseDrawer"
        @set-feedback="onSetFeedback"
      />
    </template>
  </WorkflowWorkbenchLayout>
</template>

<script setup lang="ts">
/**
 * 自由实验视图。画布相关 UI 与逻辑与标准演练共用，由 WorkflowWorkbenchLayout 与 useWorkbenchStartNodeInputs 等统一实现；
 * 「校验本步」仅存在于标准演练（StandardTraining），不在此视图。
 */
import { ref, reactive, onMounted, onUnmounted, computed, watch, nextTick, inject } from 'vue'
import type { Ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Refresh, Check, ArrowDown } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import taskApi from '@/api/taskApi'
import studentWorkflowApi from '@/api/studentWorkflowApi'
import standardTrainingApi from '@/api/standardTrainingApi'
import type { Task, StudentWorkflow, ExecuteStudentWorkflowRequest, ExecuteChatWorkflowRequest, StandardStepProtocol } from '@/api/types'
import useAuth from '@/composables/useAuth'

import WorkflowWorkbenchLayout from '@/components/workflow/WorkflowWorkbenchLayout.vue'
import type { WorkbenchLayoutContext } from '@/components/workflow/WorkflowWorkbenchLayout.vue'
import PropertyPanel from '@/components/workflow/PropertyPanel.vue'
import TaskTestCasesPanel from '@/components/experiment-analysis/TaskTestCasesPanel.vue'
import { useConversationVariables } from '@/composables/useConversationVariables'
import RunInputAndResultPanel from '@/components/experiment-analysis/RunInputAndResultPanel.vue'
import WorkflowChatPanel from '@/components/experiment-analysis/WorkflowChatPanel.vue'
import ChatRunHistoryContent from '@/components/experiment-analysis/ChatRunHistoryContent.vue'
import RunHistoryDrawerContent from '@/components/experiment-analysis/RunHistoryDrawerContent.vue'
import type { GuideStep } from '@/components/workflow/TaskGuidePanel.vue'
import executionTraceApi from '@/api/executionTraceApi'
import type { ExecutionTrace } from '@/api/types'
import { useStandardTrainingTraceHistory } from '@/composables/useStandardTrainingTraceHistory'
import { useTaskStore } from '@/stores/taskStore'
import { useWorkbenchStartNodeInputs } from '@/composables/useWorkbenchStartNodeInputs'
import { generateDiff, validateDifyDSLGraph, processGraphData, getWorkflowNodesFromGraphData } from '@/utils/workflowSerializer'
import { isChatWorkflow as isChatWorkflowUtil, normalizeStartNodeIdToSys } from '@/utils/workflowChatUtils'
import { useWorkflowStream } from '@/composables/useWorkflowStream'
import { useWorkflowRunAnimation } from '@/composables/useWorkflowRunAnimation'
import { useExecutionLogEntries, type LogEntry } from '@/composables/useExecutionLogEntries'
import { processDifySSEEvent } from '@/utils/difySSE'
import { getDisplayableResultText } from '@/utils/traceOutput'
import { randomUUID } from '@/utils/uuid'
import labSpeechApi from '@/api/labSpeechApi'
import workflowPoolApi from '@/api/workflowPoolApi'
import { base64ChunksToAudioBlob, playAudioBlob } from '@/composables/useSpeech'

const props = withDefaults(defineProps<{ taskId?: string }>(), { taskId: '' })
const route = useRoute()
const router = useRouter()
const { user } = useAuth()
const currentUserId = computed(() => user.value?.id || '')
const taskStore = useTaskStore()

/** 返回同一任务的标准演练 */
function goToStandardMode() {
  const id = currentTaskId.value
  if (!id) return
  router.push({ name: 'learning-training-standard', params: { taskId: id } })
}

/** 由 WorkflowWorkbench 注入：当前任务、运行记录等，未注入时使用本地状态 */
const injectedTask = inject<Ref<Task | null>>('workbenchTask')
const injectedTaskId = inject<Ref<string>>('workbenchTaskId')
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

/** 支持由 WorkflowWorkbench 传入 taskId，否则用路由参数 */
const effectiveTaskId = computed(() => (props.taskId || route.params.taskId || '') as string)
const currentTaskId = ref<string>('')
/** 当前任务：优先使用 WorkflowWorkbench 注入的 workbenchTask，否则用本地加载的 task */
const localTask = ref<Task | null>(null)
const currentTask = computed<Task | null>(() => injectedTask?.value ?? localTask.value)
const layoutRef = ref<InstanceType<typeof WorkflowWorkbenchLayout> | null>(null)

const saveLoading = ref(false)
const restoreLoading = ref(false)
const resetToTemplateLoading = ref(false)

const studentWorkflow = ref<StudentWorkflow | null>(null)
const selectedNode = ref(null)
const inspectorAnchor = ref<{ left: number; top: number; width: number; height: number } | null>(null)
const showGuide = ref(true)
/** 自由模式：本地记录的已完成步骤索引（不调校验接口，仅前端标记） */
const freeModeCompletedSteps = ref<number[]>([])

interface InputParam {
  key: string
  value: string
  fixedKey?: boolean
  label?: string
  required?: boolean
  controlType?: 'text-input' | 'paragraph' | 'select'
  options?: string[]
}
// 普通工作流仅显示 Start 节点变量（不含 query/files）；聊天工作流用对话区输入，不在此展示
const inputList = ref<InputParam[]>([])

// 聊天工作流：对话预览状态（多轮）
const chatMessages = ref<{ role: 'user' | 'assistant'; content: string }[]>([])
const conversationId = ref<string | null>(null)
const parentMessageId = ref<string | null>(null)
const chatInput = ref('')
/** 聊天流式请求的 AbortController，用于「停止生成」 */
const chatAbortController = ref<AbortController | null>(null)

const ttsAudioChunks = ref<string[]>([])
const chatSpeechAudioPlayingIndex = ref(-1)
const chatSttLoading = ref(false)
const ttsBlobCache = ref<Map<number, Blob>>(new Map())
let currentSpeechAudio: HTMLAudioElement | null = null
const poolLoadLevel = ref<'normal' | 'busy' | 'critical'>('normal')
let poolPollTimer: ReturnType<typeof setInterval> | null = null
let poolEventSource: EventSource | null = null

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

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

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

function subscribePoolQueue() {
  if (!currentUserId.value) return
  poolEventSource?.close()
  poolEventSource = workflowPoolApi.subscribeQueue(currentUserId.value)
  poolEventSource.addEventListener('slot_available', () => {
    ElMessage.success('执行环境已可用，正在继续尝试执行')
  })
  poolEventSource.onerror = () => {
    poolEventSource?.close()
    poolEventSource = null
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

const testCases = computed(() => (currentTask.value as any)?.testCases ?? [])
const testCaseGroups = computed(() => (currentTask.value as any)?.testCaseGroups ?? [])

/** 是否为聊天工作流（仅根据任务 difyAppMode === 'advanced-chat'） */
const isChatWorkflow = computed(() => isChatWorkflowUtil(currentTask.value?.difyAppMode))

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
  getGraphData: () => studentWorkflow.value?.graphData,
  isChatWorkflow,
  getFallbackGraphData: () => currentTask.value?.templateGraph
})

/** 工作流图节点列表，传给运行记录详情以按 data.memory 区分聊天工作流 LLM 与普通 LLM（复用 utils） */
const workflowNodesForRunHistory = computed(() => {
  const raw = studentWorkflow.value?.graphData ?? currentTask.value?.templateGraph
  return getWorkflowNodesFromGraphData(raw)
})

/** 深拷贝图数据；加载时保持 DB 中的 Dify 格式（数字 id、完整节点） */
function toStoreGraph(g: any) {
  if (!g) return g
  return typeof g === 'object' ? JSON.parse(JSON.stringify(g)) : g
}

/** 仅用于保存到 DB：聊天工作流持久化时 Start 节点 variables 置空；运行聊天时用 normalizeStartNodeIdToSys 保证 id=sys 且含 query/files（对应 Dify sys.query/sys.files） */
function ensureChatWorkflowStartVariablesEmpty(graph: { nodes?: any[] }): any {
  if (!graph?.nodes?.length) return graph
  const copy = JSON.parse(JSON.stringify(graph))
  const start = copy.nodes.find((n: any) => n.data?.type === 'start')
  if (start?.data) {
    start.data.variables = []
  }
  return copy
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


/** 画布共用：从 Start 节点同步输入项与文件变量（排除 file/file-list 于输入表，与 WorkflowWorkbenchLayout 两模式共用一致） */
const { buildInputParamsFromStartNode, startNodeHasFileVariable, startNodeFileVariableName } = useWorkbenchStartNodeInputs()
const hasFileUpload = computed(() => startNodeHasFileVariable.value)

const uploadedFileId = ref<string | null>(null)
const uploadedFileName = ref('')
const fileUploadLoading = ref(false)

const doUploadFile = async (file: File) => {
  if (!file || !currentUserId.value || !currentTaskId.value) return
  try {
    fileUploadLoading.value = true
    const res = await standardTrainingApi.uploadFile(currentUserId.value, currentTaskId.value, file)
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

const syncInputParams = () => {
  try {
    const graphData = generateDiff()
    const currentMap = new Map(inputList.value.map((i) => [i.key, i.value]))
    const newInputs = buildInputParamsFromStartNode(graphData, currentMap, isChatWorkflow.value)
    inputList.value = newInputs.length > 0 ? newInputs : []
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

/** 执行流日志（公共 composable，保证追加时触发响应式、执行条实时刷新） */
const { logEntries, pushEntry, appendLog, clear: clearLogEntries } = useExecutionLogEntries()
const lastRunResultTextStudent = ref('')
const lastRunError = ref('')

// 运行记录：优先使用 WorkflowWorkbench 注入的，未注入时使用本地 composable
const localRunHistoryDrawerVisible = ref(false)
const {
  traceList: localTraceList,
  traceListLoading: localTraceListLoading,
  traceTotal: localTraceTotal,
  tracePage: localTracePage,
  tracePageSize: localTracePageSize,
  detailTrace: localDetailTrace,
  runDetailData: localRunDetailData,
  logEntriesFromTrace: localLogEntriesFromTrace,
  loadTraceList: localLoadTraceList,
  onTracePageChange: localOnTracePageChange,
  openRunDetail: localOpenRunDetail,
  fillInputsFromTrace: localFillInputsFromTrace
} = useStandardTrainingTraceHistory(computed(() => currentTaskId.value || ''), currentUserId)
const localSelectedTraceIdsForCompare = ref<Set<string>>(new Set())
const localCompareTraces = ref<[ExecutionTrace, ExecutionTrace] | null>(null)
const localCompareTracesLoading = ref(false)
const localFeedbackLoading = ref(false)

/** 有效运行记录：注入存在时用注入，否则用本地（ref 直接复用以便子组件可写） */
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
const logEntriesFromTrace = computed(() => (injectedRunHistory ? (injectedRunHistory as any).logEntriesFromTrace?.value : localLogEntriesFromTrace.value) ?? [])
const loadTraceList = () => (injectedRunHistory ? injectedRunHistory.loadTraceList() : localLoadTraceList())
const onTracePageChange = (p: number) => (injectedRunHistory ? injectedRunHistory.onTracePageChange(p) : localOnTracePageChange(p))
const openRunDetail = (t: any) => (injectedRunHistory ? injectedRunHistory.openRunDetail(t) : localOpenRunDetail(t))
const selectedTraceIdsForCompare = injectedRunHistory ? injectedRunHistory.selectedTraceIdsForCompare : localSelectedTraceIdsForCompare
const compareTraces = injectedRunHistory ? injectedRunHistory.compareTraces : localCompareTraces
const compareTracesLoading = injectedRunHistory ? injectedRunHistory.compareTracesLoading : localCompareTracesLoading
const feedbackLoading = injectedRunHistory ? injectedRunHistory.feedbackLoading : localFeedbackLoading
const toggleTraceForCompare = (trace: any, selected: boolean) =>
  injectedRunHistory ? injectedRunHistory.toggleTraceForCompare(trace, selected) : localToggleTraceForCompare(trace, selected)
const openCompareFromHistory = () => (injectedRunHistory ? injectedRunHistory.openCompareFromHistory() : localOpenCompareFromHistory())
const onSetFeedback = (traceId: string, feedback: 'satisfied' | 'unsatisfied') =>
  injectedRunHistory ? injectedRunHistory.onSetFeedback(traceId, feedback) : localOnSetFeedback(traceId, feedback)
const fillInputsFromTraceAndCloseDrawer = injectedRunHistory
  ? injectedRunHistory.createFillInputsFromTraceAndCloseDrawer(inputList)
  : ((trace: any) => {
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
  } catch {
    localCompareTraces.value = [t1, t2]
  } finally {
    localCompareTracesLoading.value = false
  }
}
function localToggleTraceForCompare(trace: any, selected: boolean) {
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

/** 运行动画：从 logEntries 推导节点执行状态，与标准模式一致 */
const {
  liveNodeExecutionByNodeId,
  activeNodeId,
  focusNodeId,
  onStripNodeClick,
  clearActiveOnFinish
} = useWorkflowRunAnimation(logEntries)

/** 底部执行流数据源：运行中=实时 logEntries；打开历史详情=从 trace 推导的条目 */
const effectiveLogEntries = computed<LogEntry[]>(() => {
  if (experimentRunLoading.value) return logEntries.value
  if (detailTrace.value && logEntriesFromTrace.value.length > 0) return logEntriesFromTrace.value
  return logEntries.value
})

/** 画布用节点执行数据：自由模式无历史 trace 的 nodeExecutionByNodeId，仅用实时流 */
const nodeExecutionByNodeId = computed<Record<string, any>>(() => liveNodeExecutionByNodeId.value)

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

/** 配置气泡打开时高亮与选中节点相连的边，便于看清数据流 */
const highlightEdgeIdsWhenConfigOpen = computed(() => {
  const node = selectedNode.value as { id?: string } | null
  if (!node?.id) return [] as string[]
  const list: Array<{ source?: string; target?: string; id?: string }> = taskStore.currentEdges || []
  return list
    .filter((e) => e.source === node.id || e.target === node.id)
    .map((e) => e.id)
    .filter((id): id is string => Boolean(id))
})

/** 供 WorkflowWorkbenchLayout 复用的统一上下文（与标准模式共用同一布局） */
const workbenchContext = computed<WorkbenchLayoutContext>(() => ({
  hasContent: !!currentTaskId.value,
  isStandardMode: false,
  headerTitle: currentTask.value?.name || '请选择实验',
  headerTagLabel: '自由实验',
  headerTagType: 'info',
  canvasReadOnly: false,
  canvasStepPolicy: undefined,
  canvasCurrentStep: undefined,
  nodeExecutionByNodeId: nodeExecutionByNodeId.value,
  nodeConfigByNodeId: nodeConfigByNodeId.value,
  focusNodeId: focusNodeId.value,
  breakpointNodeIds: undefined,
  highlightNodeIds: [],
  highlightEdgeIds: highlightEdgeIdsWhenConfigOpen.value,
  difyAppMode: currentTask.value?.difyAppMode ?? undefined,
  stepAllowedNodeTypes: undefined,
  guideSteps: taskSteps.value,
  guideAllowComplete: true,
  guideShowReset: true,
  showGuide,
  selectedNode: selectedNode.value,
  inspectorAnchor: inspectorAnchor.value,
  setInspectorAnchor: (rect: { left: number; top: number; width: number; height: number } | null) => { inspectorAnchor.value = rect },
  effectiveLogEntries: effectiveLogEntries.value,
  activeNodeId: activeNodeId.value,
  pausedAtNodeId: null,
  detailTraceId: detailTrace.value?.id ?? null,
  trace: detailTrace.value ?? null,
  compareMode: false,
  logEntriesA: undefined,
  logEntriesB: undefined,
  runHistoryDrawerVisible,
  onNodeSelect: handleNodeSelect,
  clearSelectedNode: () => { selectedNode.value = null; inspectorAnchor.value = null },
  onStepClick: (_step: any, _index: number) => {},
  focusNodeById: (nodeId: string) => { layoutRef.value?.focusNodeById?.(nodeId) },
  onStripNodeClick: (id: string) => onStripNodeClick(id),
  onRollbackToNode: undefined,
  onGuideComplete: handleStepComplete,
  onGuideReset: handleStepsReset,
  onRunHistoryDrawerOpen,
  taskDescription: currentTask.value?.description ?? '',
  guideAllCompleted:
    taskSteps.value.length === 0
      ? true
      : taskSteps.value.every((s: { status?: string }) => s.status === 'done'),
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
}))

function onRunHistoryDrawerOpen() {
  if (currentUserId.value && currentTaskId.value) loadTraceList()
}

const { loading: experimentRunLoading, runStream } = useWorkflowStream()

onMounted(async () => {
  if (effectiveTaskId.value) {
    handleTaskSelect(effectiveTaskId.value)
  }
  await refreshPoolLoad()
  poolPollTimer = setInterval(() => { void refreshPoolLoad() }, 10000)
  subscribePoolQueue()
})

onUnmounted(() => {
  if (poolPollTimer) clearInterval(poolPollTimer)
  poolPollTimer = null
  poolEventSource?.close()
  poolEventSource = null
})

watch(effectiveTaskId, (id) => {
  if (id && id !== currentTaskId.value) {
    handleTaskSelect(id)
  }
}, { immediate: false })

// 处理任务选择：有 WorkflowWorkbench 注入时不再重复拉取任务，只拉取学员工作流并同步
const handleTaskSelect = async (id: string) => {
  currentTaskId.value = id

  clearLogEntries()
  workflowConfig.json = '{}'
  inputList.value = []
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


// 监听路由参数变化（当未从 WorkflowWorkbench 传入 taskId 时），自动切换任务
watch(() => route.params.taskId, (newId) => {
  if (!props.taskId && newId && newId !== currentTaskId.value) {
    handleTaskSelect(newId as string)
  }
}, { immediate: true })

const fetchStudentWorkflow = async () => {
  if (!currentTaskId.value) return
  try {
    const res = await studentWorkflowApi.getOrCreateStudentWorkflow(currentUserId.value, currentTaskId.value)
    if (res) studentWorkflow.value = res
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
    const templateGraph = currentTask.value!.templateGraph
    const graphObj = processGraphData(templateGraph)
    taskStore.setTaskData(toStoreGraph(graphObj) ?? { nodes: [], edges: [] }, undefined, [])
    taskStore.setStepPolicy(null)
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

const handleNodeSelect = (node: any) => {
  selectedNode.value = node
  activeNodeId.value = node?.id ?? null
}

// 保存学员工作流
const saveWorkflow = async () => {
  if (!studentWorkflow.value) return
  
  saveLoading.value = true
  try {
    // 保存到 DB：聊天工作流统一为 sys 格式（Start id=sys，引用 {{#sys.query#}}/{{#sys.files#}}）
    let graphDiff = generateDiff()
    if (isChatWorkflow.value) graphDiff = normalizeStartNodeIdToSys(graphDiff)
    if (!validateDifyDSLGraph(graphDiff)) {
      ElMessage.warning('图结构校验未完全通过，请检查节点 id、类型与位置后重试')
    }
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
            ...graphDiff, // 覆盖 nodes, edges
            ...(graphDiff.viewport && { viewport: graphDiff.viewport })
        }
    } else {
        // 标准格式或者空
        if (!finalData.graph) finalData.graph = {}
        finalData.graph = {
            ...finalData.graph,
            ...graphDiff, // 覆盖 nodes, edges
            ...(graphDiff.viewport && { viewport: graphDiff.viewport })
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

    // 聊天工作流时使用当前编辑的全局变量列表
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

    console.log('保存工作流图 (完整 Dify DSL):', finalData)
    
    // 更新本地状态中的 graphData，确保后续操作使用的是最新数据
    studentWorkflow.value.graphData = finalData
    
    const res = await studentWorkflowApi.saveStudentWorkflow(studentWorkflow.value)
    if (res) {
      studentWorkflow.value = res
      // 保存成功后，更新原始数据为当前保存的数据，并清空变更记录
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
    saveLoading.value = false
  }
}

const runWorkflow = async () => {
  if (!studentWorkflow.value?.id || !studentWorkflow.value?.graphData) {
    ElMessage.warning(studentWorkflow.value?.id ? '请先保存配置' : '工作流未初始化')
    return
  }
  clearLogEntries()
  lastRunResultTextStudent.value = ''
  lastRunError.value = ''
  clearActiveOnFinish()
  appendLog('开始执行（自由实验）...', 'info')
  const inputs: Record<string, any> = {}
  inputList.value.forEach(param => { if (param.key) inputs[param.key] = param.value })
  if (uploadedFileId.value) {
    const fileKey = startNodeFileVariableName.value
    inputs[fileKey] = [{ type: 'document', transfer_method: 'local_file', upload_file_id: uploadedFileId.value }]
  }
  const req: ExecuteStudentWorkflowRequest = {
    workflowId: studentWorkflow.value.id,
    inputs,
    userId: currentUserId.value,
    taskId: currentTaskId.value,
    graph: generateDiff()
  }
  try {
    await runWithPoolRetry(
      () => runStream(studentWorkflowApi.studentWorkflowStreamUrl, req, (eventData) => handleSSEEvent(eventData)),
      '工作流'
    )
    appendLog('执行完成', 'success')
  } catch (error: any) {
    if (isWorkflowRunningError(error)) {
      ElMessage.warning('该学生已有正在运行的实验，请稍后重试')
      appendLog('该学生已有正在运行的实验，请稍后重试', 'info')
      return
    }
    ElMessage.error(getRunFailureMessage(error, '工作流执行'))
    appendLog(`执行失败: ${error?.message || '未知错误'}`, 'error')
  }
}

/** 聊天工作流多轮对话：发送一条消息并流式接收回复，复用同一套 SSE 解析 */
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
  const query = chatInput.value?.trim() || ''
  if (!query) {
    ElMessage.warning('请输入消息')
    return
  }

  chatMessages.value.push({ role: 'user', content: query })
  chatMessages.value.push({ role: 'assistant', content: '' })
  chatInput.value = ''
  ttsAudioChunks.value = []
  clearLogEntries()
  lastRunResultTextStudent.value = ''
  lastRunError.value = ''
  clearActiveOnFinish()
  appendLog('开始对话...', 'info')
  // 聊天工作流自带输入 = Dify DSL 的 sys.query、sys.files；用 normalizeStartNodeIdToSys 保证图里 Start id=sys 且含 query/files，请求顶层 query/files 会映射过去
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
    taskId: currentTaskId.value,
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
      () => runStream(studentWorkflowApi.studentWorkflowChatStreamUrl, req, handleSSEEvent, {
        signal: chatAbortController.value?.signal
      }),
      '对话'
    )
    await nextTick()
    const lastMsg = chatMessages.value[chatMessages.value.length - 1]
    if (lastMsg && lastMsg.role === 'assistant') {
      if (!lastMsg.content.trim()) {
        const replyText = lastRunResultTextStudent.value?.trim() || ''
        lastMsg.content = replyText || '(无回复内容)'
      }
    }
    appendLog('对话完成', 'success')
  } catch (error: any) {
    if ((error?.name === 'AbortError') || (error?.message?.includes?.('abort'))) {
      appendLog('已停止生成', 'info')
    } else {
      if (isWorkflowRunningError(error)) {
        ElMessage.warning('该学生已有正在运行的实验，请稍后重试')
        appendLog('该学生已有正在运行的实验，请稍后重试', 'info')
        return
      }
      ElMessage.error(getRunFailureMessage(error, '对话执行'))
      appendLog(`执行失败: ${error?.message || '未知错误'}`, 'error')
      const lastMsg = chatMessages.value[chatMessages.value.length - 1]
      if (lastMsg && lastMsg.role === 'assistant') lastMsg.content = `错误: ${error?.message || '未知错误'}`
    }
  } finally {
    chatAbortController.value = null
  }
}

function stopChatGeneration() {
  if (chatAbortController.value) {
    chatAbortController.value.abort()
  }
}

const handleSSEEvent = (eventData: any) => {
  processDifySSEEvent(eventData, {
    pushEntry,
    appendLog,
    addChunkText: (text) => { lastRunResultTextStudent.value += text },
    appendStreamChunk: (text) => {
      lastRunResultTextStudent.value += text
      const lastMsg = chatMessages.value[chatMessages.value.length - 1]
      if (lastMsg && lastMsg.role === 'assistant') lastMsg.content += text
    },
    onWorkflowFinished: clearActiveOnFinish,
    onWorkflowFinishedWithStatus: (status, error) => {
      if (status === 'failed') lastRunError.value = error || '执行失败'
    },
    setConversationId: (id) => { conversationId.value = id },
    setParentMessageId: (id) => { parentMessageId.value = id },
    appendAssistantChunk: (text) => {
      const lastMsg = chatMessages.value[chatMessages.value.length - 1]
      if (lastMsg && lastMsg.role === 'assistant') lastMsg.content += text
    },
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

const taskSteps = computed<GuideStep[]>(() => {
  const steps = taskProtocol.value?.steps || []
  if (steps.length === 0) return []
  const completed = freeModeCompletedSteps.value
  const sorted = [...steps].sort((a, b) => (a.index || 0) - (b.index || 0))
  const firstUndoneIndex = sorted.findIndex(s => !completed.includes(s.index || 0))

  return sorted.map((s, idx) => {
    let status: GuideStep['status'] = 'wait'
    if (completed.includes(s.index || 0)) status = 'done'
    else if (firstUndoneIndex === idx) status = 'active'
    return { id: s.stepId, title: s.title, guide: s.guide, status, canSkip: false }
  })
})

/** 自由模式：仅本地标记步骤完成，不调用校验接口 */
const handleStepComplete = (_step?: GuideStep, index?: number) => {
  if (index == null) return
  const steps = taskProtocol.value?.steps || []
  const sorted = [...steps].sort((a, b) => (a.index || 0) - (b.index || 0))
  const stepIndex = sorted[index]?.index
  if (stepIndex == null) return
  if (!freeModeCompletedSteps.value.includes(stepIndex)) {
    freeModeCompletedSteps.value = [...freeModeCompletedSteps.value, stepIndex]
  }
}

/** 自由模式：清空本地已完成步骤，可重新标记 */
const handleStepsReset = () => {
  freeModeCompletedSteps.value = []
}
</script>

<style scoped>
/* 自由实验设计变量：实训风格、清晰层级 */
.workflow-container {
  --free-bg: #f1f5f9;
  --free-surface: #ffffff;
  --free-border: #e2e8f0;
  --free-text: #0f172a;
  --free-text-muted: #64748b;
  --free-accent: var(--el-color-primary);
  --free-radius: 12px;
  --free-radius-sm: 8px;
  --free-shadow: 0 1px 3px rgba(0,0,0,0.06);
  --free-shadow-md: 0 4px 12px rgba(0,0,0,0.06);
}

.workflow-container {
  display: flex;
  flex-direction: column;
  height: 100%;
  width: 100%;
  background: var(--free-bg);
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
  background: var(--free-surface);
  backdrop-filter: blur(12px);
  padding: 14px 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid var(--free-border);
  box-shadow: var(--free-shadow);
  z-index: 5;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

.mode-toggle {
  flex-shrink: 0;
}

.current-task-title {
  margin: 0;
  font-size: 17px;
  font-weight: 600;
  color: var(--free-text);
  letter-spacing: -0.01em;
}

.custom-steps {
  width: 400px;
  background: transparent !important;
  padding: 0 !important;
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

.run-panel-wrap {
  display: flex;
  flex-direction: column;
  gap: 14px;
  height: 100%;
  min-height: 0;
}

.run-panel-header {
  flex-shrink: 0;
  position: relative;
  padding: 14px 16px 14px 18px;
  background: var(--free-surface, #fdfcfa);
  border: 1px solid var(--free-border, #e8e4dd);
  border-radius: 10px;
  border-left: 3px solid var(--free-accent, #0d5c54);
}

.run-panel-header__accent {
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 3px;
  background: var(--free-accent, #0d5c54);
  border-radius: 10px 0 0 10px;
}

.run-panel-header__inner {
  position: relative;
  z-index: 0;
}

.run-panel-title {
  margin: 0 0 4px;
  font-size: 14px;
  font-weight: 600;
  color: var(--free-text, #1c1917);
  letter-spacing: 0.02em;
  line-height: 1.3;
}

.run-panel-desc {
  margin: 0;
  font-size: 12px;
  color: var(--free-muted, #57534e);
  line-height: 1.45;
}

.run-panel {
  flex-shrink: 0;
  width: 420px;
  min-width: 320px;
  background: var(--free-surface);
  border-left: 1px solid var(--free-border);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  box-shadow: -4px 0 16px rgba(0,0,0,0.03);
}

.run-panel--right {
  overflow-y: auto;
  overflow-x: hidden;
  padding: 16px;
  gap: 16px;
}

.execution-log-strip-wrap {
  flex-shrink: 0;
  border-top: 1px solid var(--free-border);
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-height: 100px;
  max-height: 200px;
  overflow: hidden;
  background: var(--free-surface);
}

.execution-log-strip-wrap .section-title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
}

.execution-log-strip-wrap .console-box {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}

.step-content {
  flex: 1;
  display: flex;
  flex-direction: column;
  height: 100%;
  overflow: hidden;
}

.immersive-canvas-container {
  flex: 1;
  min-height: 0;
  position: relative;
  background: var(--free-bg);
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
  background: var(--free-surface);
  backdrop-filter: blur(12px);
  padding: 8px 10px;
  border-radius: var(--free-radius);
  box-shadow: var(--free-shadow-md);
  border: 1px solid var(--free-border);
}

.floating-actions--top {
  top: 16px;
  bottom: auto;
  left: 50%;
  transform: translateX(-50%);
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

.chat-preview-layout {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
  align-items: start;
}

.experiment-layout-student--run-panel {
  display: flex;
  flex-direction: row;
  gap: 0;
  min-height: 0;
  flex: 1;
}
.experiment-layout-student--run-panel .experiment-left {
  min-width: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 16px;
  overflow: hidden;
}
.experiment-layout-student--run-panel .run-panel {
  flex-shrink: 0;
  width: 400px;
  min-width: 320px;
  background: #f8fafc;
  border-left: 1px solid #e2e8f0;
  overflow-y: auto;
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
  font-size: var(--section-title-font-size);
  font-weight: 600;
  color: var(--section-title-color);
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
  color: var(--result-placeholder-color);
  font-size: var(--placeholder-font-size);
  background: var(--result-placeholder-bg);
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
