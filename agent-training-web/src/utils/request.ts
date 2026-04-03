import axios, { type AxiosInstance, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import { ElNotification } from 'element-plus'

// 统一响应结构
export interface ApiResponse<T = any> {
  code: number
  status: 'success' | 'error'
  message: string
  data: T
  /** 与后端 ApiResponse.ErrorPayload 对齐：语义错误码（如 workflow_pool_exhausted） */
  error?: {
    code: string
    message: string
    details?: any
  }
}

// 创建axios实例
const service: AxiosInstance = axios.create({
  baseURL: '/agent/api', // url = 基础 URL + 请求 URL
  timeout: 10000 // 请求超时时间
})

// 请求拦截器
service.interceptors.request.use(
  (config: InternalAxiosRequestConfig) => {
    // 从localStorage获取自定义用户认证信息
    const customToken = localStorage.getItem('custom_auth_token')
    if (customToken) {
      config.headers.Authorization = `Bearer ${customToken}`
    }
    // 教师端审计：携带当前用户 ID（供后端写操作审计）
    try {
      const userStr = localStorage.getItem('custom_user')
      const user = userStr ? JSON.parse(userStr) : null
      if (user?.id) {
        config.headers['X-User-Id'] = user.id
      }
    } catch (_) {}

    return config
  },
  (error: any) => {
    // 处理请求错误
    console.log('请求错误:', error) // 用于调试
    return Promise.reject(error)
  }
)

// 响应拦截器
service.interceptors.response.use(
  (response: AxiosResponse<ApiResponse>) => {
    // 文件下载、二进制音频等直接返回 data（不走统一 JSON 包装）
    if (response.config.responseType === 'blob' || response.config.responseType === 'arraybuffer') {
      return response.data
    }
    const res: any = response.data
    const isApiEnvelope = res && typeof res === 'object' && ('code' in res || 'status' in res)
    if (!isApiEnvelope) return res

    // 如果是 status: "error" 或者 code 不是 200
    if (res.status === 'error' || res.code !== 200) {
      const semanticCode = res.error?.code
      // 使用 ElNotification 显示详细错误信息
      ElNotification({
        title: '请求错误',
        message: `[${semanticCode || res.code || 'Unknown'}] ${res.error?.message || res.message || 'Error'}`,
        type: 'error',
        duration: 5000
      })
      const err: any = new Error(res.error?.message || res.message || 'Error')
      err.code = semanticCode ?? String(res.code)
      err.response = { data: res }
      return Promise.reject(err)
    } else {
      // 成功直接返回 data
      return res.data
    }
  },
  (error: any) => {
    console.log('响应错误:' + error) // 用于调试
    ElNotification({
      title: '网络错误',
      message: error.message,
      type: 'error',
      duration: 5000
    })
    return Promise.reject(error)
  }
)

// 封装SSE请求，处理流式响应
export const sseRequest = (endpoint: string, options: any = {}, onMessage?: (msg: string) => void, onError?: (err: any) => void, onComplete?: () => void) => {
  const url = `${service.defaults.baseURL}${endpoint}`
  
  // 从localStorage获取自定义用户认证信息
  const customToken = localStorage.getItem('custom_auth_token')
  const headers = {
    'Content-Type': 'application/json',
    ...options.headers
  }
  
  if (customToken) {
    headers.Authorization = `Bearer ${customToken}`
  }
  
  headers['Accept'] = 'text/event-stream'
  headers['Cache-Control'] = 'no-cache'

  const defaultOptions = {
    credentials: 'include' as RequestCredentials,
    headers
  }
  
  const mergedOptions = {
    ...defaultOptions,
    ...options,
    headers: {
      ...defaultOptions.headers,
      ...options.headers
    }
  }
  
  // 创建EventSource或使用fetch API处理SSE
  const controller = new AbortController()
  const { signal } = controller
  
  fetch(url, {
    ...mergedOptions,
    method: 'POST',
    signal
  }).then(async response => {
    if (import.meta.env.DEV) {
      console.debug('[SSE-fetch] status=%d, ok=%s, content-type=%s',
        response.status, response.ok, response.headers.get('content-type'))
    }
    if (!response.ok) {
      let message = `API请求失败: ${response.status}`
      let code: string | undefined
      try {
        const body = await response.json()
        code = body?.error?.code || body?.code
        message = body?.error?.message || body?.message || message
      } catch (_) {
        // ignore
      }
      const err: any = new Error(message)
      err.code = code
      err.status = response.status
      throw err
    }

    if (!response.body) {
      throw new Error('ReadableStream not supported in this browser.')
    }

    const reader = response.body.getReader()
    const decoder = new TextDecoder('utf-8')
    let buffer = ''
    let chunkCount = 0

    while (true) {
      const { done, value } = await reader.read()
      if (done) {
        if (import.meta.env.DEV) console.debug('[SSE-fetch] stream done, total chunks=%d', chunkCount)
        if (onComplete) onComplete()
        break
      }

      chunkCount++
      const chunk = decoder.decode(value, { stream: true })
      if (import.meta.env.DEV && chunkCount <= 5) {
        console.debug('[SSE-chunk#%d] len=%d, preview=%s', chunkCount, chunk.length, chunk.substring(0, 100))
      }
      buffer += chunk

      const lines = buffer.split('\n')
      buffer = lines.pop() || ''

      for (const line of lines) {
        const trimmedLine = line.trim()
        if (!trimmedLine) continue

        let data = ''
        if (trimmedLine.startsWith('data:')) {
           data = trimmedLine.slice(5).trim()
        } else if (trimmedLine.startsWith('{')) {
           data = trimmedLine
        }

        if (!data) continue

        if (import.meta.env.DEV) console.debug('[SSE]', data.substring(0, 120))
        if (onMessage) onMessage(data)
      }
    }
  }).catch(err => {
    if (import.meta.env.DEV) console.error('[SSE-fetch] error:', err)
    if (onError) onError(err)
  })

  return controller
}

// 从cookie中获取值的工具函数
export const getCookie = (name: string): string | null => {
  const match = document.cookie.match(new RegExp('(^| )' + name + '=([^;]+)'))
  if (match) return match[2]
  return null
}

export default service
