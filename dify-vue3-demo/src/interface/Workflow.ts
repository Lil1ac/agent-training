export interface StudentWorkflow {
  id: string
  userId: string
  taskId: string
  name: string
  graphData: Record<string, any> // 来自后端的 Map<String, Object>
  completedSteps?: number[] // 已完成的步骤 Order
  appId?: string
  hash?: string
  status?: string
  createdAt?: string
  updatedAt?: string
}

export interface ExecuteStudentWorkflowRequest {
  workflowId?: string
  userId: string
  taskId: string
  appId?: string
  graph: any // 工作流图 JSON 对象
  inputs: Record<string, any>
}

export interface ExecuteWorkflowRequest {
  inputs: Record<string, any>
  query: string
  response_mode: 'streaming' | 'blocking'
  user: string
  conversation_id?: string
  files?: any[]
}
