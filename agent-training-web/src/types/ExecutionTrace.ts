export interface ExecutionTrace {
  id: string
  userId: string
  taskId: string
  taskVersionId?: string | null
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
  /** 聊天工作流：会话 ID，同会话多轮共用一个 conversation_id，用于运行记录按会话合并 */
  conversationId?: string | null
  /** 预计算的输入预览文本（后端从 inputs 提取） */
  inputPreview?: string | null
  /** 预计算的输出预览文本（后端从 outputs 提取，用于聊天工作流对话记录展示） */
  outputPreview?: string | null
  /** 预计算的总 Token 数（后端从 outputs 提取） */
  totalTokens?: number | null
  /** 预计算的 runId 短版本（前8位） */
  runIdShort?: string | null
}

/** 从运行审计中解析出的单个节点事件。 */
export interface ParsedStep {
  event?: string
  node_id?: string
  node_type?: string
  title?: string
  index?: number
  status?: string
  /** 节点或工作流失败时的错误信息 */
  error?: string
  elapsed_time?: number
  inputs?: Record<string, unknown>
  outputs?: Record<string, unknown>
  execution_metadata?: Record<string, unknown>
}
