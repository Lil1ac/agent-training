import axios, { type AxiosInstance, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import { ElNotification } from 'element-plus'

// ============================================================
// Refresh Token 刷新机制
// ============================================================

/** 是否有刷新操作正在进行中 */
let isRefreshing = false
/** 等待刷新完成的请求队列，刷新结束后统一 resolve */
let refreshQueue: Array<(token: string | null) => void> = []

// ---------- JWT helpers ----------

/** 解析 JWT payload，返回过期时间戳（ms），解析失败返回 null */
function getTokenExpiry(token: string): number | null {
  try {
    const payload = token.split('.')[1]
    const decoded = JSON.parse(atob(payload))
    return decoded.exp ? decoded.exp * 1000 : null
  } catch {
    return null
  }
}

/** 判断 token 是否将在 thresholdMs 内过期（默认 60 秒） */
function isTokenExpiringSoon(token: string, thresholdMs = 60_000): boolean {
  const exp = getTokenExpiry(token)
  if (!exp) return false
  return Date.now() + thresholdMs >= exp
}

// ---------- 纯 HTTP 刷新 ----------

/**
 * 发起一次 token 刷新请求，更新 localStorage，返回新 token。
 * 不含任何队列逻辑，调用方负责队列管理。
 */
async function doRefreshToken(): Promise<string> {
  const refreshToken = localStorage.getItem('custom_refresh_token')
  if (!refreshToken) throw new Error('无 refreshToken')

  const response = await fetch('/agent/api/auth/refresh', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ refreshToken })
  })

  if (!response.ok) throw new Error(`刷新请求失败: ${response.status}`)

  // 后端 GlobalResponseAdvice 包装：ApiResponse{ code, status, message, data }
  const res: any = await response.json()
  const resData = res?.data ?? res
  const newToken: string = resData?.token
  const newRefreshToken: string | undefined = resData?.refreshToken

  if (!newToken) throw new Error('刷新响应中无 token')

  localStorage.setItem('custom_auth_token', newToken)
  if (newRefreshToken) localStorage.setItem('custom_refresh_token', newRefreshToken)

  return newToken
}

// ---------- 队列感知的刷新入口 ----------

/**
 * 如果刷新已在进行中，进入队列等待结果；
 * 否则作为第一个触发者执行刷新并通知所有等待者。
 * 返回新 token 或 null（刷新失败）。
 */
async function enqueueRefresh(): Promise<string | null> {
  if (isRefreshing) {
    // 已有刷新进行中，挂队列等通知
    return new Promise<string | null>((resolve) => {
      refreshQueue.push(resolve)
    })
  }

  // 首个触发者：标记刷新中，发起请求
  isRefreshing = true
  try {
    const newToken = await doRefreshToken()
    console.log('[TokenRefresh] 刷新成功')
    refreshQueue.forEach((resolve) => resolve(newToken))
    return newToken
  } catch (err) {
    console.error('[TokenRefresh] 刷新失败:', err)
    refreshQueue.forEach((resolve) => resolve(null))
    return null
  } finally {
    refreshQueue = []
    isRefreshing = false
  }
}

// ---------- 登录跳转 ----------

async function redirectToLogin() {
  localStorage.removeItem('custom_auth_token')
  localStorage.removeItem('custom_refresh_token')
  localStorage.removeItem('custom_user')
  const { default: router } = await import('@/router')
  router.push('/login')
}

// ============================================================
// Axios 实例
// ============================================================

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

const service: AxiosInstance = axios.create({
  baseURL: '/agent/api',
  timeout: 10000
})

// ============================================================
// 请求拦截器 — 主动刷新
// ============================================================

