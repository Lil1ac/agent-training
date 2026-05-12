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
  /** Bad Case 标记：logic_hallucination | retrieval_fail | format_error | timeout | other */
  badCaseTag?: string | null
  /** 聊天工作流：会话 ID，同会话多轮共用一个 conversation_id，用于运行记录按会话合并 */
  conversationId?: string | null
  /** 对比实验组 ID，同组两条记录相同 */
  comparisonGroupId?: string | null
  /** 预计算的输入预览文本（后端从 inputs 提取） */
  inputPreview?: string | null
  /** 预计算的输出预览文本（后端从 outputs 提取，用于聊天工作流对话记录展示） */
  outputPreview?: string | null
  /** 预计算的总 Token 数（后端从 outputs 提取） */
  totalTokens?: number | null
  /** 预计算的 runId 短版本（前8位） */
  runIdShort?: string | null
}

/** 从 trace.parsedLogs 解析出的单步（node_started / node_finished / loop_started），与 Dify workflow 事件对齐 */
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
  /** 节点执行过程数据，如 LLM 的 prompts 数组 */
  process_data?: Record<string, unknown>
  outputs?: Record<string, unknown>
  execution_metadata?: Record<string, unknown>
  /** 循环节点：所属循环 id（node_id 为 loop 的节点） */
  loop_id?: string
  /** 迭代容器：所属迭代 id */
  iteration_id?: string
  /** 迭代内第几轮（从 0 开始），来自 execution_metadata.iteration_index */
  iteration_index?: number
  /** 循环内第几轮（从 0 开始），来自 execution_metadata.loop_index */
  loop_index?: number
  /** 循环节点完成时的总轮数，来自 outputs.loop_round */
  loop_round?: number
}

/** 底部执行流中合并后的节点视图（流式 step 合并为 node_started + node_finished，含循环轮次） */
export interface MergedNode {
  nodeId: string
  title: string
  nodeType: string
  event: 'node_started' | 'node_finished' | 'loop_started'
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
  /** 循环内节点：所属循环 id */
  loop_id?: string
  /** 循环内节点：第几轮（从 0 开始） */
  loop_index?: number
  /** 循环节点完成时的总轮数 */
  loop_round?: number
  /** 迭代内节点：所属迭代 id */
  iteration_id?: string
  /** 迭代内节点：第几轮（从 0 开始） */
  iteration_index?: number
}
