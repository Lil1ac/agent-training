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
}
