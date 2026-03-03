import { ref } from 'vue'

export interface RunStreamOptions {
  signal?: AbortSignal
}

/**
 * 工作流 SSE 流式请求：复用「请求 + 按行解析 + 回调」逻辑，供自由实验与聊天工作流共用。
 * 支持 signal 用于停止生成。
 * 每条 SSE 事件处理后 await Promise.resolve()，让出事件循环，使 Vue 能及时刷新 UI，实现节点开始/结束的实时展示。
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
    const signal = options?.signal
    try {
      const response = await fetch(url, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
        signal
      })
      if (!response.ok) throw new Error(`HTTP ${response.status}`)
      const reader = response.body?.getReader()
      const decoder = new TextDecoder()
      let buffer = ''
      while (true) {
        if (signal?.aborted) break
        const { done, value } = (await reader?.read()) ?? { done: true, value: undefined }
        if (done) break
        buffer += decoder.decode(value, { stream: true })
        const lines = buffer.split('\n')
        buffer = lines.pop() ?? ''
        for (const line of lines) {
          const trimmed = line.trim()
          if (!trimmed) continue
          let jsonStr = ''
          if (trimmed.startsWith('data:')) jsonStr = trimmed.slice(5).trim()
          else if (trimmed.startsWith('{')) jsonStr = trimmed
          if (!jsonStr) continue
          try {
            const parts = jsonStr.split('}{')
            if (parts.length > 1) {
              for (let i = 0; i < parts.length; i++) {
                let part = parts[i]
                if (i > 0) part = '{' + part
                if (i < parts.length - 1) part = part + '}'
                const parsed = JSON.parse(part)
                onEvent(parsed)
                await Promise.resolve()
              }
            } else {
              onEvent(JSON.parse(jsonStr))
              await Promise.resolve()
            }
          } catch {
            // 单条解析失败忽略
          }
        }
      }
    } finally {
      loading.value = false
    }
  }

  return { loading, runStream }
}
