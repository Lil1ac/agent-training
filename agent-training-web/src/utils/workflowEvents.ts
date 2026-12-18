/** 运行单和节点事件由 Lab 写入，标准演练与自由实验使用相同协议。 */
import type { LogEntry } from '@/components/experiment-analysis/composables/useExecutionLogEntries'
import { workflowErrorToChinese } from './workflowErrorI18n.ts'

export type LogType = 'info' | 'success' | 'error' | 'warning'

/** 传输层按顺序同步分发事件；忽略无效 JSON，不吞掉事件处理器本身的错误。 */
export function parseWorkflowStreamData(data: string, onEvent: (event: any) => void): void {
  let event: unknown
  try {
    event = JSON.parse(data)
  } catch {
    return
  }
  onEvent(event)
}

interface WorkflowEvent {
  event: string
  data?: Record<string, any>
  message?: string
}

export interface WorkflowOutputField {
  name: string
  value: string
}

interface WorkflowEventHandlers {
  pushEntry: (entry: LogEntry) => void
  appendLog: (message: string, logType?: LogType) => void
  onText?: (text: string) => void
  onOutputFields?: (items: WorkflowOutputField[]) => void
  onFinished?: (status: string, error?: string) => void
  onChatTurn?: (conversationId: string, messageId: string) => void
}

export function processWorkflowEvent(payload: WorkflowEvent, handlers: WorkflowEventHandlers): void {
  const { pushEntry, appendLog } = handlers
  const { event, data = {} } = payload
  if (event === 'workflow_started') {
    pushEntry({ type: 'step', step: { event, at: data.created_at } })
    appendLog('工作流已启动', 'info')
    return
  }
  if (event === 'node_started' || event === 'node_finished') {
    pushEntry({ type: 'step', step: { ...data, event, at: data.created_at } })
    return
  }
  if (event === 'error') {
    appendLog(workflowErrorToChinese(payload.message || data.message || '执行失败'), 'error')
    return
  }
  if (event !== 'workflow_finished') return

  const status = String(data.status ?? 'unknown').toLowerCase()
  const error = data.error == null ? undefined : String(data.error)
  pushEntry({ type: 'step', step: { event, status, error, total_tokens: data.total_tokens, at: data.finished_at ?? Date.now() / 1000 } })
  handlers.onFinished?.(status, error)
  if (status !== 'succeeded') {
    if (status === 'failed') appendLog(workflowErrorToChinese(error), 'error')
    else if (status === 'stopped') appendLog(data.reason === 'queue_cancelled' ? '已取消排队' : '已确认停止', 'info')
    else appendLog('运行结果待核对，请查看运行记录', 'warning')
    return
  }

  appendLog(data.base_run_id ? `增量试跑完成，复用 ${data.reused_nodes ?? 0} 个节点实例` : '工作流执行完成', 'success')
  // 只有成功的一轮同时给出会话和父消息，才允许客户端继续该对话。
  if (data.conversation_id && data.message_id) handlers.onChatTurn?.(data.conversation_id, data.message_id)
  const fields = Object.entries(data.outputs ?? {})
  const first = fields[0]
  if (fields.length === 1 && first && ['answer', 'text', 'content'].includes(first[0]) && typeof first[1] === 'string') {
    handlers.onText?.(first[1])
  } else if (fields.length) {
    // 终点允许自定义字段。名称碰巧叫 answer 也不能吞掉其余结果。
    handlers.onOutputFields?.(fields.map(([name, value]) => ({
      name, value: typeof value === 'string' ? value : JSON.stringify(value, null, 2)
    })))
  }
}
