/**
 * Dify 工作流 SSE 事件解析与处理：将 event + data 转为日志条目与副作用回调。
 * 与 Dify API 一致的事件：workflow_started / node_started / node_finished / text_chunk /
 * workflow_finished / error / tts_message / tts_message_end / ping；
 * 聊天工作流额外：message / agent_message / message_end。
 * 供标准演练、自由实验、对比实验、聊天工作流共用。
 */

import type { LogEntry } from '@/composables/useWorkflowRunAnimation'
import { workflowErrorToChinese } from '@/utils/workflowErrorI18n'

export type LogType = 'info' | 'success' | 'error' | 'warning'

/** 单条 SSE 载荷（后端可能带 event/data 或自定义 __ 字段） */
export interface DifySSEEventPayload {
  event?: string
  data?: Record<string, any>
  task_id?: string
  workflow_run_id?: string
  at?: number
  /** 标准演练：调试会话 ID */
  __debug_session?: boolean
  sessionId?: string
  /** 标准演练：影子对比结果 */
  __shadow_result?: boolean
  branchA?: any
  branchB?: any
  /** 标准演练：调试暂停 */
  __debug_paused?: boolean
  node_id?: string
  observation?: string
  /** 标准演练：Hook 质检警告 */
  warnings?: string[]
  /** 聊天工作流：会话 ID / 消息 ID，Dify 可能在事件根级别返回 */
  conversation_id?: string
  message_id?: string
}

/**
 * 从 SSE 事件中取出流式正文（兼容 text_chunk / message / agent_message 及 workflow_finished 的 outputs）。
 * Dify message 事件在根级别使用 answer 字段，data 可能为 eventData 本身。
 */
export function getChunkTextFromEvent(_event: string, data: any): string {
  if (!data || typeof data !== 'object') return ''
  const raw =
    data.text ??
    data.content ??
    data.answer ??
    data.message ??
    (data.outputs && typeof data.outputs === 'object'
      ? data.outputs.text ?? data.outputs.answer ?? data.outputs.content
      : '')
  const str = typeof raw === 'string' ? raw : ''
  return str
}

/** 根据 event + data 生成 node_started / node_finished 的 step 对象（供 pushEntry 使用） */
function stepFromNodeEvent(
  event: 'node_started' | 'node_finished',
  data: Record<string, any>,
  at?: number
): LogEntry {
  const atVal = at ?? Date.now() / 1000
  const meta = data?.execution_metadata ?? {}
  const iterationIndex = meta?.iteration_index != null ? Number(meta.iteration_index) : undefined
  const iterationId = data?.iteration_id ?? meta?.iteration_id
  const base = {
    event,
    title: data?.title ?? data?.node_type ?? '',
    node_id: data?.node_id,
    node_type: data?.node_type ?? '',
    inputs: data?.inputs ?? {},
    at: atVal,
    loop_id: data?.loop_id ?? meta?.loop_id ?? undefined,
    iteration_id: iterationId != null ? String(iterationId) : undefined,
    loop_index: meta?.loop_index,
    iteration_index: iterationIndex
  }
  if (event === 'node_finished') {
    return {
      type: 'step',
      step: {
        ...base,
        process_data: data?.process_data ?? null,
        outputs: data?.outputs ?? {},
        status: data?.status,
        error: data?.error ?? null,
        elapsed_time: data?.elapsed_time,
        execution_metadata: data?.execution_metadata ?? null
      }
    }
  }
  return { type: 'step', step: base }
}

/** 处理 Dify SSE 时的回调（按需实现，未实现的回调不会被调用） */
export interface DifySSEHandlers {
  /** 追加一条或多条日志/步骤到执行流 */
  pushEntry: (entry: LogEntry) => void
  /** 追加一条纯文本日志 */
  appendLog: (message: string, logType?: LogType) => void
  /** 追加流式正文到“本次运行结果”文本（标准/自由非聊天） */
  addChunkText?: (text: string) => void
  /** 追加流式 chunk 到执行日志（可实现为：若上一条为 isStream 则合并，否则 push 新条目） */
  appendStreamChunk?: (text: string) => void
  /** 工作流结束时（可做 clearActiveOnFinish 等） */
  onWorkflowFinished?: () => void
  /** 工作流结束时带状态与错误（用于设置 lastRunError 等） */
  onWorkflowFinishedWithStatus?: (status: string, error?: string) => void
  /** 标准演练：收到 task_id 时 */
  setTaskId?: (id: string) => void
  /** 标准演练：收到 workflow_run_id 时 */
  setWorkflowRunId?: (id: string) => void
  /** 标准演练：调试会话开始 */
  onDebugSession?: (sessionId: string) => void
  /** 标准演练：影子对比结果 */
  onShadowResult?: (branchA: any, branchB: any) => void
  /** 标准演练：调试暂停（后端会发 debug_paused；若未收到，前端可根据 node_started 兜底） */
  onDebugPaused?: (nodeId: string | null, observation: string | null) => void
  /** 标准演练：node_started 时若节点在断点列表则触发暂停 UI（兜底，确保断点节点一进入就显示暂停） */
  onDebugNodeStarted?: (nodeId: string, data: Record<string, any>) => void
  /** 标准演练：Hook 质检警告（可弹框） */
  onHookWarning?: (warnings: string[]) => void
  /** 聊天工作流：设置 conversation_id */
  setConversationId?: (id: string) => void
  /** 聊天工作流：设置 message_id */
  setParentMessageId?: (id: string) => void
  /** 聊天工作流：追加助手消息流式内容 */
  appendAssistantChunk?: (text: string) => void
  /** 聊天工作流：TTS 音频块（base64，可能为多段） */
  onTtsAudioChunk?: (base64Audio: string) => void
  /** 聊天工作流：本轮 TTS 音频块结束 */
  onTtsEnd?: () => void
}