service.interceptors.request.use(
  async (config: InternalAxiosRequestConfig) => {
    let customToken = localStorage.getItem('custom_auth_token')

    // token 即将过期时，主动通过队列入口刷新（与被动 401 路径共享同一把锁）
    if (customToken && isTokenExpiringSoon(customToken)) {
      const newToken = await enqueueRefresh()
      if (newToken) customToken = newToken
    }

    if (customToken) {
      config.headers.Authorization = `Bearer ${customToken}`
    }

    // 教师端审计：携带当前用户 ID
    try {
      const userStr = localStorage.getItem('custom_user')
      const user = userStr ? JSON.parse(userStr) : null
      if (user?.id) config.headers['X-User-Id'] = user.id
    } catch (_) {}

    return config
  },
  (error: any) => {
    console.log('请求错误:', error)
    return Promise.reject(error)
  }
)

// ============================================================
// 响应拦截器 — 被动 401 处理（Promise Queue 模式）
// ============================================================

service.interceptors.response.use(
  (response: AxiosResponse<ApiResponse>) => {
    // 文件下载、二进制等直接返回 data
    if (response.config.responseType === 'blob' || response.config.responseType === 'arraybuffer') {
      return response.data
    }
    const res: any = response.data
    const isApiEnvelope = res && typeof res === 'object' && ('code' in res || 'status' in res)
    if (!isApiEnvelope) return res

    if (res.status === 'error' || res.code !== 200) {
      const semanticCode = res.error?.code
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
    }

    return res.data
  },
  (error: any) => {
    if (error.response?.status === 401) {
      const originalRequest = error.config as InternalAxiosRequestConfig & { _retry?: boolean }

      // 刷新后重试仍 401，放弃并跳转登录
      if (originalRequest._retry) {
        redirectToLogin()
        return Promise.reject(error)
      }
      originalRequest._retry = true

      // 通过队列入口刷新（首个 401 触发刷新，其余入队等待，不重复发刷新请求）
      return enqueueRefresh().then((newToken) => {
        if (!newToken) {
          redirectToLogin()
          return Promise.reject(error)
        }
        originalRequest.headers.Authorization = `Bearer ${newToken}`
        return service(originalRequest)
      })
    }

    console.log('响应错误:', error)
    ElNotification({
      title: '网络错误',
      message: error.message,
      type: 'error',
      duration: 5000
    })
    return Promise.reject(error)
  }
)

// ============================================================
// SSE 请求（流式响应）
// ============================================================

export const sseRequest = (
  endpoint: string,
  options: any = {},
  onMessage?: (msg: string) => void,
  onError?: (err: any) => void,
  onComplete?: () => void
) => {
  const url = `${service.defaults.baseURL}${endpoint}`

  const customToken = localStorage.getItem('custom_auth_token')
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    Accept: 'text/event-stream, application/json',
    'Cache-Control': 'no-cache',
    ...options.headers
  }
  if (customToken) headers.Authorization = `Bearer ${customToken}`

  const controller = new AbortController()
  const { signal: internalSignal } = controller

  const signal = options.signal
    ? (() => {
        options.signal.addEventListener('abort', () => controller.abort())
        return internalSignal
      })()
    : internalSignal

  fetch(url, {
    credentials: 'include',
    ...options,
    method: 'POST',
    headers,
    signal
  })
    .then(async (response) => {
      if (response.status === 401) {
        // SSE 路径复用同一个队列入口
        const newToken = await enqueueRefresh()
        if (newToken) {
          const retryErr: any = new Error('Token refreshed, please retry')
          retryErr._retryable = true
          onError?.(retryErr)
        } else {
          redirectToLogin()
        }
        return
      }

      if (!response.ok) {
        let message = `API请求失败: ${response.status}`
        let code: string | undefined
        try {
          const body = await response.json()
          code = body?.error?.code || body?.code
          message = body?.error?.message || body?.message || message
        } catch (_) {}
        const err: any = new Error(message)
        err.code = code
        err.status = response.status
        throw err
      }

      if (!response.body) throw new Error('ReadableStream not supported in this browser.')

      const reader = response.body.getReader()
      const decoder = new TextDecoder('utf-8')
      let buffer = ''

      while (true) {
        const { done, value } = await reader.read()
        if (done) {
          onComplete?.()
          break
        }

        buffer += decoder.decode(value, { stream: true })
        const blocks = buffer.split(/\r?\n\r?\n/)
        buffer = blocks.pop() || ''

        for (const block of blocks) {
          handleSseBlock(block, onMessage, onError, controller)
        }
      }
    })
    .catch((err) => onError?.(err))

  return controller
}

