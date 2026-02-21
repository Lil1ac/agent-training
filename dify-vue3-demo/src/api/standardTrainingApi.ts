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

export interface RunStandardRequest {
  userId: string
  taskId: string
  inputs: Record<string, any>
}

export interface StopRunRequest {
  userId: string
  taskId: string
  difyTaskId: string
}

const standardTrainingApi = {
  getView: (userId: string, taskId: string) => {
    return request.get<any, StandardTrainingView>(`/standard-training/view?userId=${userId}&taskId=${taskId}`)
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
  }
}

export default standardTrainingApi