/**
 * 统一处理一条 Dify SSE 事件：解析 event/data，生成 LogEntry 并调用 handlers。
 * 支持标准演练扩展（debug_session、shadow_result、debug_paused、warnings）。
 */
export function processDifySSEEvent(eventData: DifySSEEventPayload, handlers: DifySSEHandlers): void {
  const { pushEntry, appendLog } = handlers

  if (eventData?.__debug_session === true) {
    handlers.onDebugSession?.(eventData.sessionId ?? '')
    return
  }
  if (eventData?.__shadow_result === true) {
    handlers.onShadowResult?.(eventData.branchA, eventData.branchB)
    appendLog('对比实验完成', 'success')
    return
  }
  if (eventData?.__debug_paused === true) {
    const nodeId = eventData.node_id ?? null
    const observation = eventData.observation ?? (eventData.title != null ? { title: eventData.title } : null)
    handlers.onDebugPaused?.(nodeId, observation)
    appendLog('已暂停，等待确认后继续', 'warning')
    return
  }
  if (Array.isArray(eventData?.warnings) && eventData.warnings.length > 0) {
    const text = eventData.warnings.join('\n')
    appendLog('质检提示: ' + text, 'warning')
    pushEntry({
      type: 'log',
      time: new Date().toLocaleTimeString(),
      message: '[Hook 质检] ' + text,
      logType: 'warning'
    })
    handlers.onHookWarning?.(eventData.warnings)
    return
  }

  const event = eventData.event
  const data: Record<string, any> = eventData.data ?? eventData

  // 聊天工作流：conversation_id / message_id 可能在事件根或 data 中，任意事件都可能携带，需尽早更新以保持多轮对话
  const cid = data?.conversation_id ?? eventData?.conversation_id
  const mid = data?.message_id ?? eventData?.message_id
  if (cid != null && cid !== '') handlers.setConversationId?.(String(cid))
  if (mid != null && mid !== '') handlers.setParentMessageId?.(String(mid))

  if (eventData.task_id) handlers.setTaskId?.(eventData.task_id)
  const runId = data?.id ?? data?.workflow_run_id ?? eventData.workflow_run_id
  if (runId && typeof runId === 'string') handlers.setWorkflowRunId?.(runId)

  const at = eventData.at ?? Date.now() / 1000

  if (event === 'workflow_started') {
    appendLog('工作流启动', 'info')
    return
  }
  if (event === 'node_started') {
    const nodeId = data?.node_id
    if (nodeId && handlers.onDebugNodeStarted) handlers.onDebugNodeStarted(nodeId, data ?? {})
    appendLog(`执行节点: ${data?.title || data?.node_type || '未知'}`, 'info')
    pushEntry(stepFromNodeEvent('node_started', data ?? {}, at))
    return
  }
  if (event === 'text_chunk' || event === 'message' || event === 'agent_message') {
    const text = getChunkTextFromEvent(event, data)
    if (text) {
      if (handlers.appendStreamChunk) {
        handlers.appendStreamChunk(text)
      } else {
        handlers.addChunkText?.(text)
        handlers.appendAssistantChunk?.(text)
        pushEntry({
          type: 'log',
          time: new Date().toLocaleTimeString(),
          message: text,
          logType: 'info',
          isStream: true
        })
      }
    }
    return
  }
  if (event === 'node_finished') {
    pushEntry(stepFromNodeEvent('node_finished', data ?? {}, at))
    return
  }
  if (event === 'loop_started') {
    appendLog(`循环开始: ${data?.title ?? '循环'}`, 'info')
    pushEntry({
      type: 'step',
      step: {
        event: 'loop_started',
        node_id: data?.node_id,
        node_type: 'loop',
        title: data?.title ?? '循环',
        inputs: data?.inputs ?? {},
        metadata: data?.metadata ?? {},
        at
      }
    })
    return
  }
  if (event === 'loop_next') {
    const idx = data?.index ?? data?.metadata?.index
    if (typeof idx === 'number') appendLog(`进入第 ${idx + 1} 轮`, 'info')
    return
  }
  if (event === 'loop_completed') {
    appendLog(`循环结束: ${data?.title ?? '循环'}`, 'success')
    const meta = data?.execution_metadata ?? {}
    pushEntry({
      type: 'step',
      step: {
        event: 'node_finished',
        node_id: data?.node_id,
        node_type: 'loop',
        title: data?.title ?? '循环',
        status: data?.status ?? 'succeeded',
        outputs: data?.outputs ?? {},
        elapsed_time: data?.elapsed_time,
        loop_round: data?.outputs?.loop_round ?? meta?.loop_round,
        execution_metadata: {
          ...meta,
          loop_duration_map: meta?.loop_duration_map,
          loop_variable_map: meta?.loop_variable_map
        },
        at
      }
    })
    return
  }
  if (event === 'iteration_started') {
    appendLog(`迭代开始: ${data?.title ?? '迭代'}`, 'info')
    pushEntry({
      type: 'step',
      step: {
        event: 'iteration_started',
        node_id: data?.id ?? data?.node_id,
        node_type: 'iteration',
        title: data?.title ?? '迭代',
        inputs: data?.inputs ?? {},
        metadata: data?.metadata ?? {},
        at
      }
    })
    return
  }
  if (event === 'iteration_next') {
    const idx = data?.index
    if (typeof idx === 'number') appendLog(`进入第 ${idx + 1} 轮`, 'info')
    return
  }
  if (event === 'iteration_completed') {
    appendLog(`迭代结束: ${data?.title ?? '迭代'}`, 'success')
    const iterNodeId = data?.node_id ?? data?.id
    if (iterNodeId != null && iterNodeId !== '') {
      pushEntry({
        type: 'step',
        step: {
          event: 'node_finished',
          node_id: iterNodeId,
          node_type: 'iteration',
          title: data?.title ?? '迭代',
          status: data?.status ?? 'succeeded',
          outputs: data?.outputs ?? {},
          elapsed_time: data?.elapsed_time,
          execution_metadata: data?.execution_metadata ?? {},
          inputs: data?.inputs ?? {},
          at
        }
      })
    }
    return
  }
  if (event === 'workflow_finished') {
    const status = data?.status ?? ''
    const error = data?.error != null ? String(data.error) : undefined
    pushEntry({
      type: 'step',
      step: { event: 'workflow_finished', status, error, at }
    })
    if (status === 'failed') {
      appendLog(workflowErrorToChinese(error), 'error')
    } else {
      appendLog('工作流结束', 'success')
    }
    handlers.onWorkflowFinished?.()
    handlers.onWorkflowFinishedWithStatus?.(status, error)
    if (!handlers.appendStreamChunk) {
      const finalText = getChunkTextFromEvent(event, data)
      if (finalText) handlers.addChunkText?.(finalText)
    }
    return
  }
  if (event === 'message_end') return
  if (event === 'error') {
    const payload = data ?? eventData
    const msg = payload && typeof payload === 'object' && typeof payload.message === 'string'
      ? payload.message
      : (payload != null ? JSON.stringify(payload) : '未知错误')
    appendLog(`执行出错: ${msg}`, 'error')
    return
  }
  if (event === 'tts_message') {
    const audio = data?.audio ?? (eventData as any)?.audio
    if (typeof audio === 'string' && audio.length > 0 && handlers.onTtsAudioChunk) {
      handlers.onTtsAudioChunk(audio)
    } else {
      pushEntry({
        type: 'log',
        time: new Date().toLocaleTimeString(),
        message: '[TTS 音频]',
        logType: 'info'
      })
    }
    return
  }
  if (event === 'tts_message_end') {
    handlers.onTtsEnd?.()
    return
  }
  if (event === 'ping') return
}

