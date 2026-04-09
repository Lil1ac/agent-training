import { ref } from 'vue'
import { sseRequest } from '@/utils/request'
import labApi from '@/api/labApi'

export interface RunStreamOptions {
  signal?: AbortSignal
  /** 'standard' or 'experiment' - if provided, uses labApi.executeStream */
  mode?: 'standard' | 'experiment'
}

/**
 * 工作流 SSE 流式请求：复用「请求 + 按行解析 + 回调」逻辑，供自由实验与聊天工作流共用。
 * 支持 signal 用于停止生成。
 * 每条 SSE 事件处理后 await Promise.resolve()，让出事件循环，使 Vue 能及时刷新 UI，实现节点开始/结束的实时展示。
 *
 * 内部使用 sseRequest（request.ts）处理 auth header，保证与网关 JWT 验证一致。
 * 如果 options.mode 提供了，则内部调用 labApi.executeStream。
 */
export function useWorkflowStream() {
  const loading = ref(false)

  async function runStream(
    url: string,
    body: object,
    onEvent: (eventData: any) => void,
    options?: RunStreamOptions
  ): Promise<void> {
    loading.value = true

    // 如果指定了 mode，使用 labApi.executeStream
    if (options?.mode) {
      return runStreamWithLabApi(url, body, onEvent, options)
    }

    // 否则使用原有的 sseRequest 直接调用
    return runStreamDirect(url, body, onEvent, options)
  }

  async function runStreamDirect(
    url: string,
    body: object,
    onEvent: (eventData: any) => void,
    options?: RunStreamOptions
  ): Promise<void> {
    return new Promise<void>((resolve, reject) => {
      sseRequest(
        url,
        { body: JSON.stringify(body), signal: options?.signal },
        (data: string) => {
          // 解析 SSE data 字符串为 JSON 对象
          try {
            const parts = data.split('}{')
            if (parts.length > 1) {
              for (let i = 0; i < parts.length; i++) {
                let part = parts[i]
                if (i > 0) part = '{' + part
                if (i < parts.length - 1) part = part + '}'
                onEvent(JSON.parse(part))
              }
            } else {
              onEvent(JSON.parse(data))
            }
          } catch {
            // 单条解析失败忽略
          }
          // 让出事件循环，使 Vue 能及时刷新 UI
          return new Promise<void>((resolve) => setTimeout(resolve, 0))
        },
        (err: any) => {
          if (err?.name === 'AbortError' || err?.message?.includes('abort')) {
            // abort 为主动停止，不算错误
            resolve()
          } else {
            reject(err)
          }
        },
        () => {
          resolve()
        }
      )
    }).finally(() => {
      loading.value = false
    })
  }

  async function runStreamWithLabApi(
    _url: string,
    body: object,
    onEvent: (eventData: any) => void,
    options?: RunStreamOptions
  ): Promise<void> {
    const mode = options?.mode!
    // 解析 body 中的 userId, taskId, inputs 等
    const parsed = typeof body === 'string' ? JSON.parse(body) : body

    // 构造 LabRunRequest（labApi.executeStream 期望的格式）
    const labRequest = {
      userId: parsed.userId,
      taskId: parsed.taskId,
      inputs: parsed.inputs || {},
      graph: parsed.graph,
      query: parsed.query,
      files: parsed.files,
      conversation_id: parsed.conversation_id,
      parent_message_id: parsed.parent_message_id
    }

    return new Promise<void>((resolve, reject) => {
      // 调用 labApi.executeStream，传入 signal
      labApi.executeStream(
        labRequest,
        mode,
        (dataStr: string) => {
          // labApi.executeStream 传递的是原始 SSE data 字符串
          // 需要解析为 JSON 对象再传给 onEvent
          try {
            const parts = dataStr.split('}{')
            if (parts.length > 1) {
              for (let i = 0; i < parts.length; i++) {
                let part = parts[i]
                if (i > 0) part = '{' + part
                if (i < parts.length - 1) part = part + '}'
                onEvent(JSON.parse(part))
              }
            } else {
              onEvent(JSON.parse(dataStr))
            }
          } catch {
            // 单条解析失败忽略
          }
          return new Promise<void>((resolve) => setTimeout(resolve, 0))
        },
        (err: any) => {
          if (err?.name === 'AbortError' || err?.message?.includes('abort')) {
            resolve()
          } else {
            reject(err)
          }
        },
        () => {
          resolve()
        },
        options?.signal
      )
    }).finally(() => {
      loading.value = false
    })
  }

  return { loading, runStream }
}