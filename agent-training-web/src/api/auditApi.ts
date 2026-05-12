import request from '@/utils/request'

export interface AuditLogItem {
  id: number
  operatorId?: string
  action: string
  targetId?: string
  summary?: string
  ip?: string
  createdAt?: string
}

export interface AuditLogListResponse {
  items: AuditLogItem[]
  total: number
  page: number
  pageSize: number
}

const auditApi = {
  /** 管理端：分页查询操作审计日志 */
  getLogs: (params: { operatorId?: string; action?: string; from?: string; to?: string; page?: number; size?: number }) => {
    return request.get<any, AuditLogListResponse>('/admin/audit/logs', { params })
  }
}

export default auditApi
