/**
 * 全局通知中心组合逻辑：拉取执行告警、App 池健康告警并维护未读状态。
 * 供 HeaderActions/NotificationCenter 复用，通知来源聚合在这里。
 */
import { ref, computed } from 'vue'
import executionTraceApi from '@/api/executionTraceApi'
import workflowPoolApi from '@/api/workflowPoolApi'
import auditApi from '@/api/auditApi'
import type { PoolStats } from '@/api/workflowPoolApi'
import type { RouteLocationRaw } from 'vue-router'

// ---- types ----

export interface NotificationItem {
  id: string
  group: 'pending' | 'dynamic' | 'system'
  icon: string
  title: string
  description: string
  timestamp: string | null
  status?: 'fail' | 'pending' | 'success' | 'system'
  severity: 'normal' | 'warning' | 'critical'
  actionLabel?: string
  actionRoute?: RouteLocationRaw
}

// ---- module-level shared state (singleton) ----

const notifications = ref<NotificationItem[]>([])
const lastSeenIds = ref<string[]>(loadLastSeenIds())

const unreadCount = computed(() => {
  if (notifications.value.length === 0) return 0
  const seen = new Set(lastSeenIds.value)
  return notifications.value.filter(n => !seen.has(n.id)).length
})

function markAllSeen() {
  if (notifications.value.length === 0) return
  const currentIds = new Set(notifications.value.map(n => n.id))
  lastSeenIds.value = [...currentIds]
  saveLastSeenIds(lastSeenIds.value)
}

// ---- composable ----

export function useNotifications() {
  let idCounter = 0
  const nid = (key: string) => `n_${key}_${idCounter++}_${Date.now()}`

  async function fetchNotifications(userId: string, role: string, isAdmin: boolean) {
    const items: NotificationItem[] = []

    const isStudent = role === 'student'
    const isTeacher = role === 'teacher' || role === 'admin'

    if (isStudent) {
      try {
        const failedList = await executionTraceApi.getExecutionTraceList({ userId, status: 'failed', page: 0, size: 3 })
        if (failedList.items?.length) {
          const latest = failedList.items[0]
          items.push({
            id: nid('pending_failed'),
            group: 'pending',
            icon: 'WarningFilled',
            title: '最近一次执行失败',
            description: latest.taskId ? `任务 ${latest.taskId.slice(0, 8)}… 执行失败，点击查看详情` : '有执行记录失败，建议复盘',
            timestamp: latest.createdAt || null,
            status: 'fail',
            severity: 'critical',
            actionLabel: '去处理',
            actionRoute: { name: 'learning-execution-trace' }
          })
        }
      } catch { /* graceful */ }

      try {
        const stats = await executionTraceApi.getDashboardStats({ userId })
        if (stats.successRate != null && stats.successRate < 0.5 && stats.totalCount > 3) {
          items.push({
            id: nid('pending_low_rate'),
            group: 'pending',
            icon: 'TrendCharts',
            title: '成功率偏低',
            description: `近期成功率 ${(stats.successRate * 100).toFixed(0)}%，建议回顾失败案例并优化`,
            timestamp: null,
            status: 'pending',
            severity: 'warning'
          })
        }
      } catch { /* graceful */ }

      try {
        const list = await executionTraceApi.getExecutionTraceList({ userId, page: 0, size: 5 })
        for (const trace of (list.items || []).slice(0, 5)) {
          const s = trace.status?.toLowerCase()
          items.push({
            id: nid(`dyn_${trace.id}`),
            group: 'dynamic',
            icon: s === 'succeeded' ? 'CircleCheckFilled' : s === 'failed' ? 'CircleCloseFilled' : 'Loading',
            title: s === 'succeeded' ? '执行成功' : s === 'failed' ? '执行失败' : '执行中',
            description: trace.taskId ? `任务 ${trace.taskId.slice(0, 8)}…` : '执行记录已更新',
            timestamp: trace.createdAt || null,
            status: s === 'succeeded' ? 'success' : s === 'failed' ? 'fail' : 'pending',
            severity: 'normal'
          })
        }
      } catch { /* graceful */ }

      items.push({
        id: nid('sys_welcome'),
        group: 'system',
        icon: 'InfoFilled',
        title: '欢迎使用 Agent 实训平台',
        description: '从实训首页选择任务开始练习，或继续未完成的任务',
        timestamp: null,
        severity: 'normal'
      })
    }

    if (isTeacher) {
      try {
        const overview = await executionTraceApi.getTeacherOverview(7)
        for (const task of (overview.tasks || [])) {
          if (task.failed > task.succeeded && task.total > 5) {
            items.push({
              id: nid(`pending_task_${task.taskId}`),
              group: 'pending',
              icon: 'Warning',
              title: `任务 "${task.taskName}" 失败率偏高`,
              description: `成功 ${task.succeeded} / 失败 ${task.failed}，建议检查任务配置`,
              timestamp: null,
              status: 'fail',
              severity: 'warning',
              actionLabel: '查看',
              actionRoute: { name: 'workspace-execution-manage', query: { taskId: task.taskId } }
            })
          }
        }
        if (overview.todayCount === 0 && overview.totalRuns > 0) {
          items.push({
            id: nid('pending_no_today'),
            group: 'pending',
            icon: 'Warning',
            title: '今日暂无执行记录',
            description: `过去 7 天共有 ${overview.totalRuns} 次执行，关注学生活跃度`,
            timestamp: null,
            severity: 'normal'
          })
        }
      } catch { /* graceful */ }

      try {
        const list = await executionTraceApi.getTeacherExecutions({ page: 0, size: 8 })
        for (const trace of (list.items || []).slice(0, 8)) {
          const s = trace.status?.toLowerCase()
          items.push({
            id: nid(`dyn_t_${trace.id}`),
            group: 'dynamic',
            icon: s === 'succeeded' ? 'CircleCheckFilled' : s === 'failed' ? 'CircleCloseFilled' : 'Loading',
            title: s === 'succeeded' ? '学生执行成功' : s === 'failed' ? '学生执行失败' : '执行中',
            description: trace.userId ? `用户 ${trace.userId.slice(0, 8)}…` : '执行记录已更新',
            timestamp: trace.createdAt || null,
            status: s === 'succeeded' ? 'success' : s === 'failed' ? 'fail' : 'pending',
            severity: 'normal'
          })
        }
      } catch { /* graceful */ }

      if (isAdmin) {
        const poolItems = await fetchPoolHealthItems(nid)
        items.push(...poolItems)

        try {
          const logs = await auditApi.getLogs({ page: 0, size: 5 })
          for (const log of (logs.items || []).slice(0, 3)) {
            if (log.action?.toLowerCase().includes('role') || log.action?.toLowerCase().includes('permission')) {
              items.push({
                id: nid(`audit_${log.id}`),
                group: 'system',
                icon: 'Lock',
                title: `权限变更: ${log.action}`,
                description: log.operatorId ? `操作人: ${log.operatorId.slice(0, 8)}…` : '系统操作',
                timestamp: log.createdAt ?? null,
                severity: 'normal'
              })
            }
          }
        } catch { /* graceful */ }
      }
    }

    notifications.value = items
  }

  return { notifications, lastSeenIds, unreadCount, markAllSeen, fetchNotifications }
}

