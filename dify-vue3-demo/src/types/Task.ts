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
  /** 难度：简单、中等、困难 */
  difficulty?: string
  /** 任务标签，如：循环、对话、工具调用。多选，首页按 tag 分组 */
  tags?: string[]
  /** 显示顺序，数值越小越靠前 */
  sortOrder?: number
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
  /** 简单、中等、困难 */
  difficulty?: string
  /** 多选 tag：循环、对话、工具调用 等 */
  tags?: string[]
  sortOrder?: number
}
