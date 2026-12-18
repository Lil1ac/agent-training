export interface StudentWorkflow {
  id: string
  userId: string
  taskId: string
  taskVersionId?: string | null
  name: string
  graphData: Record<string, any> // 来自后端的 Map<String, Object>
  completedSteps?: string[] // 已完成的步骤 stepId
  hash?: string
  status?: string
  createdAt?: string
  updatedAt?: string
}
