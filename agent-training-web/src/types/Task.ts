import type { StandardStepProtocol } from './StandardTraining'

/** 任务建议测试用例（编排后测试用） */
export interface TaskTestCase {
  /** 新格式：变量名 -> 建议输入值 的 Map；旧格式：单个变量名字符串 */
  question: Record<string, string> | string
  /** 与该组输入对应的预期输出/参考答案 */
  hint?: string
}

/** 一组建议测试：一组输入（各变量对应一个值）+ 一个预期输出 */
export interface TaskTestCaseGroup {
  /** 变量名 -> 建议输入值 */
  inputs: Record<string, string>
  /** 与这组输入对应的预期输出 */
  expectedOutput: string
  /** 对话工作流专用：建议测试的用户输入内容（即当轮对话 query），学生端填入聊天输入框 */
  query?: string
}

export interface Task {
  id: string
  practiceCode?: string | null
  practice?: import('./Practice').PracticeProblem | null
  name: string
  description?: string
  standardStepProtocol?: StandardStepProtocol | null
  referenceGraph?: any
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
  templateGraph?: any
  /** 预期输出或参考答案说明 */
  expectedOutput?: string
  publishedVersionId?: string | null
  publishStatus?: string
  publishedAt?: string
  workflowMode: 'workflow' | 'chat'
  /** 建议测试用例（编排后测试用） */
  testCases?: TaskTestCase[]
  /** 多组建议测试：每组为「一组输入 + 一个预期输出」（优先于 testCases + expectedOutput） */
  testCaseGroups?: TaskTestCaseGroup[]
}
