import request from '@/utils/request'
import type { StandardStepProtocol, Task, TaskTestCase } from '@/api/types'

export interface TaskListPageResult {
  items: Task[]
  total: number
  page: number
  pageSize: number
}

export interface TaskConfigPreview {
  draft: {
    schemaVersion: 1
    name: string
    mode: 'workflow' | 'chat'
    description?: string
    difficulty?: string
    tags?: string[]
    taskType?: string
    templateGraph: Record<string, unknown>
    answerGraph?: Record<string, unknown> | null
    standardStepProtocol?: Pick<StandardStepProtocol, 'steps'> | null
    testCases?: TaskTestCase[]
  }
  warnings: string[]
}

export interface MeetingNotesGradingCase {
  name: string
  topic: string
  decisions: string
  actions: string
}

export interface MeetingNotesGradingConfig {
  enabled: boolean
  cases: MeetingNotesGradingCase[]
}

export interface KnowledgeQaGradingCase {
  name: string
  question: string
  expectedFacts: string
  referenceText: string
  citation: string | null
}

export interface KnowledgeQaGradingConfig {
  enabled: boolean
  datasetId: string | null
  judgeModelId: string | null
  cases: KnowledgeQaGradingCase[]
}

export type GenericGradingCheckType = 'FIELD_TYPE' | 'EQUALS' | 'JSON_EQUALS' | 'EXCLUDES' | 'IN_SET' | 'CONTAINS' | 'RETRIEVED' | 'CITATION' | 'SEMANTIC' | 'TRAJECTORY' | 'LIVE_RESULT'
export type GradingPrimitive = string | number | boolean | null

export interface TrajectoryAction {
  tool: string
  arguments: Record<string, string | string[] | number | boolean>
  response?: string
  cite?: string
}
export interface TrajectoryRule {
  agentId: string
  paths: TrajectoryAction[][]
  maxCalls?: number
  maxTokens?: number
}

export interface GenericGradingCheck {
  id: string
  label: string
  type: GenericGradingCheckType
  output?: string | null
  path?: string | null
  outputFormat?: 'TEXT' | 'JSON' | null
  valueType?: 'STRING' | 'NUMBER' | 'BOOLEAN' | 'ARRAY' | 'OBJECT' | 'STRING_ARRAY' | null
  expected?: GradingPrimitive | TrajectoryRule | GradingPrimitive[] | Record<string, unknown>
  values?: GradingPrimitive[] | null
  criterion?: string | null
  retrievalNodeId?: string | null
  citation?: string | null
  referenceText?: string | null
}

export interface PracticeScenario {
  kind: 'stock' | 'room' | 'order' | 'travel' | 'lookup'
  target: string
  rows: { key: string; value: string; place?: string; time?: string }[]
  format?: 'count'
  evidence: boolean
}

export interface GenericGradingCase {
  dialogue?:Array<{question:string;expected?:string|null}>|null
  scenario?: PracticeScenario | null
  sample?: string | null
  weight?: number | null
  action?: string | null
  exactTools?: number | null
  name: string
  inputs: Record<string, string>
  checks: GenericGradingCheck[]
}

export interface GenericGradingConfig {
  practice?: import('@/types/Practice').PracticeSettings | null
  enabled: boolean
  datasetId?: string | null
  judgeModelId?: string | null
  cases: GenericGradingCase[]
}

const taskManageApi = {
  listAll: async () => {
    return request.get<any, Task[]>('/task/manage/list')
  },
  listPage: async (params: { page: number; pageSize: number; keyword?: string }) => {
    return request.get<any, TaskListPageResult>('/task/manage/list-page', { params })
  },
  getById: async (id: string) => {
    return request.get<any, Task>(`/task/manage/${id}`)
  },
  delete: async (id: string) => {
    return request.delete<void>(`/task/manage/${id}`)
  },
  fromGraph: async (payload: { name: string; mode: string; graph: Record<string, unknown> }) => {
    return request.post<any, Task>('/task/manage/from-graph', payload)
  },
  getMeetingNotesExample: (signal?: AbortSignal) =>
    request.get<unknown, Record<string, unknown>>('/task/manage/config/examples/meeting-notes', { signal, silentError: true }),
  previewConfig: (payload: Record<string, unknown>, signal?: AbortSignal) =>
    request.post<unknown, TaskConfigPreview>('/task/manage/config/preview', payload, { signal, sensitive: true, silentError: true }),
  generateConfig: (requirement: string, modelId?: string, signal?: AbortSignal) =>
    request.post<unknown, TaskConfigPreview>('/task/manage/config/generate', { requirement, modelId }, {
      signal, timeout: 58_000, sensitive: true, silentError: true
    }),
  createFromConfig: (payload: Record<string, unknown>) =>
    request.post<unknown, Task>('/task/manage/config', payload, { sensitive: true, silentError: true }),
  update: async (id: string, task: Partial<Task>) => {
    return request.put<any, Task>(`/task/manage/${id}`, task)
  },
  getMeetingNotesGrading: (taskId: string, signal?: AbortSignal) =>
    request.get<unknown, MeetingNotesGradingConfig>(`/task/manage/${taskId}/grading`, {
      signal, sensitive: true, silentError: true
    }),
  saveMeetingNotesGrading: (taskId: string, config: MeetingNotesGradingConfig) =>
    request.put<unknown, MeetingNotesGradingConfig>(`/task/manage/${taskId}/grading`, config, {
      sensitive: true, silentError: true
    }),
  getKnowledgeQaGrading: (taskId: string, signal?: AbortSignal) =>
    request.get<unknown, KnowledgeQaGradingConfig>(`/task/manage/${taskId}/knowledge-qa-grading`, {
      signal, sensitive: true, silentError: true
    }),
  saveKnowledgeQaGrading: (taskId: string, config: KnowledgeQaGradingConfig) =>
    request.put<unknown, KnowledgeQaGradingConfig>(`/task/manage/${taskId}/knowledge-qa-grading`, config, {
      sensitive: true, silentError: true
    }),
  getGenericGrading: (taskId: string, signal?: AbortSignal) =>
    request.get<unknown, GenericGradingConfig>(`/task/manage/${taskId}/generic-grading`, {
      signal, sensitive: true, silentError: true
    }),
  saveGenericGrading: (taskId: string, config: GenericGradingConfig) =>
    request.put<unknown, GenericGradingConfig>(`/task/manage/${taskId}/generic-grading`, config, {
      sensitive: true, silentError: true
    }),
  publish: async (id: string) => {
    return request.post<any, Task>(`/task/manage/${id}/publish`, {})
  },
  unpublish: async (id: string) => {
    return request.post<any, Task>(`/task/manage/${id}/unpublish`, {})
  },
  /** 更新发布任务的展示顺序（拖拽排序后传入有序的 taskId 数组） */
  updateOrder: async (taskIds: string[]) => {
    return request.put<void>('/task/manage/order', taskIds)
  }
}

export default taskManageApi
