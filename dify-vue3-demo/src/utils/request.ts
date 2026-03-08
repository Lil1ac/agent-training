import axios, { type AxiosInstance, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import { ElNotification } from 'element-plus'

// 统一响应结构
export interface ApiResponse<T = any> {
  code: number
  status: 'success' | 'error'
  message: string
  data: T
  error?: {
    code: string
    message: string
    details?: any
  }
}

// 创建axios实例
const service: AxiosInstance = axios.create({
  baseURL: '/api', // url = 基础 URL + 请求 URL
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
    // 文件下载等 blob 响应直接返回 data
    if (response.config.responseType === 'blob') {
      return response.data
    }
    const res = response.data
    
    // 如果是 status: "error" 或者 code 不是 200
    if (res.status === 'error' || res.code !== 200) {
      // 使用 ElNotification 显示详细错误信息
      ElNotification({
        title: '请求错误',
        message: `[${res.error?.code || 'Unknown'}] ${res.error?.message || res.message || 'Error'}`,
        type: 'error',
        duration: 5000
      })
      
      return Promise.reject(new Error(res.error?.message || res.message || 'Error'))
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
  
  // 使用fetch API处理SSE
  fetch(url, {
    ...mergedOptions,
    method: 'POST',
    signal
  }).then(async response => {
    if (!response.ok) {
      throw new Error(`API请求失败: ${response.status}`)
    }
    
    if (!response.body) {
      throw new Error('ReadableStream not supported in this browser.')
    }

    const reader = response.body.getReader()
    const decoder = new TextDecoder('utf-8')
    let buffer = ''
    
    while (true) {
      const { done, value } = await reader.read()
      if (done) {
        if (onComplete) onComplete()
        break
      }
      
      const chunk = decoder.decode(value, { stream: true })
      buffer += chunk
      
      // 处理SSE格式的数据
      const lines = buffer.split('\n')
      buffer = lines.pop() || ''
      
      for (const line of lines) {
        const trimmedLine = line.trim()
        if (!trimmedLine) continue
        
        let data = ''
        // 参考 StudentWorkflow.vue 的解析逻辑
        if (trimmedLine.startsWith('data:')) {
           data = trimmedLine.slice(5).trim()
        } else if (trimmedLine.startsWith('{')) {
           // 兼容可能丢失 data: 前缀的情况，或者是直接返回的 JSON
           data = trimmedLine
        }
        
        // 忽略 event:, id:, retry: 等其他 SSE 字段，以及解析为空的情况
        if (!data) continue

        if (onMessage) onMessage(data)
      }
    }
  }).catch(err => {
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
