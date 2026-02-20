import request from '@/utils/request'
import type { ExecutionTrace } from './types'

// 执行跟踪相关API
const executionTraceApi = {
  // 获取执行跟踪列表
  getExecutionTraceList: (params: any = {}) => {
    console.log('[executionTraceApi] getExecutionTraceList 被调用', params)
    return request.get<any, ExecutionTrace[]>('/execution-trace/list', { params })
  },
  
  // 获取执行跟踪详情
  getExecutionTraceById: (traceId: string) => {
    console.log(`[executionTraceApi] getExecutionTraceById 被调用 traceId=${traceId}`)
    return request.get<any, ExecutionTrace>(`/execution-trace/${traceId}`)
  }
}

export default executionTraceApi
