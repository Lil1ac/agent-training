import request from '@/utils/request'
import type { DifyApp, CreateAppRequest, TestConnectionRequest } from '@/interface/DifyApp'

export interface PageResult<T> {
  items: T[]
  total: number
  page: number
  pageSize: number
}

const appApi = {
  // 获取应用列表
  getAppList: () => {
    return request.get<any, DifyApp[]>('/app/app-list')
  },

  getAppPage: (params: { page: number; pageSize: number; keyword?: string }) => {
    return request.get<any, PageResult<DifyApp>>('/app/app-list-page', { params })
  },

  // 创建应用
  createApp: (data: any) => {
    const payload: CreateAppRequest = {
      appName: data.name,
      appMode: data.mode,
      description: data.description
    }
    return request.post<any, DifyApp>('/app/create', payload)
  },

  // Create API Key
  createApiKey: (appId: string) => {
    return request.post<any, any>('/app/api-key', { appId })
  },

  // Delete App
  deleteApp: (appId: string) => {
    return request.delete<any, any>(`/app/${appId}`)
  },

  // 测试连接
  testConnection: (data: TestConnectionRequest) => {
    return request.post<any, any>('/app/test-connection', data)
  }
}

export default appApi
