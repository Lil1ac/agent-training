import request from '@/utils/request'
import type { ExecutionTrace } from './types'

export interface ExecutionTraceListResponse {
  items: ExecutionTrace[]
  total: number
  page: number
  pageSize: number
}

export interface DashboardStatsResponse {
  todayCount: number
  totalCount: number
  successRate: number | null
  avgDurationMs: number | null
  avgTokens: number | null
  satisfiedCount: number
  succeededCount?: number
  failedCount?: number
  stoppedCount?: number
}

export interface DailyStatItem {
  date: string
  count: number
  succeeded: number
  failed: number
  stopped: number
}

/** 教师工作台概览：单任务摘要 */
export interface TaskOverviewItem {
  taskId: string
  taskName: string
  publishStatus: string
  total: number
  succeeded: number
  failed: number
  stopped: number
  avgDurationMs: number | null
  satisfiedCount: number
}

/** 教师工作台概览：KPI + 近 N 日趋势 + 任务列表 */
export interface TeacherOverviewResponse {
  taskCount: number
  publishedCount: number
  totalRuns: number
  successRate: number | null
  todayCount: number
  dailyStats: DailyStatItem[]
  tasks: TaskOverviewItem[]
}

/** 教师端：按 (userId, taskId) 维度的执行汇总 */
export interface StudentTaskSummaryItem {
  userId: string
  taskId: string
  runCount: number
  succeededCount: number
  failedCount: number
  stoppedCount: number
  lastRunStatus: string | null
  lastRunAt: string | null
}

// 执行跟踪相关API
const executionTraceApi = {
  /** 分页查询执行记录，userId 必填，taskId/keyword/status/feedback/executionMode 可选 */
  getExecutionTraceList: (params: { userId: string; taskId?: string; page?: number; size?: number; keyword?: string; status?: string; feedback?: string; executionMode?: string }) => {
    return request.get<any, ExecutionTraceListResponse>('/execution-trace/list', { params })
  },

  /** 按用户维度的 Dashboard 统计，可选 taskId */
  getDashboardStats: (params: { userId: string; taskId?: string }) => {
    return request.get<any, DashboardStatsResponse>('/execution-trace/dashboard-stats', { params })
  },

  /** 批量获取任务维度的 Dashboard 统计（解决 N+1 问题） */
  getDashboardStatsBatch: (params: { userId: string; taskIds: string[] }) => {
    return request.post<any, Record<string, DashboardStatsResponse>>('/execution-trace/dashboard-stats/batch', params)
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
    return request.get<any, { total: number; succeeded: number; failed: number; stopped: number; avgDurationMs?: number; satisfiedCount?: number }>('/execution-trace/stats', { params: { taskId } })
  },

  /** 批量获取任务统计，用于解决 N+1 查询问题 */
  getStatsBatch: (taskIds: string[]) => {
    return request.post<any, Record<string, { total: number; succeeded: number; failed: number; stopped: number; avgDurationMs?: number; satisfiedCount?: number }>>('/execution-trace/stats/batch', taskIds)
  },

  /** 按执行模式统计：standard / experiment。taskId、userId 可选 */
  getStatsByMode: (params: { taskId?: string; userId?: string }) => {
    return request.get<any, { standard: number; experiment: number }>('/execution-trace/stats/by-mode', { params })
  },

  /** 获取执行快照列表（节点级数据） */
  getExecutionSnapshots: (traceId: string) => {
    return request.get<any, any[]>(`/executions/snapshots`, { params: { traceId } })
  },

  /** 教师端：按日执行次数统计，taskId 可选，from/to 为 yyyy-MM-dd */
  getStatsDaily: (params: { taskId?: string; from?: string; to?: string }) => {
    return request.get<any, DailyStatItem[]>('/execution-trace/stats/daily', { params })
  },

  /** 学生端：按用户近 N 天每日执行次数，taskId 可选 */
  getDashboardStatsDaily: (params: { userId: string; taskId?: string; days?: number }) => {
    return request.get<any, DailyStatItem[]>('/execution-trace/dashboard-stats/daily', { params })
  },

  /** 更新结果评价：satisfied | unsatisfied */
  updateFeedback: (traceId: string, feedback: 'satisfied' | 'unsatisfied' | null) => {
    return request.patch(`/execution-trace/${traceId}/feedback`, null, { params: feedback != null ? { feedback } : {} })
  },

  /** 更新 Bad Case 标记（失败原因）。tag 传空则清除 */
  updateBadCaseTag: (traceId: string, badCaseTag: string | null) => {
    return request.patch(`/execution-trace/${traceId}/bad-case-tag`, null, { params: badCaseTag != null ? { badCaseTag } : {} })
  },

  /** 学生端：按用户统计各 Bad Case 标签数量 */
  getBadCaseStats: (params: { userId: string; taskId?: string }) => {
    return request.get<any, Array<{ tag: string; count: number }>>('/execution-trace/dashboard-stats/bad-case', { params })
  },

  /** 教师端：分页查询执行记录。userId 可选（不传查全部）；taskId/status/keyword/feedback/executionMode 可选 */
  getTeacherExecutions: (params: { userId?: string; taskId?: string; status?: string; keyword?: string; feedback?: string; executionMode?: string; page?: number; size?: number }) => {
    return request.get<any, ExecutionTraceListResponse>('/execution-trace/teacher/executions', { params })
  },

  /** 教师端：导出执行记录报表（CSV），参数同 getTeacherExecutions，返回 blob */
  exportReport: (params: { userId?: string; taskId?: string; status?: string; keyword?: string; feedback?: string; executionMode?: string }) => {
    return request.get('/execution-trace/teacher/report/export', {
      params,
      responseType: 'blob'
    })
  },

  /** 教师端：工作台概览。聚合任务数、已发布数、总执行、成功率、今日执行、近 N 日趋势、任务列表 */
  getTeacherOverview: (days?: number) => {
    return request.get<any, TeacherOverviewResponse>('/execution-trace/teacher/overview', { params: { days: days ?? 7 } })
  },

  /** 教师端：按 (userId, taskId) 聚合执行汇总，用于「学生×任务」进度视图 */
  getTeacherStudentTaskSummary: (params?: { taskId?: string }) => {
    return request.get<any, StudentTaskSummaryItem[]>('/execution-trace/teacher/student-task-summary', { params })
  }
}

export default executionTraceApi
