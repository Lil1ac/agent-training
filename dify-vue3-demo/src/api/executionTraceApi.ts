import request from '@/utils/request'
import type { ExecutionTrace } from './types'

export interface ExecutionTraceListResponse {
  list: ExecutionTrace[]
  total: number
}

export interface DashboardStatsResponse {
  todayCount: number
  totalCount: number
  successRate: number | null
  avgDurationMs: number | null
  avgTokens: number | null
  satisfiedCount: number
}

// 执行跟踪相关API
const executionTraceApi = {
  /** 分页查询执行记录，userId 必填，taskId/keyword/status/feedback 可选 */
  getExecutionTraceList: (params: { userId: string; taskId?: string; page?: number; size?: number; keyword?: string; status?: string; feedback?: string }) => {
    return request.get<any, ExecutionTraceListResponse>('/execution-trace/list', { params })
  },

  /** 按用户维度的 Dashboard 统计，可选 taskId */
  getDashboardStats: (params: { userId: string; taskId?: string }) => {
    return request.get<any, DashboardStatsResponse>('/execution-trace/dashboard-stats', { params })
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
  },

  /** 更新结果评价：satisfied | unsatisfied */
  updateFeedback: (traceId: string, feedback: 'satisfied' | 'unsatisfied' | null) => {
    return request.patch(`/execution-trace/${traceId}/feedback`, null, { params: feedback != null ? { feedback } : {} })
  }
}

export default executionTraceApi
