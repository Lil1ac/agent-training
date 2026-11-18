export interface StudentWorkflow {
  id: string
  userId: string
  taskId: string
  taskVersionId?: string | null
  name: string
  graphData: Record<string, any> // 来自后端的 Map<String, Object>
  completedSteps?: string[] // 已完成的步骤 stepId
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

/** 对话工作流（多轮）执行请求，用于 POST /api/lab/{mode}/run/chat/stream。query/files 为聊天自带输入，在 Dify DSL 中即 sys.query、sys.files，仅通过顶层传入、不放入 inputs。 */
export interface ExecuteChatWorkflowRequest {
  workflowId?: string
  userId: string
  taskId: string
  appId?: string
  graph: any
  /** 用户当轮输入，对应 Dify 工作流内 sys.query */
  query?: string
  inputs?: Record<string, any>
  /** 附件列表，对应 Dify 工作流内 sys.files */
  files?: any[]
  conversation_id?: string
  parent_message_id?: string
}

export interface ExecuteWorkflowRequest {
  inputs: Record<string, any>
  query: string
  response_mode: 'streaming' | 'blocking'
  user: string
  conversation_id?: string
  files?: any[]
}
