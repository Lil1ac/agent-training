import request, { sseRequest } from '@/utils/request'
import { randomUUID } from '@/utils/uuid'
import type { ExecutionTrace, StandardTrainingView, StepValidationResult, StudentWorkflow } from './types'
import type { GenericGradingCase, MeetingNotesGradingCase } from './taskManageApi'

// Lab 状态 DTO（与后端 LabStateDTO 对应）
import type { WorkflowCapabilities } from '@/utils/workflowGraphSpec'

export interface LabState {
  id: string
  userId: string
  taskId: string
  taskVersionId?: string | null
  name?: string
  status?: string
  currentStepIndex?: number
  completedSteps?: string[]
  graphData?: any
  protocolVersion?: string
  lastRunId?: string
  runId?: string
  auditDelivered?: boolean
  graphRevision?: number
  submittedRunId?: string
  mode?: 'standard' | 'experiment'
  createdAt?: string
  updatedAt?: string
}

// 续聊视图只用于恢复显示，下一轮请求仍只传会话 ID 与父消息 ID。
export interface ConversationSnapshot {
  conversationId: string
  parentMessageId: string
  turn: number
  messages: Array<{ question: string; answer: string }>
}

// 统一的运行请求
export interface LabRunRequest {
  requestId?: string
  baseRunId?: string
  userId: string
  taskId: string
  inputs?: Record<string, any>
  graph?: Record<string, any>
  query?: string
  conversation_id?: string
  parent_message_id?: string
}

/** 同一个请求对象用于重发，新建对象表示一次新的运行。 */
function withRunRequestId(payload: LabRunRequest): LabRunRequest {
  payload.requestId ??= randomUUID()
  return payload
}

// 保存请求
export interface LabSaveRequest {
  userId: string
  taskId: string
  graphData?: any
}

// 步骤操作请求
export interface LabStepRequest {
  userId: string
  taskId: string
  graphData?: any
}

export interface TaskRuntimeMetrics {
  waiting: number
  running: number
  oldestWaitMs: number | null
}

// 教师端进度项（字段名对应后端 StudentWorkflowDTO）
export interface TeacherProgressItem {
  userId: string
  taskId: string
  status: string  // NOT_STARTED / IN_PROGRESS / SUBMITTED
  lastRunId: string | null
}

export interface TeacherSubmission {
  submittedRunId: string
  userId: string
  taskId: string
  mode: 'standard' | 'experiment'
  submittedAt: string | null
  evaluationStatus?: EvaluationStatus | null
}

export interface TeacherSubmissionDetail extends TeacherSubmission {
  previousSubmittedRunId?: string | null
  graphData: Record<string, unknown> | null
  taskVersionId: string | null
  finishedAt: string | null
  status: string
  workflowMode: string | null
  auditDelivered: boolean
  trace: ExecutionTrace | null
  terminalOutputs: unknown
}

export type EvaluationStatus = 'DISABLED' | 'NOT_SUBMITTED' | 'PENDING' | 'RUNNING' | 'PASSED' | 'FAILED' | 'ERROR'

export interface EvaluationCheck {
  code: string
  label?: string
  status: 'PASSED' | 'FAILED' | 'ERROR'
  message: string
}

export interface EvaluationResult {
  kind?: 'MEETING_NOTES' | 'KNOWLEDGE_QA' | 'GENERIC'
  status: EvaluationStatus
  submittedRunId?: string
  checks?: EvaluationCheck[]
  reason?: string
  passedCases?: number
  totalCases?: number
  studentFeedback?: string
}

export interface EvaluationCaseResult {
  name: string
  status: 'PASSED' | 'FAILED' | 'ERROR'
  /** 由服务端核验评分材料后决定。只在教师查看异常答卷时使用。 */
  retryMode?: 'GRADE' | 'RUN' | 'UNAVAILABLE'
  inputs: Record<string, string>
  output?: string | null
  checks?: EvaluationCheck[]
  evidence?: Array<{ citation?: string | null; text: string }>
  judgments?: EvaluationJudgment[]
  referenceCitation?: string | null
  referenceText?: string | null
  expectedFacts?: string | null
  reason?: string
}

