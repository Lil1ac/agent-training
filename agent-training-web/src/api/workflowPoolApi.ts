import request from '@/utils/request'

/**
 * fetch 版 EventSource，支持自定义 Authorization header（原生 EventSource 不支持 Header）。
 */
export class FetchEventSource {
  private controller: AbortController
  public onopen: (() => void) | null = null
  public onerror: ((e: Event) => void) | null = null
  private listeners: Map<string, Array<(e: MessageEvent) => void>> = new Map()

  constructor(url: string) {
    this.controller = new AbortController()
    const customToken = localStorage.getItem('custom_auth_token')
    const headers: Record<string, string> = {}
    if (customToken) headers['Authorization'] = `Bearer ${customToken}`

    fetch(url, {
      headers,
      signal: this.controller.signal,
      credentials: 'include'
    }).then(async (response) => {
      if (!response.ok) {
        this.onerror?.(new Event('error'))
        return
      }
      this.onopen?.()
      const reader = response.body?.getReader()
      const decoder = new TextDecoder()
      let buffer = ''
      while (reader) {
        const { done, value } = await reader.read()
        if (done) break
        buffer += decoder.decode(value, { stream: true })
        const events = buffer.split(/\r?\n\r?\n/)
        buffer = events.pop() ?? ''
        for (const rawEvent of events) {
          this.dispatchEventBlock(rawEvent)
        }
      }
      if (buffer.trim()) this.dispatchEventBlock(buffer)
    }).catch(() => {
      if (!this.controller.signal.aborted) this.onerror?.(new Event('error'))
    })
  }

  addEventListener(type: string, fn: (e: MessageEvent) => void) {
    if (!this.listeners.has(type)) this.listeners.set(type, [])
    this.listeners.get(type)!.push(fn)
  }

  close() {
    this.controller.abort()
  }

  private dispatchEventBlock(rawEvent: string) {
    let eventName = 'message'
    const dataLines: string[] = []
    for (const rawLine of rawEvent.split(/\r?\n/)) {
      const line = rawLine.trim()
      if (line.startsWith('event:')) eventName = line.slice(6).trim() || 'message'
      if (line.startsWith('data:')) dataLines.push(line.slice(5).trim())
    }
    const data = dataLines.join('\n')
    if (!data) return
    const event = new MessageEvent(eventName, { data })
    this.listeners.get('message')?.forEach(fn => fn(event))
    if (eventName !== 'message') this.listeners.get(eventName)?.forEach(fn => fn(event))
  }
}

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
