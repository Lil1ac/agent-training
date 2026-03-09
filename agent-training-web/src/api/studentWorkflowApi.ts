import request from '@/utils/request'
import type { StudentWorkflow, ExecuteStudentWorkflowRequest, ExecuteChatWorkflowRequest } from './types'

export interface StandardViewResponse {
  taskId: string
  graphData: any
  parameters?: any
}

/** 教师端：学生×任务进度项 */
export interface TeacherProgressItem {
  userId: string
  taskId: string
  progressStatus: string
  lastRunId: string | null
}

// 学生工作流相关API
const studentWorkflowApi = {
  // 获取学生工作流列表
  getAllWorkflows: (userId?: string) => {
    let url = '/student-workflow/list'
    if (userId) {
      url += `?userId=${userId}`
    }
    return request.get<any, StudentWorkflow[]>(url)
  },
  
  // 获取学生工作流详情
  getStudentWorkflowById: (id: string) => {
    return request.get<any, StudentWorkflow>(`/student-workflow/${id}`)
  },
  
  // 根据userId和taskId获取学生工作流 (自动创建)
  getOrCreateStudentWorkflow: (userId: string, taskId: string) => {
    return request.get<any, StudentWorkflow>(`/student-workflow/query?userId=${userId}&taskId=${taskId}`)
  },
  
  // 保存学生工作流
  saveStudentWorkflow: (workflow: Partial<StudentWorkflow>) => {
    return request.post<any, StudentWorkflow>('/student-workflow/save', workflow)
  },
  
  // 执行学生工作流（原 Console API 方式，保留）
  executeWorkflow: (requestBody: ExecuteStudentWorkflowRequest) => {
    return request.post<any, any>('/student-workflow/execute', requestBody)
  },

  /** 学生工作流流式执行 URL（原 Console API 方式），供 fetch/SSE 使用 */
  studentWorkflowStreamUrl: '/api/student-workflow/execute/stream',

  /** 聊天工作流多轮对话流式执行 URL，供 fetch/SSE 使用 */
  studentWorkflowChatStreamUrl: '/api/student-workflow/execute/chat/stream',

  /** 自由模式（代码保留未使用）：直接执行 / 流式 */
  executeWorkflowFreeMode: (requestBody: ExecuteStudentWorkflowRequest) => {
    return request.post<any, any>('/free-mode/execute', requestBody)
  },
  freeModeStreamUrl: '/api/free-mode/execute/stream',

  // 删除学生工作流
  deleteWorkflow: (id: string) => {
    console.log(`[studentWorkflowApi] deleteWorkflow 被调用 id=${id}`)
    return request.delete<any, void>(`/student-workflow/${id}`)
  },

  /** 教师端：获取所有学生×任务进度列表（仅进度状态）。taskId 可选 */
  getTeacherProgressList: (params?: { taskId?: string }) => {
    return request.get<any, TeacherProgressItem[]>('/student-workflow/teacher/progress-list', { params })
  }
}

export default studentWorkflowApi
