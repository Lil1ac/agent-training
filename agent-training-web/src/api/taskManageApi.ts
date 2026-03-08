import request from '@/utils/request'
import type { Task } from '@/api/types'

export interface FromAppTaskRequest {
  difyAppId: string
}

export interface TaskListPageResult {
  items: Task[]
  total: number
  page: number
  pageSize: number
}

const taskManageApi = {
  listAll: async () => {
    return request.get<any, Task[]>('/task/manage/list')
  },
  listPage: async (params: { page: number; pageSize: number; keyword?: string }) => {
    return request.get<any, TaskListPageResult>('/task/manage/list-page', { params })
  },
  getById: async (id: string) => {
    return request.get<any, Task>(`/task/manage/${id}`)
  },
  delete: async (id: string) => {
    return request.delete<void>(`/task/manage/${id}`)
  },
  fromApp: async (payload: FromAppTaskRequest) => {
    return request.post<any, Task>('/task/manage/from-app', payload)
  },
  update: async (id: string, task: Partial<Task>) => {
    return request.put<any, Task>(`/task/manage/${id}`, task)
  },
  pullAnswer: async (id: string) => {
    return request.post<any, Task>(`/task/manage/${id}/pull-answer`, {})
  },
  publish: async (id: string) => {
    return request.post<any, Task>(`/task/manage/${id}/publish`, {})
  },
  unpublish: async (id: string) => {
    return request.post<any, Task>(`/task/manage/${id}/unpublish`, {})
  },
  /** 更新发布任务的展示顺序（拖拽排序后传入有序的 taskId 数组） */
  updateOrder: async (taskIds: string[]) => {
    return request.put<void>('/task/manage/order', taskIds)
  }
}

export default taskManageApi

