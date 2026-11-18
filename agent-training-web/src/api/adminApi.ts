import request from '@/utils/request'
import type { UserDTO } from '@/api/userApi'
import type { Task } from '@/api/types'
import type { AuditLogItem } from '@/api/auditApi'

export interface PageResult<T> {
  items: T[]
  total: number
  page: number
  pageSize: number
}

export interface WorkflowRunMetrics {
  queued: number
  claimed: number
  running: number
  auditPending: number
  oldestWaitMs: number | null
}

export interface StudentWorkflowRecord {
  id?: string
  userId?: string
  taskId?: string
  mode?: string
  name?: string
  graphData?: string
  completedSteps?: string
  currentStepIndex?: number
  protocolVersion?: string
  lastRunId?: string
  status?: string
  createdAt?: string
  updatedAt?: string
}

export interface ExecutionTraceRecord {
  id?: string
  userId?: string
  taskId?: string
  workflowId?: string
  runId?: string
  executionMode?: string
  status?: string
  inputs?: any
  outputs?: any
  parsedLogs?: any
  durationMs?: number
  conversationId?: string
  createdAt?: string
  updatedAt?: string
}

export interface ExecutionSnapshotRecord {
  id?: string
  executionTraceId?: string
  userId?: string
  taskId?: string
  nodeId?: string
  nodeIndex?: number
  snapshotData?: any
  createdAt?: string
}

const adminApi = {
  workflowRunMetrics: (signal: AbortSignal) => request.get<unknown, WorkflowRunMetrics>(
    '/lab/admin/runtime-metrics', { signal, silentError: true }
  ),
  users: {
    list: (params: any) => request.get<any, PageResult<UserDTO>>('/admin/users', { params }),
    get: (id: string) => request.get<any, UserDTO>(`/admin/users/${id}`),
    create: (data: Partial<UserDTO>) => request.post<any, UserDTO>('/admin/users', data),
    update: (id: string, data: Partial<UserDTO>) => request.patch<any, UserDTO>(`/admin/users/${id}`, data),
    delete: (id: string) => request.delete<void>(`/admin/users/${id}`),
    batchDelete: (ids: string[]) => request.post<any, void>('/admin/users/batch-delete', ids)
  },
  tasks: {
    list: (params: any) => request.get<any, PageResult<Task>>('/admin/tasks', { params }),
    get: (id: string) => request.get<any, Task>(`/admin/tasks/${id}`),
    create: (data: Partial<Task>) => request.post<any, Task>('/admin/tasks', data),
    update: (id: string, data: Partial<Task>) => request.patch<any, Task>(`/admin/tasks/${id}`, data),
    delete: (id: string) => request.delete<void>(`/admin/tasks/${id}`),
    batchDelete: (ids: string[]) => request.post<any, void>('/admin/tasks/batch-delete', ids)
  },
  studentWorkflows: {
    list: (params: any) => request.get<any, PageResult<StudentWorkflowRecord>>('/admin/student-workflows', { params }),
    get: (id: string) => request.get<any, StudentWorkflowRecord>(`/admin/student-workflows/${id}`),
    create: (data: Partial<StudentWorkflowRecord>) => request.post<any, StudentWorkflowRecord>('/admin/student-workflows', data),
    update: (id: string, data: Partial<StudentWorkflowRecord>) => request.patch<any, StudentWorkflowRecord>(`/admin/student-workflows/${id}`, data),
    delete: (id: string) => request.delete<void>(`/admin/student-workflows/${id}`),
    batchDelete: (ids: string[]) => request.post<any, void>('/admin/student-workflows/batch-delete', ids)
  },
  executionTraces: {
    list: (params: any) => request.get<any, PageResult<ExecutionTraceRecord>>('/admin/execution-traces', { params }),
    get: (id: string) => request.get<any, ExecutionTraceRecord>(`/admin/execution-traces/${id}`),
    create: (data: Partial<ExecutionTraceRecord>) => request.post<any, ExecutionTraceRecord>('/admin/execution-traces', data),
    update: (id: string, data: Partial<ExecutionTraceRecord>) => request.patch<any, ExecutionTraceRecord>(`/admin/execution-traces/${id}`, data),
    delete: (id: string) => request.delete<void>(`/admin/execution-traces/${id}`),
    batchDelete: (ids: string[]) => request.post<any, void>('/admin/execution-traces/batch-delete', ids)
  },
  executionSnapshots: {
    list: (params: any) => request.get<any, PageResult<ExecutionSnapshotRecord>>('/admin/execution-snapshots', { params }),
    get: (id: string) => request.get<any, ExecutionSnapshotRecord>(`/admin/execution-snapshots/${id}`)
  },
  audit: {
    logs: (params: any) => request.get<any, PageResult<AuditLogItem>>('/admin/audit/logs', { params })
  }
}

export default adminApi