export interface EvaluationJudgment {
  code: string
  label?: string
  criterion?: string
  referenceText?: string
  status: 'PASSED' | 'FAILED' | 'ERROR'
  message?: string
  evidence?: string | null
  confirmedStatus?: 'PASSED' | 'FAILED'
  overrideReason?: string
}

export interface TeacherEvaluationResult extends EvaluationResult {
  cases?: EvaluationCaseResult[]
  reviewReason?: string
}

export interface ExperimentTrial {
  taskId: string
  versionId: string
}

const authorTrial = '/lab/knowledge-qa/trials'
const experimentTrial = '/lab/experiment/knowledge-qa/trials'
function trialPath(experiment?: ExperimentTrial) {
  return experiment ? `${experimentTrial}/${encodeURIComponent(experiment.taskId)}/${encodeURIComponent(experiment.versionId)}` : authorTrial
}

export interface KnowledgeTrialRequest {
  requestId: string
  baseRunId?: string
  datasetId: string
  modelId: string
  question: string
  textTopK: number
  vectorTopK: number
  vectorWeight: number
  keep: number
  instruction: string
}

export type TrialStep = 'fullText' | 'semantic' | 'fusion' | 'answer'
export type TrialStepStatus = 'EXECUTED' | 'REUSED' | 'FAILED' | 'UNSUPPORTED' | 'BUSY' | 'UNKNOWN' | 'BLOCKED'

export interface KnowledgeTrialResult {
  runId: string
  baseRunId?: string | null
  steps: Partial<Record<TrialStep, { status: TrialStepStatus; elapsedMillis: number }>>
  evidence: Array<{
    passage: { datasetId: string; documentId: string; segmentId: string; text: string }
    textRank?: number | null
    vectorRank?: number | null
  }>
  answer?: string | null
}

/**
 * 统一的 Lab API（替代 standardTrainingApi + studentWorkflowApi）
 * 通过 mode 参数区分 standard / experiment
 */
