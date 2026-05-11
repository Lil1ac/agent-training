import request from '@/utils/request'

export interface SystemStatus {
  gateway: { ok: boolean; message?: string }
  nacos: { ok: boolean; message?: string }
  dify: { ok: boolean; message?: string }
}

const healthApi = {
  getStatus(): Promise<SystemStatus> {
    return request.get<any, SystemStatus>('/health/status')
  }
}

export default healthApi
