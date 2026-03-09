import type { TaskTestCase, TaskTestCaseGroup } from './Task'

/** 按 ID：边的 source/target 节点 ID */
export interface StandardConnectRule {
  sourceNodeId?: string
  targetNodeId?: string
}

export interface StandardStepPolicy {
  allowMoveNode?: boolean
  allowDeleteNode?: boolean
  /** 本步可编辑的节点 ID 列表 */
  allowEditNodeIds?: string[]
  /** 本步为「添加节点」时，要添加的节点在答案图中的 ID */
  targetNodeId?: string
  allowConnect?: StandardConnectRule[]
  /** 按 nodeId 的可编辑字段路径 */
  editableFields?: Record<string, string[]>
}

export interface StandardStepValidator {
  type: string
  message?: string
  /** NODE_EXISTS 可选类型校验 */
  nodeType?: string
  fieldPath?: string
  equalsTo?: any
  /** 按 ID */
  nodeId?: string
  sourceNodeId?: string
  targetNodeId?: string
}

export interface StandardStep {
  stepId: string
  index: number
  title: string
  guide: string
  policy?: StandardStepPolicy
  validators?: StandardStepValidator[]
}

/** 实训 Hook 配置项 */
export interface HookConfigItem {
  type: string
  params?: Record<string, unknown>
}

export interface StandardStepProtocol {
  mode: 'STANDARD'
  taskId: string
  version: string
  steps: StandardStep[]
  /** 实训 Hook：执行前/后注入与质检 */
  hooks?: {
    pre?: HookConfigItem[]
    post?: HookConfigItem[]
  }
}

export interface StudentStandardState {
  id: string
  userId: string
  taskId: string
  /** 实训任务状态：NOT_STARTED | IN_PROGRESS | SUBMITTED */
  status?: string
  currentStepIndex: number
  completedSteps: string[]
  graphData: any
  protocolVersion: string
  createdAt?: string
  updatedAt?: string
}

export interface StepValidationError {
  code: string
  message: string
  nodeId?: string
  fieldPath?: string
  /** 节点类型，用于展示「请添加节点「LLM」」等 */
  nodeType?: string
  /** EDGE_EXISTS 时源/目标节点类型，用于展示「请连接「LLM」→「知识库检索」」 */
  sourceNodeType?: string
  targetNodeType?: string
}

export interface StepValidationResult {
  passed: boolean
  errors?: StepValidationError[]
}

export interface StandardTrainingView {
  taskId: string
  taskName: string
  taskDescription: string
  difficulty?: string
  protocol: StandardStepProtocol
  state: StudentStandardState
  parameters?: any
  taskGraphData?: any
  /** Dify 应用模式：workflow / advanced-chat，用于区分聊天工作流与普通工作流 */
  difyAppMode?: string
  /** 建议测试用例（编排后测试用） */
  testCases?: TaskTestCase[]
  /** 多组建议测试：每组一组输入 + 一个预期输出 */
  testCaseGroups?: TaskTestCaseGroup[]
  /** 任务级预期输出说明（单组兼容） */
  expectedOutput?: string
}