export function createLabApi(exam?: { id: string; taskId: string }) {
  // 在编辑器创建时绑定考试范围，切换页面后晚到的保存仍指向原答卷。
  const work = exam ? `/lab/tests/${exam.id}/work/${exam.taskId}` : '/lab'
  return {
  resumeConversation: (mode: 'standard' | 'experiment', taskId: string, id: string) =>
    request.get<unknown, ConversationSnapshot>(`/lab/${mode}/conversations/${encodeURIComponent(id)}`,
      { params: { taskId }, silentError: true }),

  getWorkflowCapabilities: () =>
    request.get<unknown, WorkflowCapabilities>('/lab/workflow/capabilities', { silentError: true }),

  getTaskRuntimeMetrics: (taskId: string, signal: AbortSignal) =>
    request.get<unknown, TaskRuntimeMetrics>(`/lab/tasks/${taskId}/runtime-metrics`, { signal, silentError: true }),

  // ========== 视图与状态 ==========

  /**
   * 获取视图（standard 模式）
   */
  getView: (userId: string, taskId: string) => {
    return request.get<any, StandardTrainingView>(`${work}/standard/view?userId=${userId}&taskId=${taskId}`)
  },

  /**
   * 批量获取视图（standard 模式）
   */
  getViewBatch: (userId: string, taskIds: string[]) => {
    return request.post<any, Record<string, { currentStepIndex: number; totalSteps: number; status: string; protocolOutdated?: boolean }>>('/lab/standard/view/batch', { userId, taskIds })
  },

  /**
   * 获取或创建工作流（两模式通用）
   */
  getOrCreateWorkflow: (userId: string, taskId: string, mode: 'standard' | 'experiment') => {
    return request.get<any, LabState>(`${work}/${mode}/workflow?userId=${userId}&taskId=${taskId}`)
  },

  /**
   * 保存工作流（两模式通用）
   */
  saveWorkflow: (payload: LabSaveRequest, mode: 'standard' | 'experiment') => {
    return request.post<any, LabState>(`${work}/${mode}/workflow`, payload)
  },

  /**
   * 删除工作流（experiment 模式）
   */
  deleteWorkflow: (id: string, mode: 'standard' | 'experiment') => {
    return request.delete<any, void>(`/lab/${mode}/workflow/${id}`)
  },

  /**
   * 重置状态（两模式通用）
   */
  resetState: (userId: string, taskId: string, mode: 'standard' | 'experiment') => {
    return request.post(`${work}/${mode}/reset?userId=${userId}&taskId=${taskId}`)
  },

  // ========== 执行 ==========

  /**
   * 预检（两模式通用）
   */
  getRunPreflight: (userId: string, mode: 'standard' | 'experiment' = 'standard') => {
    return request.get<any, { running: boolean }>(`/lab/${mode}/run/preflight?userId=${userId}`)
  },

  /**
   * 流式执行（两模式通用）
   * @param signal AbortController signal for cancellation
   */
  executeStream: (
    payload: LabRunRequest,
    mode: 'standard' | 'experiment',
    onMessage?: (msg: string) => void,
    onError?: (err: any) => void,
    onComplete?: () => void,
    signal?: AbortSignal
  ) => {
    return sseRequest(
      `${work}/${mode}/execute/stream`,
      { body: JSON.stringify(withRunRequestId(payload)), signal },
      onMessage,
      onError,
      onComplete
    )
  },

  /**
   * 聊天流式执行（两模式通用）
   * @param signal AbortController signal for cancellation
   */
  executeChatStream: (
    payload: LabRunRequest,
    mode: 'standard' | 'experiment',
    onMessage?: (msg: string) => void,
    onError?: (err: any) => void,
    onComplete?: () => void,
    signal?: AbortSignal
  ) => {
    return sseRequest(
      `${work}/${mode}/execute/chat/stream`,
      { body: JSON.stringify(withRunRequestId(payload)), signal },
      onMessage,
      onError,
      onComplete
    )
  },

  /**
   * 阻塞执行（experiment 模式）
   */
  execute: (payload: LabRunRequest, mode: 'standard' | 'experiment') => {
    return request.post<any, LabState>(`${work}/${mode}/execute`, withRunRequestId(payload))
  },

  /**
   * 停止运行
   */
  stopRun: (runId: string, mode: 'standard' | 'experiment') => {
    return request.post<any, { status: string; stopRequested: boolean; stopCommandAccepted: boolean }>(`/lab/${mode}/runs/${runId}/stop`)
  },
  getRun: (runId: string, mode: 'standard' | 'experiment') => {
    return request.get<any, { status: string; auditDelivered: boolean; stopRequested: boolean; stopCommandAccepted: boolean }>(`/lab/${mode}/runs/${runId}`)
  },

  /**
   * 上传文件
   */
  uploadFile: (userId: string, taskId: string, file: File, mode: 'standard' | 'experiment') => {
    const form = new FormData()
    form.append('file', file)
    form.append('userId', userId)
    form.append('taskId', taskId)
    return request.post<any, { id: string }>(`${work}/${mode}/run/upload-file`, form)
  },

  /**
   * 获取应用信息
   */
  getAppInfo: (taskId: string, mode: 'standard' | 'experiment') => {
    return request.get<any, { info: Record<string, any>; site: Record<string, any> }>(`${work}/${mode}/app-info?taskId=${taskId}`)
  },

  // ========== 标准模式特有 ==========

  /**
   * 校验当前步骤（两模式通用）
   */
  validateStep: (payload: LabStepRequest, mode: 'standard' | 'experiment') => {
    return request.post<any, StepValidationResult>(`${work}/${mode}/step/validate`, payload)
  },

  /**
   * 完成当前步骤（两模式通用）
   */
  completeStep: (payload: LabStepRequest, mode: 'standard' | 'experiment') => {
    return request.post<any, LabState>(`${work}/${mode}/step/complete`, payload)
  },

  /**
   * 提交任务（两模式通用）
   */
  submitTask: (taskId: string, mode: 'standard' | 'experiment', graph: Record<string, unknown>) => {
    return request.post(`${work}/${mode}/submit`, graph, { params: { taskId } })
  },

  getMySubmissionEvaluation: (id: string, signal: AbortSignal) =>
    request.get<unknown, EvaluationResult>(`/lab/me/submissions/${id}/evaluation`, { signal, sensitive: true, silentError: true }),

  getStandardEvaluation: (taskId: string, signal?: AbortSignal) =>
    request.get<unknown, EvaluationResult>(`${work}/standard/evaluation`, {
      params: { taskId }, signal, sensitive: true, silentError: true
    }),

  // ========== 实验模式特有 ==========

  /**
   * 列表（experiment 模式）
   */
  listWorkflows: (userId?: string, taskId?: string) => {
    let url = '/lab/experiment/list'
    const params: Record<string, string> = {}
    if (userId) params.userId = userId
    if (taskId) params.taskId = taskId
    return request.get<any, StudentWorkflow[]>(url, { params })
  },

  /**
   * 按 ID 获取（experiment 模式）
   */
  getWorkflowById: (id: string) => {
    return request.get<any, LabState>(`/lab/experiment/workflow/by-id/${id}`)
  },

  /**
   * 获取执行结果（experiment 模式）
   */
  getExecutionResult: (id: string) => {
    return request.get<any, any>(`/lab/experiment/execution-result/${id}`)
  },

  /** 教师端：读取学生在标准演练和自由实验中的进度。 */
  getTeacherProgressList: async (params?: { taskId?: string }) => {
    const [standard, experiment] = await Promise.all([
      request.get<any, TeacherProgressItem[]>('/lab/standard/list', { params }),
      request.get<any, TeacherProgressItem[]>('/lab/experiment/list', { params })
    ])
    return [...(standard ?? []), ...(experiment ?? [])]
  },

  /** 交卷记录独立于当前进度，重置后仍可从列表进入。 */
  getTeacherSubmissions: (params?: { taskId?: string }) => {
    return request.get<unknown, TeacherSubmission[]>('/lab/submissions', { params })
  },

  getTeacherSubmissionDetail: (submittedRunId: string, signal: AbortSignal) => {
    return request.get<unknown, TeacherSubmissionDetail>(`/lab/submissions/${submittedRunId}`, { signal, silentError: true })
  },

  getTeacherEvaluation: (submittedRunId: string, signal?: AbortSignal) =>
    request.get<unknown, TeacherEvaluationResult>(`/lab/submissions/${submittedRunId}/evaluation`, {
      signal, sensitive: true, silentError: true
    }),

  retryEvaluationCase: (submittedRunId: string, caseIndex: number, signal?: AbortSignal) =>
    request.post<unknown, TeacherEvaluationResult>(`/lab/submissions/${submittedRunId}/evaluation/cases/${caseIndex}/retry`, undefined, {
      signal, sensitive: true, silentError: true
    }),

  knowledgeTrialsEnabled: (signal?: AbortSignal, experiment = false) =>
    request.get<unknown, boolean>(`${experiment ? experimentTrial : authorTrial}/enabled`, { signal, silentError: true }),

  runKnowledgeTrial: (input: KnowledgeTrialRequest, signal: AbortSignal, experiment?: ExperimentTrial) =>
    request.post<unknown, KnowledgeTrialResult>(trialPath(experiment), input, {
      signal, sensitive: true, silentError: true, timeout: 120_000
    }),

  resumeKnowledgeTrial: (input: KnowledgeTrialRequest, signal: AbortSignal, experiment?: ExperimentTrial) =>
    request.post<unknown, KnowledgeTrialResult>(`${trialPath(experiment)}/resume`, input, {
      signal, sensitive: true, silentError: true, timeout: 120_000
    }),

  lookupKnowledgeTrial: (input: KnowledgeTrialRequest, signal: AbortSignal, experiment?: ExperimentTrial) =>
    request.post<unknown, KnowledgeTrialResult>(`${trialPath(experiment)}/result`, input, {
      signal, sensitive: true, silentError: true
    }),

  previewMeetingNotesEvaluation: (graph: Record<string, unknown>, testCase: MeetingNotesGradingCase, signal?: AbortSignal) =>
    request.post<unknown, EvaluationCaseResult>('/lab/meeting-notes-evaluation/preview', { graph, testCase }, {
      signal, sensitive: true, silentError: true, timeout: 55_000
    }),

  previewGenericEvaluation: (taskId: string, draft: {
    datasetId?: string | null; judgeModelId?: string | null; testCase: GenericGradingCase; practice?: import('@/types/Practice').PracticeSettings | null; useTemplate?: boolean
  }, signal: AbortSignal) =>
    request.post<unknown, EvaluationCaseResult>(`/lab/generic-grading/${taskId}/preview`, draft, {
      signal, sensitive: true, silentError: true, timeout: 145_000
    })
}

}

const labApi = createLabApi()
export default labApi
