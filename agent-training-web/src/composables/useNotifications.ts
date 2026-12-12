/**
 * 全局通知中心组合逻辑：拉取执行与审计通知并维护未读状态。
 * 供 HeaderActions/NotificationCenter 复用，通知来源聚合在这里。
 */
import { ref, computed } from 'vue'
import executionTraceApi from '@/api/executionTraceApi'
import { runResultLabels } from '@/api/runInbox'
import auditApi from '@/api/auditApi'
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

function describeRun(status?: string) {
  const code = status?.toUpperCase() as keyof typeof runResultLabels
  const style = code === 'SUCCEEDED' ? 'success' : code === 'FAILED' ? 'fail' : 'pending'
  return {
    title: runResultLabels[code] ?? '运行中',
    icon: style === 'success' ? 'CircleCheckFilled' : style === 'fail' ? 'CircleCloseFilled' : 'InfoFilled',
    status: style as NotificationItem['status'],
  }
}

/** 每个顶栏持有当前账号的视图，切换身份后丢弃旧请求。 */
export function useNotifications() {
  const notifications = ref<NotificationItem[]>([])
  const lastSeenIds = ref<string[]>([])
  let storageKey = ''
  let revision = 0
  const unreadCount = computed(() => notifications.value.filter(n => !lastSeenIds.value.includes(n.id)).length)

  function reset(key: string) {
    revision++
    storageKey = 'notification_summary_seen_' + key
    notifications.value = []
    lastSeenIds.value = loadLastSeenIds(storageKey)
  }

  function markAllSeen() {
    lastSeenIds.value = notifications.value.map(item => item.id)
    try {
      localStorage.setItem(storageKey, JSON.stringify(lastSeenIds.value))
    } catch { /* 浏览器禁用存储时保留当前会话状态。 */ }
  }

  async function fetchNotifications(userId: string, role: string, isAdmin: boolean) {
    const current = ++revision
    const items: NotificationItem[] = []

    const isStudent = role === 'student'
    const isTeacher = role === 'teacher' || role === 'admin'

    if (isStudent) {
      try {
        const failedList = await executionTraceApi.getExecutionTraceList({ userId, status: 'FAILED', page: 1, size: 1 })
        if (failedList.items?.length) {
          const latest = failedList.items[0]
          items.push({
            id: `pending_failed_${latest.id}`,
            group: 'pending',
            icon: 'WarningFilled',
            title: '最近一次执行失败',
            description: latest.taskId ? `任务 ${latest.taskId.slice(0, 8)}… 执行失败，点击查看详情` : '有执行记录失败，建议复盘',
            timestamp: latest.createdAt || null,
            status: 'fail',
            severity: 'critical',
            actionLabel: '去处理',
            actionRoute: { name: 'learning-execution-trace', query: { traceId: latest.id } }
          })
        }
      } catch { /* graceful */ }

      try {
        const stats = await executionTraceApi.getDashboardStats({ userId })
        if (stats.successRate != null && stats.successRate < 0.5 && stats.totalCount > 3) {
          items.push({
            id: 'pending_low_rate',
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
        const list = await executionTraceApi.getExecutionTraceList({ userId, page: 1, size: 5 })
        for (const trace of (list.items || []).slice(0, 5)) {
          const run = describeRun(trace.status)
          items.push({
            id: `dyn_${trace.id}`,
            group: 'dynamic',
            ...run,
            description: trace.taskId ? `任务 ${trace.taskId.slice(0, 8)}…` : '执行记录已更新',
            timestamp: trace.createdAt || null,
            severity: 'normal'
          })
        }
      } catch { /* graceful */ }

      items.push({
        id: 'sys_welcome',
        group: 'system',
        icon: 'InfoFilled',
        title: '欢迎使用 Agent 学习平台',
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
              id: `pending_task_${task.taskId}`,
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
            id: 'pending_no_today',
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
        const list = await executionTraceApi.getTeacherExecutions({ page: 1, size: 8 })
        for (const trace of (list.items || []).slice(0, 8)) {
          const run = describeRun(trace.status)
          items.push({
            id: `dyn_t_${trace.id}`,
            group: 'dynamic',
            ...run,
            title: `学生${run.title}`,
            description: trace.userId ? `用户 ${trace.userId.slice(0, 8)}…` : '执行记录已更新',
            timestamp: trace.createdAt || null,
            severity: 'normal'
          })
        }
      } catch { /* graceful */ }

      if (isAdmin) {

        try {
          const logs = await auditApi.getLogs({ page: 0, size: 5 })
          for (const log of (logs.items || []).slice(0, 3)) {
            if (log.action?.toLowerCase().includes('role') || log.action?.toLowerCase().includes('permission')) {
              items.push({
                id: `audit_${log.id}`,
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

    if (current === revision) notifications.value = items
  }

  return { notifications, reset, unreadCount, markAllSeen, fetchNotifications }
}

// ---- local helpers ----

function loadLastSeenIds(key: string): string[] {
  try {
    const raw = localStorage.getItem(key)
    const ids: unknown = raw ? JSON.parse(raw) : []
    return Array.isArray(ids) ? ids.filter((id): id is string => typeof id === 'string') : []
  } catch {
    return []
  }
}
