/**
 * Dify 工作流 SSE 事件解析与处理。
 * 统一处理标准工作流、自由实验、聊天工作流的 event/data 结构。
 */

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

/** 单条 SSE 载荷（后端可能带 event/data 或直接是 data 对象） */
export interface DifySSEEventPayload {
  event?: string
  data?: Record<string, any>
  task_id?: string
  workflow_run_id?: string
  at?: number
  conversation_id?: string
  message_id?: string
}

const THINK_TAG_OPEN = '<think>'
const THINK_TAG_CLOSE = '</think>'

function normalizeReasoningPayload(raw: unknown): string {
  if (raw == null || raw === '') return ''
  if (typeof raw === 'string') return raw
  if (Array.isArray(raw)) return raw.map(String).join('\n')
  return String(raw)
}

/** 从 data 里提取推理增量（与正文分离，供思考链展示） */
function extractReasoningDelta(data: any): string {
  if (!data || typeof data !== 'object') return ''
  const fromFields = normalizeReasoningPayload(
    data.reasoning_content ??
      data.reasoning ??
      data.delta?.reasoning_content ??
      data.delta?.reasoning
  )
  if (fromFields) return fromFields
  // 兼容：Dify 将 reasoning 放在 outputs 中
  const outputs = data?.outputs
  if (outputs) {
    const fromOutputs = normalizeReasoningPayload(
      outputs.reasoning_content ?? outputs.reasoning ?? outputs.thought
    )
    if (fromOutputs) return fromOutputs
  }
  if (typeof data.thought === 'string' && data.thought) return data.thought
  return ''
}

/** 提取正文文本增量（不含 reasoning 字段） */
function extractMainTextDelta(data: any): string {
  if (!data || typeof data !== 'object') return ''
  const raw =
    data.text ??
    data.content ??
    data.answer ??
    data.message ??
    (data.outputs && typeof data.outputs === 'object'
      ? data.outputs.text ?? data.outputs.answer ?? data.outputs.content
      : '')
  return typeof raw === 'string' ? raw : ''
}

