import request from '@/utils/request'
import type { ExecutionTrace } from './types'

export interface ExecutionTraceListResponse {
  list: ExecutionTrace[]
  total: number
}

// 执行跟踪相关API
const executionTraceApi = {
  /** 分页查询执行记录，userId 必填，taskId/keyword/status 可选 */
  getExecutionTraceList: (params: { userId: string; taskId?: string; page?: number; size?: number; keyword?: string; status?: string }) => {
    return request.get<any, ExecutionTraceListResponse>('/execution-trace/list', { params })
  },

  // 获取执行跟踪详情（本系统存储的记录）
  getExecutionTraceById: (traceId: string) => {
    return request.get<any, ExecutionTrace>(`/execution-trace/${traceId}`)
  },

  /** 从 Dify 拉取某次运行的实时状态与 outputs（Execution 模块） */
  getRunDetail: (taskId: string, workflowRunId: string) => {
    return request.get<any, any>(`/execution-trace/run-detail`, { params: { taskId, workflowRunId } })
  },

  /** 按任务聚合执行统计 */
  getStats: (taskId: string) => {
    return request.get<any, { total: number; succeeded: number; failed: number; stopped: number; avgDurationMs?: number }>('/execution-trace/stats', { params: { taskId } })
  }
}

export default executionTraceApi
