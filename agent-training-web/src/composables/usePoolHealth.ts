import { ref } from 'vue'
import workflowPoolApi from '@/api/workflowPoolApi'
import type { PoolStats } from '@/api/workflowPoolApi'

export interface PoolHealthItem {
  id: string
  icon: string
  title: string
  description: string
  timestamp: string | null
  severity: 'normal' | 'warning' | 'critical'
  actionLabel?: string
  actionRoute?: import('vue-router').RouteLocationRaw
}

export function usePoolHealth() {
  const poolAlerts = ref<PoolHealthItem[]>([])

  let idCounter = 0
  const nid = (key: string) => `pool_${key}_${idCounter++}_${Date.now()}`

  async function checkPoolHealth() {
    const items: PoolHealthItem[] = []

    try {
      const poolStats: PoolStats[] = await workflowPoolApi.getAdminStats(undefined, true)
      for (const ps of poolStats) {
        if (ps.idleCount < 2) {
          items.push({
            id: nid(`low_${ps.appMode}`),
            icon: 'Warning',
            title: `App 池 "${ps.appMode}" 空闲槽位不足`,
            description: `空闲 ${ps.idleCount} / 占用 ${ps.busyCount}，可能影响学生实验`,
            timestamp: null,
            severity: 'critical',
            actionLabel: '查看',
            actionRoute: { name: 'workspace-pool-monitor' }
          })
        }

        const now = Date.now()
        for (const slot of (ps.slots || [])) {
          if (slot.status === 'busy' && slot.lockedAt) {
            const lockedMs = now - new Date(slot.lockedAt).getTime()
            if (lockedMs > 30 * 60 * 1000) {
              items.push({
                id: nid(`lock_${slot.appId}`),
                icon: 'Clock',
                title: `槽位 ${slot.appId.slice(0, 8)}… 长时间占用`,
                description: `已锁定 ${Math.floor(lockedMs / 60000)} 分钟，可能是僵尸锁`,
                timestamp: slot.lockedAt,
                severity: 'warning'
              })
            }
          }
        }
      }
    } catch { /* graceful */ }

    try {
      const queueStats = await workflowPoolApi.getQueueStats()
      for (const qs of queueStats) {
        if (qs.queueSize > 5) {
          items.push({
            id: nid(`queue_${qs.appMode}`),
            icon: 'List',
            title: `队列 "${qs.appMode}" 积压`,
            description: `排队 ${qs.queueSize}，丢弃 ${qs.droppedCount}`,
            timestamp: null,
            severity: 'warning'
          })
        }
      }
    } catch { /* graceful */ }

    poolAlerts.value = items
    return items
  }

  return { poolAlerts, checkPoolHealth }
}
