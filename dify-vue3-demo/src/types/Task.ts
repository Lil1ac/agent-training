import type { StandardStepProtocol } from './StandardTraining'

/** 任务建议测试用例（编排后测试用） */
export interface TaskTestCase {
  question: string
  hint?: string
}

export interface Task {
  id: string
  name: string
  description: string
  // steps 字段已废弃：教学步骤统一使用 standardStepProtocol
  standardStepProtocol?: StandardStepProtocol | null
  difyGraph?: any
  difficulty?: string
  taskType?: string
  participantCount?: number
  avgTime?: number
  createdAt?: string
  updatedAt?: string
  // 新增字段
  templateGraph?: any
  difyAppId?: string
  difyApiKey?: string
  publishStatus?: string
  publishedAt?: string
  difyAppName?: string
  difyAppMode?: string
  difyGraphUpdatedAt?: string
  /** 建议测试用例（编排后测试用） */
  testCases?: TaskTestCase[]
}

export interface CreateTaskRequest {
  name: string
  description: string
  steps: string
  answer?: string
  difficulty?: string
}
