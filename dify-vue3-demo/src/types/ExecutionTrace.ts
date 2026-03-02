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
  /** 聊天工作流：会话 ID，同会话多轮共用一个 conversation_id，用于运行记录按会话合并 */
  conversationId?: string | null
}

/** 从 trace.parsedLogs 解析出的单步（node_started / node_finished），与 Dify workflow 事件对齐 */
export interface ParsedStep {
  event?: string
  node_id?: string
  node_type?: string
  title?: string
  index?: number
  status?: string
  elapsed_time?: number
  inputs?: Record<string, unknown>
  /** 节点执行过程数据，如 LLM 的 prompts 数组 */
  process_data?: Record<string, unknown>
  outputs?: Record<string, unknown>
  execution_metadata?: Record<string, unknown>
}

/** 底部执行流中合并后的节点视图（流式 step 合并为 node_started + node_finished） */
export interface MergedNode {
  nodeId: string
  title: string
  nodeType: string
  event: 'node_started' | 'node_finished'
  id?: string
  index?: number
  predecessor_node_id?: string
  status?: string
  elapsed_time?: number
  error?: string
  created_at?: number
  inputs?: Record<string, unknown>
  process_data?: Record<string, unknown>
  outputs?: Record<string, unknown>
  execution_metadata?: Record<string, unknown>
}
