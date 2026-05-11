import { computed, ref, watch } from 'vue'
import { defineStore } from 'pinia'
import type { RouteLocationRaw } from 'vue-router'
import executionTraceApi from '@/api/executionTraceApi'
import workflowPoolApi from '@/api/workflowPoolApi'
import auditApi from '@/api/auditApi'
import type { PoolStats } from '@/api/workflowPoolApi'

// ---------- helpers ----------

function load<T>(key: string, fallback: T): T {
  try {
    const raw = localStorage.getItem(key)
    return raw != null ? (JSON.parse(raw) as T) : fallback
  } catch {
    return fallback
  }
}

function save(key: string, value: unknown) {
  try {
    localStorage.setItem(key, JSON.stringify(value))
  } catch { /* quota exceeded — ignore */ }
}

// ---------- types ----------

export interface RecentVisit {
  title: string
  route: RouteLocationRaw
  icon?: string
}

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

// ---------- helpers ----------

type Theme = 'system' | 'light' | 'dark'
type Density = 'comfortable' | 'compact'

function applyTheme(theme: Theme) {
  const root = document.documentElement
  const isDark = theme === 'dark' || (theme === 'system' && window.matchMedia('(prefers-color-scheme: dark)').matches)
  root.setAttribute('data-theme', isDark ? 'dark' : 'light')
  root.classList.toggle('dark', isDark)
}

function applyDensity(density: Density) {
  document.documentElement.setAttribute('data-density', density)
}

function relativeTime(iso: string | null): string {
  if (!iso) return ''
  const diff = Date.now() - new Date(iso).getTime()
  const mins = Math.floor(diff / 60000)
  if (mins < 1) return '刚刚'
  if (mins < 60) return `${mins}分钟前`
  const hours = Math.floor(mins / 60)
  if (hours < 24) return `${hours}小时前`
  const days = Math.floor(hours / 24)
  if (days < 7) return `${days}天前`
  return new Date(iso).toLocaleDateString('zh-CN')
}

// ---------- store ----------

export const useAppStore = defineStore('app', () => {
  // --- preferences ---
  const theme = ref<Theme>(load<Theme>('app_theme', 'system'))
  const density = ref<Density>(load<Density>('app_density', 'comfortable'))

  // --- notification state ---
  const notifications = ref<NotificationItem[]>([])
  const lastSeenIds = ref<string[]>(load<string[]>('app_last_seen_ids', []))

  const unreadCount = computed(() => {
    if (notifications.value.length === 0) return 0
    const seen = new Set(lastSeenIds.value)
    return notifications.value.filter(n => !seen.has(n.id)).length
  })

  // --- recent visits ---
  const recentVisits = ref<RecentVisit[]>(load<RecentVisit[]>('app_recent_visits', []))

  function recordVisit(entry: RecentVisit) {
    const filtered = recentVisits.value.filter(v => {
      const existing = typeof v.route === 'object' && 'name' in v.route ? v.route.name : null
      const incoming = typeof entry.route === 'object' && 'name' in entry.route ? entry.route.name : null
      return existing !== incoming
    })
    recentVisits.value = [entry, ...filtered].slice(0, 10)
    save('app_recent_visits', recentVisits.value)
  }

  function markAllSeen() {
    if (notifications.value.length === 0) return
    const currentIds = new Set(notifications.value.map(n => n.id))
    lastSeenIds.value = [...currentIds]
    save('app_last_seen_ids', lastSeenIds.value)
  }

  // --- side effects ---
  watch(theme, (t) => { applyTheme(t); save('app_theme', t) }, { immediate: true })
  watch(density, (d) => { applyDensity(d); save('app_density', d) }, { immediate: true })
  // Watch OS color scheme when theme is 'system'
  if (typeof window !== 'undefined') {
    window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => {
      if (theme.value === 'system') applyTheme('system')
    })
  }

  // --- notification fetching ---

  async function fetchNotifications(userId: string, role: string, isAdmin: boolean) {
    const items: NotificationItem[] = []
    let idCounter = 0
    const nid = (key: string) => `n_${key}_${idCounter++}_${Date.now()}`

    const isStudent = role === 'student'
    const isTeacher = role === 'teacher' || role === 'admin'

    if (isStudent) {
      // Pending: last run failed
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

      // Pending: low success rate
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

      // Dynamic: recent executions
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

      // System: placeholder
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
      // Pending: teacher overview anomalies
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

      // Dynamic: recent teacher executions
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

      // Admin-only pool checks
      if (isAdmin) {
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
            // Long-running locks (>30 min)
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

        // System: permission changes from audit log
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

  return {
    theme,
    density,
    notifications,
    lastSeenIds,
    unreadCount,
    recentVisits,
    recordVisit,
    markAllSeen,
    fetchNotifications,
    relativeTime
  }
})
