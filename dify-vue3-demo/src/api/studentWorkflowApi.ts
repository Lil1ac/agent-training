import request from '@/utils/request'
import type { StudentWorkflow, ExecuteStudentWorkflowRequest } from './types'

export interface StandardViewResponse {
  taskId: string
  graphData: any
  parameters?: any
}

// 学生工作流相关API
const studentWorkflowApi = {
  // 获取学生工作流列表
  getAllWorkflows: (userId?: string) => {
    console.log(`[studentWorkflowApi] getAllWorkflows 被调用 userId=${userId}`)
    let url = '/student-workflow/list'
    if (userId) {
      url += `?userId=${userId}`
    }
    return request.get<any, StudentWorkflow[]>(url)
  },
  
  // 获取学生工作流详情
  getStudentWorkflowById: (id: string) => {
    console.log(`[studentWorkflowApi] getStudentWorkflowById 被调用 id=${id}`)
    return request.get<any, StudentWorkflow>(`/student-workflow/${id}`)
  },
  
  // 根据userId和taskId获取学生工作流 (自动创建)
  getOrCreateStudentWorkflow: (userId: string, taskId: string) => {
    console.log(`[studentWorkflowApi] getOrCreateStudentWorkflow 被调用 userId=${userId} taskId=${taskId}`)
    return request.get<any, StudentWorkflow>(`/student-workflow/query?userId=${userId}&taskId=${taskId}`)
  },
  
  // 保存学生工作流
  saveStudentWorkflow: (workflow: Partial<StudentWorkflow>) => {
    console.log('[studentWorkflowApi] saveStudentWorkflow 被调用', workflow)
    return request.post<any, StudentWorkflow>('/student-workflow/save', workflow)
  },
  
  // 执行学生工作流
  executeWorkflow: (requestBody: ExecuteStudentWorkflowRequest) => {
    console.log('[studentWorkflowApi] executeWorkflow 被调用', requestBody)
    return request.post<any, any>('/student-workflow/execute', requestBody)
  },
  
  // 删除学生工作流
  deleteWorkflow: (id: string) => {
    console.log(`[studentWorkflowApi] deleteWorkflow 被调用 id=${id}`)
    return request.delete<any, void>(`/student-workflow/${id}`)
  }
}

export default studentWorkflowApi
