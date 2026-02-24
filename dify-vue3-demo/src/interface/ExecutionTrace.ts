export interface ExecutionTrace {
  id: string
  userId: string
  taskId: string
  workflowId: string
  executionId?: string
  runId?: string
  status: string
  inputs?: any
  outputs?: any
  parsedLogs?: any
  durationMs?: number
  createdAt?: string
  updatedAt?: string
  /** 执行模式：STANDARD | EXPERIMENT */
  executionMode?: string
  /** 结果评价：satisfied | unsatisfied */
  feedback?: string | null
}
