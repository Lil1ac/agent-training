import request, { sseRequest } from '@/utils/request'
import type { StandardTrainingView, StudentStandardState, StepValidationResult } from './types'

export interface SaveStandardGraphRequest {
  userId: string
  taskId: string
  graphData: any
}

export interface StepActionRequest {
  userId: string
  taskId: string
  graphData?: any
}

/** 与后端 StandardRunPreflightDTO 一致 */
export interface StandardRunPreflight {
  running: boolean
}

export interface RunStandardRequest {
  userId: string
  taskId: string
  inputs: Record<string, any>
  /** 聊天工作流：用户输入消息 */
  query?: string
  /** 聊天工作流：会话 ID */
  conversation_id?: string
  /** 聊天工作流：父消息 ID */
  parent_message_id?: string
  /** 聊天工作流：全局变量列表（含当前值），运行前同步到 Dify */
  conversation_variables?: Array<{ id?: string; name: string; value_type?: string; value?: string; description?: string }>
}

export interface StopRunRequest {
  userId: string
  taskId: string
  difyTaskId: string
}

export interface RunDebugRequest {
  userId: string
  taskId: string
  inputs: Record<string, any>
  breakpoints: string[]
}

export interface DebugStateResponse {
  sessionId: string
  state: string
  currentNodeId?: string
  breakpoints?: string[]
}

export interface ResumeDebugRequest {
  sessionId: string
}

const standardTrainingApi = {
  getView: (userId: string, taskId: string) => {
    return request.get<any, StandardTrainingView>(`/standard-training/view?userId=${userId}&taskId=${taskId}`)
  },

  /** 发起 SSE 前先调用：running=true 时不应再 POST /run/stream，避免重复执行与 500 */
  getRunPreflight: (userId: string) => {
    return request.get<any, StandardRunPreflight>(`/standard-training/run/preflight?userId=${userId}`)
  },

  saveGraph: (payload: SaveStandardGraphRequest) => {
    return request.post<any, StudentStandardState>('/standard-training/state/save-graph', payload)
  },

  validateCurrentStep: (payload: StepActionRequest) => {
    return request.post<any, StepValidationResult>('/standard-training/step/validate', payload)
  },

  completeCurrentStep: (payload: StepActionRequest) => {
    return request.post<any, StudentStandardState>('/standard-training/step/complete', payload)
  },

  submitTask: (payload: { userId: string; taskId: string }) => {
    return request.post('/standard-training/state/submit', payload)
  },

  runStandardStream: (
    payload: RunStandardRequest,
    onMessage?: (msg: string) => void,
    onError?: (err: any) => void,
    onComplete?: () => void
  ) => {
    return sseRequest(
      '/standard-training/run/stream',
      {
        body: JSON.stringify(payload)
      },
      onMessage,
      onError,
      onComplete
    )
  },

  runDebugStream: (
    payload: RunDebugRequest,
    onMessage?: (msg: string) => void,
    onError?: (err: any) => void,
    onComplete?: () => void
  ) => {
    return sseRequest(
      '/standard-training/run/debug-stream',
      { body: JSON.stringify(payload) },
      onMessage,
      onError,
      onComplete
    )
  },

  getDebugState: (sessionId: string) => {
    return request.get<any, DebugStateResponse>(`/standard-training/run/debug-state?sessionId=${sessionId}`)
  },

  resumeDebug: (payload: ResumeDebugRequest) => {
    return request.post('/standard-training/run/resume', payload)
  },

  /** 只运行下一个节点：从暂停恢复，执行完下一个节点后再次暂停。结果通过当前调试 SSE 连接推送，多实例部署需会话保持。 */
  stepNextDebug: (payload: ResumeDebugRequest, timeoutMs = 8000) => {
    return request.post('/standard-training/run/step-next', payload, { timeout: timeoutMs })
  },

  stopRun: (payload: StopRunRequest) => {
    return request.post('/standard-training/run/stop', payload)
  },

  uploadFile: (userId: string, taskId: string, file: File) => {
    const form = new FormData()
    form.append('file', file)
    form.append('userId', userId)
    form.append('taskId', taskId)
    return request.post<any, { id: string }>('/standard-training/run/upload-file', form)
  },

  getAppInfo: (taskId: string) => {
    return request.get<any, { info: Record<string, any>; site: Record<string, any> }>(`/standard-training/app-info?taskId=${taskId}`)
  },

  resetState: (userId: string, taskId: string) => {
    return request.post('/standard-training/reset', { userId, taskId })
  },

  listSnapshots: (traceId: string) => {
    return request.get<any, ExecutionSnapshotDTO[]>(`/standard-training/snapshots?traceId=${traceId}`)
  },

  runShadowStream: (
    payload: ShadowRunRequest,
    onMessage?: (msg: string) => void,
    onError?: (err: any) => void,
    onComplete?: () => void
  ) => {
    return sseRequest(
      '/standard-training/run/shadow-stream',
      { body: JSON.stringify(payload) },
      onMessage,
      onError,
      onComplete
    )
  },

  rollbackStream: (
    payload: RollbackRequest,
    onMessage?: (msg: string) => void,
    onError?: (err: any) => void,
    onComplete?: () => void
  ) => {
    return sseRequest(
      '/standard-training/run/rollback-stream',
      { body: JSON.stringify(payload) },
      onMessage,
      onError,
      onComplete
    )
  }
}

export interface ExecutionSnapshotDTO {
  id: string
  executionTraceId: string
  userId: string
  taskId: string
  nodeId: string
  nodeIndex: number
  snapshotData?: { inputs?: Record<string, any>; outputs?: Record<string, any> }
  createdAt?: string
}

export interface ShadowRunRequest {
  userId: string
  taskId: string
  variantInputs: Record<string, any>[]
}

export interface RollbackRequest {
  userId: string
  taskId: string
  traceId: string
  nodeId: string
  modifiedInputs?: Record<string, any>
}

export default standardTrainingApi