function isImageUrl(v: unknown): v is string {
  if (typeof v !== 'string') return false
  const s = v.trim()
  if (!/^https?:\/\//i.test(s)) return false
  return /\.(png|jpg|jpeg|webp|gif|bmp|svg)(?:\?.*)?$/i.test(s)
}

function imageUrlsToMarkdown(urls: string[]): string {
  if (!urls.length) return ''
  return urls.map((url, idx) => `![生成图片${idx + 1}](${url})`).join('\n\n')
}

/**
 * 从输出对象里提取图片 URL，兼容常见字段：
 * image_url/image_urls/url/urls/result/output
 */
function extractImageMarkdown(payload: any): string {
  if (!payload || typeof payload !== 'object') return ''

  const urls: string[] = []
  const pushUrl = (v: unknown) => {
    if (!isImageUrl(v)) return
    const u = v.trim()
    if (!urls.includes(u)) urls.push(u)
  }

  const appendFromObj = (obj: any) => {
    if (!obj || typeof obj !== 'object') return
    pushUrl(obj.image_url)
    pushUrl(obj.url)
    pushUrl(obj.result)
    pushUrl(obj.output)

    if (Array.isArray(obj.image_urls)) {
      for (const item of obj.image_urls) pushUrl(item)
    }
    if (Array.isArray(obj.urls)) {
      for (const item of obj.urls) pushUrl(item)
    }
    if (Array.isArray(obj.result)) {
      for (const item of obj.result) pushUrl(item)
    }
  }

  appendFromObj(payload)
  appendFromObj(payload.outputs)

  return imageUrlsToMarkdown(urls)
}

/**
 * 维护跨 chunk 的推理块开闭状态，避免 <think> 标签错乱。
 */
let reasoningStreamOpen = false
let streamTextAppended = false

function flushOpenReasoningStream(handlers: DifySSEHandlers): void {
  if (!reasoningStreamOpen) return
  reasoningStreamOpen = false
  if (handlers.appendStreamChunk) handlers.appendStreamChunk(THINK_TAG_CLOSE, '')
  else handlers.addChunkText?.(THINK_TAG_CLOSE)
}

/** 将单条流式事件格式化为写入结果区的文本 */
function appendStreamTextFromChunkData(data: any): string {
  const reasoning = extractReasoningDelta(data)
  const main = extractMainTextDelta(data)

  let out = ''
  if (reasoning) {
    if (!reasoningStreamOpen) {
      out += THINK_TAG_OPEN
      reasoningStreamOpen = true
    }
    out += reasoning
  }
  if (main) {
    if (reasoningStreamOpen) {
      out += THINK_TAG_CLOSE
      reasoningStreamOpen = false
    }
    out += main
  }
  return out
}

/**
 * 从 SSE 事件提取最终可展示文本：推理块 + 正文；
 * 若无正文，则尝试从 outputs 里抽取图片 URL 并转 Markdown 图片。
 */
export function getChunkTextFromEvent(event: string, data: any): string {
  if (!data || typeof data !== 'object') return ''

  const reasoning = extractReasoningDelta(data)
  const main = extractMainTextDelta(data)

  let out = ''
  if (reasoning) out += `${THINK_TAG_OPEN}${reasoning}${THINK_TAG_CLOSE}`
  if (main) out += main

  if (!main) {
    const imageMarkdown = extractImageMarkdown(data)
    if (imageMarkdown) {
      out += imageMarkdown
    } else if (event === 'workflow_finished' && data.outputs && typeof data.outputs === 'object') {
      // 结束节点可以用任意字段名返回结果，即使本次执行没有产生正文增量。
      const result = Object.fromEntries(Object.entries(data.outputs)
        .filter(([key]) => !['reasoning_content', 'reasoning', 'thought'].includes(key)))
      if (Object.keys(result).length) out += JSON.stringify(result)
    }
  }

  return out
}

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

export interface DifySSEHandlers {
  pushEntry: (entry: LogEntry) => void
  appendLog: (message: string, logType?: LogType) => void
  addChunkText?: (text: string) => void
  appendStreamChunk?: (text: string, assistantPlain?: string) => void
  onWorkflowFinished?: () => void
  onWorkflowFinishedWithStatus?: (status: string, error?: string) => void
  setTaskId?: (id: string) => void
  setWorkflowRunId?: (id: string) => void
  setConversationId?: (id: string) => void
  setParentMessageId?: (id: string) => void
  appendAssistantChunk?: (text: string) => void
  onTtsAudioChunk?: (base64Audio: string) => void
  onTtsEnd?: () => void
}

export function processDifySSEEvent(eventData: DifySSEEventPayload, handlers: DifySSEHandlers): void {
  const { pushEntry, appendLog } = handlers

  const data: Record<string, any> = eventData.data ?? eventData
  const event = eventData.event

  const cid = data?.conversation_id ?? eventData?.conversation_id
  const mid = data?.message_id ?? eventData?.message_id
  if (cid != null && cid !== '') handlers.setConversationId?.(String(cid))
  if (mid != null && mid !== '') handlers.setParentMessageId?.(String(mid))

  if (eventData.task_id) handlers.setTaskId?.(eventData.task_id)
  const runId = data?.id ?? data?.workflow_run_id ?? eventData.workflow_run_id
  if (runId && typeof runId === 'string') handlers.setWorkflowRunId?.(runId)

  const at = eventData.at ?? Date.now() / 1000

  if (event === 'workflow_started') {
    flushOpenReasoningStream(handlers)
    streamTextAppended = false
    appendLog('工作流已启动', 'info')
    return
  }

  if (event === 'node_started') {
    appendLog(`执行节点: ${data?.title || data?.node_type || '未知'}`, 'info')
    pushEntry(stepFromNodeEvent('node_started', data ?? {}, at))
    return
  }

  if (event === 'text_chunk' || event === 'message' || event === 'agent_message') {
    const text = appendStreamTextFromChunkData(data)
    if (text) {
      streamTextAppended = true
      const assistantPlain = extractMainTextDelta(data)
      if (handlers.appendStreamChunk) {
        handlers.appendStreamChunk(text, assistantPlain)
      } else {
        handlers.addChunkText?.(text)
        const assistantOnly = extractMainTextDelta(data)
        if (assistantOnly) handlers.appendAssistantChunk?.(assistantOnly)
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
    flushOpenReasoningStream(handlers)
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
    if (typeof idx === 'number') appendLog(`进入第 ${idx + 1} 轮循环`, 'info')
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
    if (typeof idx === 'number') appendLog(`进入第 ${idx + 1} 轮迭代`, 'info')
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
    flushOpenReasoningStream(handlers)
    const status = data?.status ?? ''
    const error = data?.error != null ? String(data.error) : undefined

    pushEntry({
      type: 'step',
      step: { event: 'workflow_finished', status, error, at }
    })

    if (status === 'failed') appendLog(workflowErrorToChinese(error), 'error')
    else if (status === 'stopped') appendLog('引擎已确认停止', 'info')
    else appendLog('工作流执行完成', 'success')

    handlers.onWorkflowFinished?.()
    handlers.onWorkflowFinishedWithStatus?.(status, error)

    // 追加 workflow_finished 中的 reasoning_content（如果 message_end 还没处理过）
    const finalText = getChunkTextFromEvent(event, data)
    if (finalText && !streamTextAppended) {
      if (handlers.appendStreamChunk) handlers.appendStreamChunk(finalText, finalText)
      else handlers.addChunkText?.(finalText)
      streamTextAppended = true
    }
    return
  }

  if (event === 'message_end') {
    // Dify 在 message_end 事件中发送完整的 reasoning_content（思考链），
    // 而不是在每个 text_chunk 中增量发送，需要在此处追加到流式输出
    const reasoning = extractReasoningDelta(data)
    if (reasoning) {
      let text = ''
      if (!reasoningStreamOpen) {
        text += THINK_TAG_OPEN
        reasoningStreamOpen = true
      }
      text += reasoning
      text += THINK_TAG_CLOSE
      reasoningStreamOpen = false
      if (handlers.appendStreamChunk) {
        handlers.appendStreamChunk(text, '')
      } else {
        handlers.addChunkText?.(text)
      }
      // 注意：不设 streamTextAppended，让 workflow_finished 仍可追加
      // 如果 workflow_finished 也有 reasoning，两者会合并
    }
    return
  }

  if (event === 'error') {
    flushOpenReasoningStream(handlers)
    const payload = data ?? eventData
    const msg =
      payload && typeof payload === 'object' && typeof payload.message === 'string'
        ? payload.message
        : payload != null
          ? JSON.stringify(payload)
          : '未知错误'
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
        message: '[TTS 音频块]',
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
