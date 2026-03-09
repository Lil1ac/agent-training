import request from '@/utils/request'
import type { Task, CreateTaskRequest } from './types'

// 任务管理相关API
const taskApi = {
  // 获取任务列表
  getAllTasks: async () => {
    try {
      const res = await request.get<any, Task[]>('/task/list')
      return res
    } catch (error) {
      console.error('[taskApi] 获取所有任务失败:', error)
      throw error
    }
  },
  
  // 获取任务详情
  getTaskById: async (id: string) => {
    try {
      const res = await request.get<any, Task>(`/task/${id}`)
      return res
    } catch (error) {
      console.error(`[taskApi] 获取任务详情失败 id=${id}:`, error)
      throw error
    }
  },
  
  // 创建任务
  createTask: async (task: CreateTaskRequest) => {
    try {
      const res = await request.post<any, Task>('/task/create', task)
      return res
    } catch (error) {
      console.error('[taskApi] 创建任务失败:', error)
      throw error
    }
  },
  
  // 更新任务
  updateTask: async (id: string, task: Partial<CreateTaskRequest>) => {
    try {
      const res = await request.put<any, Task>(`/task/${id}`, task)
      return res
    } catch (error) {
      console.error(`[taskApi] 更新任务失败 id=${id}:`, error)
      throw error
    }
  },
  
  // 删除任务
  deleteTask: async (id: string) => {
    try {
      const res = await request.delete<any, void>(`/task/${id}`)
      return res
    } catch (error) {
      console.error(`[taskApi] 删除任务失败 id=${id}:`, error)
      throw error
    }
  }
}

export default taskApi
