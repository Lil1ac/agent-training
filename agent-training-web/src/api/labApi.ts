import request, { sseRequest } from '@/utils/request'
import type { StandardTrainingView, StudentStandardState, StepValidationResult, StudentWorkflow, ExecuteStudentWorkflowRequest, ExecuteChatWorkflowRequest } from './types'

// Lab 状态 DTO（与后端 LabStateDTO 对应）
export interface LabState {
  id: string
  userId: string
  taskId: string
  name?: string
  status?: string
  currentStepIndex?: number
  completedSteps?: string[]
  graphData?: any
  protocolVersion?: string
  lastRunId?: string
  mode?: 'standard' | 'experiment'
  createdAt?: string
  updatedAt?: string
}

// 统一的运行请求
export interface LabRunRequest {
  userId: string
  taskId: string
  inputs?: Record<string, any>
  graph?: Record<string, any>
  query?: string
  files?: any[]
  conversation_id?: string
  parent_message_id?: string
  environment_variables?: Array<{ id?: string; name: string; value_type?: string; value?: unknown; description?: string }>
  conversation_variables?: Array<{ id?: string; name: string; value_type?: string; value?: unknown; description?: string }>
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

// 教师端进度项（字段名对应后端 StudentWorkflowDTO）
export interface TeacherProgressItem {
  userId: string
  taskId: string
  status: string  // NOT_STARTED / IN_PROGRESS / SUBMITTED
  lastRunId: string | null
}

/**
 * 统一的 Lab API（替代 standardTrainingApi + studentWorkflowApi）
 * 通过 mode 参数区分 standard / experiment
 */
const labApi = {
  // ========== 视图与状态 ==========

  /**
   * 获取视图（standard 模式）
   */
  getView: (userId: string, taskId: string) => {
    return request.get<any, StandardTrainingView>(`/lab/standard/view?userId=${userId}&taskId=${taskId}`)
  },

  /**
   * 批量获取视图（standard 模式）
   */
  getViewBatch: (userId: string, taskIds: string[]) => {
    return request.post<any, Record<string, { currentStepIndex: number; totalSteps: number; status: string }>>('/lab/standard/view/batch', { userId, taskIds })
  },

  /**
   * 获取或创建工作流（两模式通用）
   */
  getOrCreateWorkflow: (userId: string, taskId: string, mode: 'standard' | 'experiment') => {
    return request.get<any, LabState>(`/lab/${mode}/workflow?userId=${userId}&taskId=${taskId}`)
  },

  /**
   * 保存工作流（两模式通用）
   */
  saveWorkflow: (payload: LabSaveRequest, mode: 'standard' | 'experiment') => {
    return request.post<any, LabState>(`/lab/${mode}/workflow`, payload)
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
    return request.post(`/lab/${mode}/reset?userId=${userId}&taskId=${taskId}`)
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
      `/lab/${mode}/execute/stream`,
      { body: JSON.stringify(payload), signal },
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
      `/lab/${mode}/execute/chat/stream`,
      { body: JSON.stringify(payload), signal },
      onMessage,
      onError,
      onComplete
    )
  },

  /**
   * 阻塞执行（experiment 模式）
   */
  execute: (payload: LabRunRequest, mode: 'standard' | 'experiment') => {
    return request.post<any, any>(`/lab/${mode}/execute`, payload)
  },

  /**
   * 停止运行
   */
  stopRun: (userId: string, taskId: string, difyTaskId: string, mode: 'standard' | 'experiment') => {
    return request.post(`/lab/${mode}/run/stop`, { userId, taskId, difyTaskId })
  },

  /**
   * 上传文件
   */
  uploadFile: (userId: string, taskId: string, file: File, mode: 'standard' | 'experiment') => {
    const form = new FormData()
    form.append('file', file)
    form.append('userId', userId)
    form.append('taskId', taskId)
    return request.post<any, { id: string }>(`/lab/${mode}/run/upload-file`, form)
  },

  /**
   * 获取应用信息
   */
  getAppInfo: (taskId: string, mode: 'standard' | 'experiment') => {
    return request.get<any, { info: Record<string, any>; site: Record<string, any> }>(`/lab/${mode}/app-info?taskId=${taskId}`)
  },

  // ========== 标准模式特有 ==========

  /**
   * 校验当前步骤（两模式通用）
   */
  validateStep: (payload: LabStepRequest, mode: 'standard' | 'experiment') => {
    return request.post<any, StepValidationResult>(`/lab/${mode}/step/validate`, payload)
  },

  /**
   * 完成当前步骤（两模式通用）
   */
  completeStep: (payload: LabStepRequest, mode: 'standard' | 'experiment') => {
    return request.post<any, LabState>(`/lab/${mode}/step/complete`, payload)
  },

  /**
   * 提交任务（两模式通用）
   */
  submitTask: (userId: string, taskId: string, mode: 'standard' | 'experiment') => {
    return request.post(`/lab/${mode}/submit`, null, { params: { userId, taskId } })
  },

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

  /**
   * 教师端：获取所有学生×任务进度列表（仅进度状态）
   */
  getTeacherProgressList: (params?: { taskId?: string }) => {
    return request.get<any, TeacherProgressItem[]>('/lab/experiment/list', { params })
  }
}

export default labApi
