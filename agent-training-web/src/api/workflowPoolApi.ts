import request, { FetchEventSource } from '@/utils/request'

export interface PoolStats {
  appMode: string
  idleCount: number
  busyCount: number
  slots?: PoolSlot[]
}

export interface PoolSlot {
  appId: string
  name?: string | null
  appMode: string
  status: 'idle' | 'busy'
  lockedAt?: string | null
  lockedByUserId?: string | null
}

export interface PoolQueueStats {
  appMode: string
  queueSize: number
  droppedCount: number
}

export interface PoolAuditRecord {
  id: string
  appId?: string | null
  appMode: string
  action: string
  operatorUserId?: string | null
  reason?: string | null
  beforeStatus?: string | null
  afterStatus?: string | null
  createdAt: string
}

const workflowPoolApi = {
  getStats(appMode?: string, includeSlots = false) {
    const qs = appMode ? `?appMode=${encodeURIComponent(appMode)}` : ''
    const suffix = includeSlots ? `${qs ? `${qs}&` : '?'}includeSlots=true` : qs
    return request.get<any, PoolStats[]>(`/lab/pool/stats${suffix}`)
  },
  getAdminStats(appMode?: string, includeSlots = true) {
    const qs = appMode ? `?appMode=${encodeURIComponent(appMode)}` : ''
    const suffix = includeSlots ? `${qs ? `${qs}&` : '?'}includeSlots=true` : qs
    return request.get<any, PoolStats[]>(`/lab/admin/pool/stats${suffix}`)
  },
  getQueueStats(appMode?: string) {
    const qs = appMode ? `?appMode=${encodeURIComponent(appMode)}` : ''
    return request.get<any, PoolQueueStats[]>(`/lab/admin/pool/queue-stats${qs}`)
  },
  getAudits(limit = 50) {
    return request.get<any, PoolAuditRecord[]>(`/lab/admin/pool/audits?limit=${limit}`)
  },
  reclaim(appMode?: string) {
    const qs = appMode ? `?appMode=${encodeURIComponent(appMode)}` : ''
    return request.post<any, { appMode: string; reclaimed: number }>(`/lab/admin/pool/reclaim${qs}`)
  },
  createSlot(payload: { appId: string; appMode: string; reason?: string }) {
    return request.post<any, any>('/lab/admin/pool/slots', payload)
  },
  batchCreate(payload: { count: number; appMode: string }) {
    return request.post<any, { count: number; appIds: string[]; appMode: string; status: string }>('/lab/admin/pool/slots/batch-create', payload)
  },
  batchRemove(count: number, appMode?: string) {
    return request.delete<any, { count: number; appMode: string; status: string }>(`/lab/admin/pool/slots/batch?count=${count}&appMode=${appMode || 'workflow'}`)
  },
  removeSlot(appId: string, reason?: string) {
    const qs = reason ? `?reason=${encodeURIComponent(reason)}` : ''
    return request.delete<any, any>(`/lab/admin/pool/slots/${encodeURIComponent(appId)}${qs}`)
  },
  forceRelease(appId: string, reason?: string) {
    return request.post<any, any>(`/lab/admin/pool/slots/${encodeURIComponent(appId)}/force-release`, { reason })
  },
  subscribeQueue(userId: string) {
    return new FetchEventSource(`/agent/api/lab/pool/queue/subscribe?userId=${encodeURIComponent(userId)}`)
  }
}

export default workflowPoolApi