// ---- local helpers ----

function loadLastSeenIds(): string[] {
  try {
    const raw = localStorage.getItem('app_last_seen_ids')
    return raw ? JSON.parse(raw) : []
  } catch {
    return []
  }
}

function saveLastSeenIds(ids: string[]) {
  try {
    localStorage.setItem('app_last_seen_ids', JSON.stringify(ids))
  } catch { /* quota exceeded */ }
}

async function fetchPoolHealthItems(nid: (key: string) => string): Promise<NotificationItem[]> {
  const items: NotificationItem[] = []

  try {
    const poolStats: PoolStats[] = await workflowPoolApi.getAdminStats(undefined, true)
    for (const ps of poolStats) {
      if (ps.idleCount < 2) {
        items.push({
          id: nid(`pending_pool_${ps.appMode}`),
          group: 'pending',
          icon: 'Warning',
          title: `App 池 "${ps.appMode}" 空闲槽位不足`,
          description: `空闲 ${ps.idleCount} / 占用 ${ps.busyCount}，可能影响学生实验`,
          timestamp: null,
          status: 'pending',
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
              group: 'pending',
              icon: 'Clock',
              title: `槽位 ${slot.appId.slice(0, 8)}… 长时间占用`,
              description: `已锁定 ${Math.floor(lockedMs / 60000)} 分钟，可能是僵尸锁`,
              timestamp: slot.lockedAt,
              status: 'pending',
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
          group: 'pending',
          icon: 'List',
          title: `队列 "${qs.appMode}" 积压`,
          description: `排队 ${qs.queueSize}，丢弃 ${qs.droppedCount}`,
          timestamp: null,
          status: 'pending',
          severity: 'warning'
        })
      }
    }
  } catch { /* graceful */ }

  return items
}