/**
 * 对比实验分支：仅将 SSE 转为 LogEntry 并追加到指定 entries 数组（不处理 debug/shadow/hook 等）。
 * 用于双列实时展示分支 A/B。
 */
export function processDifySSEEventForBranch(
  eventData: DifySSEEventPayload,
  entriesRef: { value: LogEntry[] }
): void {
  const event = eventData?.event
  const data: Record<string, any> = eventData?.data ?? eventData
  const at = eventData?.at ?? Date.now() / 1000

  const pushLog = (message: string, logType: LogType = 'info') => {
    entriesRef.value = [
      ...entriesRef.value,
      { type: 'log', time: new Date().toLocaleTimeString(), message, logType }
    ]
  }
  const pushEntry = (entry: LogEntry) => {
    entriesRef.value = [...entriesRef.value, entry]
  }

  if (event === 'workflow_started') {
    pushLog('工作流启动', 'info')
    return
  }
  if (event === 'node_started') {
    pushLog(`执行节点: ${data?.title || data?.node_type || ''}`, 'info')
    pushEntry(stepFromNodeEvent('node_started', data ?? {}, at))
    return
  }
  if (event === 'node_finished') {
    pushEntry(stepFromNodeEvent('node_finished', data ?? {}, at))
    return
  }
  if (event === 'loop_started') {
    pushLog(`循环开始: ${data?.title ?? '循环'}`, 'info')
    pushEntry({
      type: 'step',
      step: {
        event: 'loop_started',
        node_id: data?.node_id,
        node_type: 'loop',
        title: data?.title ?? '循环',
        inputs: data?.inputs ?? {},
        metadata: data?.metadata ?? {},
        at
      }
    })
    return
  }
  if (event === 'loop_next') {
    const idx = data?.index ?? data?.metadata?.index
    if (typeof idx === 'number') pushLog(`进入第 ${idx + 1} 轮`, 'info')
    return
  }
  if (event === 'loop_completed') {
    pushLog(`循环结束: ${data?.title ?? '循环'}`, 'success')
    const meta = data?.execution_metadata ?? {}
    pushEntry({
      type: 'step',
      step: {
        event: 'node_finished',
        node_id: data?.node_id,
        node_type: 'loop',
        title: data?.title ?? '循环',
        status: data?.status ?? 'succeeded',
        outputs: data?.outputs ?? {},
        elapsed_time: data?.elapsed_time,
        loop_round: data?.outputs?.loop_round ?? meta?.loop_round,
        execution_metadata: { ...meta },
        at
      }
    })
    return
  }
  if (event === 'iteration_started') {
    pushLog(`迭代开始: ${data?.title ?? '迭代'}`, 'info')
    pushEntry({
      type: 'step',
      step: {
        event: 'iteration_started',
        node_id: data?.id ?? data?.node_id,
        node_type: 'iteration',
        title: data?.title ?? '迭代',
        inputs: data?.inputs ?? {},
        metadata: data?.metadata ?? {},
        at
      }
    })
    return
  }
  if (event === 'iteration_next') {
    const idx = data?.index
    if (typeof idx === 'number') pushLog(`进入第 ${idx + 1} 轮`, 'info')
    return
  }
  if (event === 'iteration_completed') {
    pushLog(`迭代结束: ${data?.title ?? '迭代'}`, 'success')
    const iterNodeId = data?.node_id ?? data?.id
    if (iterNodeId != null && iterNodeId !== '') {
      pushEntry({
        type: 'step',
        step: {
          event: 'node_finished',
          node_id: iterNodeId,
          node_type: 'iteration',
          title: data?.title ?? '迭代',
          status: data?.status ?? 'succeeded',
          outputs: data?.outputs ?? {},
          elapsed_time: data?.elapsed_time,
          execution_metadata: data?.execution_metadata ?? {},
          inputs: data?.inputs ?? {},
          at
        }
      })
    }
    return
  }
  if (event === 'text_chunk') {
    const text = (data?.text ?? '') as string
    const last = entriesRef.value[entriesRef.value.length - 1]
    if (last?.type === 'log' && (last as { isStream?: boolean }).isStream) {
      ;(last as { message: string }).message += text
    } else {
      pushEntry({
        type: 'log',
        time: new Date().toLocaleTimeString(),
        message: text,
        logType: 'info',
        isStream: true
      })
    }
    return
  }
  if (event === 'workflow_finished') {
    const status = data?.status ?? ''
    const error = data?.error != null ? String(data.error) : undefined
    pushEntry({
      type: 'step',
      step: { event: 'workflow_finished', status, error, at }
    })
    if (status === 'failed') {
      pushLog(workflowErrorToChinese(error), 'error')
    } else {
      pushLog('工作流结束', 'success')
    }
    return
  }
  if (event === 'message' || event === 'agent_message') {
    const text = getChunkTextFromEvent(event, data)
    if (text) {
      const last = entriesRef.value[entriesRef.value.length - 1]
      if (last?.type === 'log' && (last as { isStream?: boolean }).isStream) {
        ;(last as { message: string }).message += text
      } else {
        pushEntry({
          type: 'log',
          time: new Date().toLocaleTimeString(),
          message: text,
          logType: 'info',
          isStream: true
        })
      }
    }
    return
  }
  if (event === 'message_end' || event === 'ping') return
  if (event === 'tts_message') {
    pushEntry({
      type: 'log',
      time: new Date().toLocaleTimeString(),
      message: '[TTS 音频]',
      logType: 'info'
    })
    return
  }
  if (event === 'tts_message_end') return
  if (event === 'error') {
    pushLog(`执行出错: ${JSON.stringify(data)}`, 'error')
  }
}