export class FetchEventSource {
  private controller: AbortController
  public onopen: (() => void) | null = null
  public onerror: ((e: Event) => void) | null = null
  private listeners: Map<string, Array<(e: MessageEvent) => void>> = new Map()

  constructor(url: string) {
    this.controller = new AbortController()
    const customToken = localStorage.getItem('custom_auth_token')
    const headers: Record<string, string> = {
      Accept: 'text/event-stream'
    }
    if (customToken) headers.Authorization = `Bearer ${customToken}`

    fetch(url, {
      headers,
      signal: this.controller.signal,
      credentials: 'include'
    }).then(async (response) => {
      if (!response.ok) {
        this.onerror?.(new Event('error'))
        return
      }
      this.onopen?.()
      if (!response.body) throw new Error('ReadableStream not supported in this browser.')

      const reader = response.body.getReader()
      const decoder = new TextDecoder('utf-8')
      let buffer = ''
      while (true) {
        const { done, value } = await reader.read()
        if (done) break
        buffer += decoder.decode(value, { stream: true })
        const blocks = buffer.split(/\r?\n\r?\n/)
        buffer = blocks.pop() || ''
        for (const block of blocks) {
          this.dispatchEventBlock(block)
        }
      }
      if (buffer.trim()) this.dispatchEventBlock(buffer)
    }).catch(() => {
      if (!this.controller.signal.aborted) this.onerror?.(new Event('error'))
    })
  }

  addEventListener(type: string, fn: (e: MessageEvent) => void) {
    if (!this.listeners.has(type)) this.listeners.set(type, [])
    this.listeners.get(type)!.push(fn)
  }

  close() {
    this.controller.abort()
  }

  private dispatchEventBlock(block: string) {
    const parsed = parseSseBlock(block)
    if (!parsed) return
    const event = new MessageEvent(parsed.eventName, { data: parsed.data })
    this.listeners.get('message')?.forEach(fn => fn(event))
    if (parsed.eventName !== 'message') this.listeners.get(parsed.eventName)?.forEach(fn => fn(event))
  }
}

function handleSseBlock(
  block: string,
  onMessage?: (msg: string) => void,
  onError?: (err: any) => void,
  controller?: AbortController
) {
  const parsed = parseSseBlock(block)
  if (!parsed) return
  const { eventName, data } = parsed
  if (eventName === 'error') {
    const err: any = new Error('SSE error')
    try {
      const payload = JSON.parse(data)
      err.message = payload?.message || err.message
      err.code = payload?.code
      err.response = { data: { error: { code: payload?.code, message: payload?.message } } }
    } catch {
      err.message = data
    }
    controller?.abort()
    onError?.(err)
    return
  }
  onMessage?.(data)
}

function parseSseBlock(block: string): { eventName: string; data: string } | null {
  let eventName = 'message'
  const dataLines: string[] = []
  for (const rawLine of block.split(/\r?\n/)) {
    const trimmedLine = rawLine.trim()
    if (!trimmedLine) continue
    if (trimmedLine.startsWith('event:')) eventName = trimmedLine.slice(6).trim() || 'message'
    else if (trimmedLine.startsWith('data:')) dataLines.push(trimmedLine.slice(5).trim())
    else if (trimmedLine.startsWith('{')) dataLines.push(trimmedLine)
  }
  const data = dataLines.join('\n')
  if (!data) return null
  return { eventName, data }
}

// ============================================================
// 工具函数
// ============================================================

export const getCookie = (name: string): string | null => {
  const match = document.cookie.match(new RegExp('(^| )' + name + '=([^;]+)'))
  return match ? match[2] : null
}

export default service
