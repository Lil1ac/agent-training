/**
 * 全局命令面板组合逻辑：按用户身份组装可跳转命令、最近任务与搜索结果。
 * 供布局层 CommandPalette 使用，不放具体页面内部动作。
 */
import { computed, ref, shallowRef, type Ref } from 'vue'
import { useRouter, type RouteLocationRaw } from 'vue-router'
import taskApi from '@/api/taskApi'
import userApi from '@/api/userApi'
import executionTraceApi from '@/api/executionTraceApi'
import { useAppStore, type RecentVisit } from '@/stores/appStore'

// ---------- types ----------

export interface CommandResult {
  id: string
  title: string
  description: string
  category: 'page' | 'business' | 'action'
  icon?: string
  route?: RouteLocationRaw
  onSelect?: () => void
}

export interface CommandGroup {
  label: string
  items: CommandResult[]
}

// ---------- route page config ----------

interface PageEntry {
  name: string
  title: string
  description: string
  path: string
  adminOnly?: boolean
}

const studentPages: PageEntry[] = [
  { name: 'learning-dashboard', title: '实训首页', description: '查看学习计划和最近执行', path: '/learning/dashboard' },
  { name: 'learning-execution-trace', title: '我的执行记录', description: '查看历史运行和追踪详情', path: '/learning/execution-trace' },
  { name: 'learning-my-statistics', title: '我的统计', description: '查看练习统计和任务表现', path: '/learning/my-statistics' }
]

const teacherPages: PageEntry[] = [
  { name: 'workspace-dashboard', title: '教师工作台', description: '查看教学概览和快捷入口', path: '/workspace' },
  { name: 'workspace-task-manage', title: '任务配置', description: '管理任务、协议和答案图', path: '/workspace/task-manage' },
  { name: 'workspace-execution-manage', title: '执行记录与报表', description: '筛选运行记录和导出报表', path: '/workspace/execution-manage' },
  { name: 'workspace-student-task-progress', title: '学生任务进度', description: '查看学生和任务完成情况', path: '/workspace/student-task-progress' },
  { name: 'workspace-statistics', title: '执行统计', description: '查看趋势、热力和成功率', path: '/workspace/statistics' },
  { name: 'workspace-user-manage', title: '用户管理', description: '筛选用户并调整角色', path: '/workspace/user-manage', adminOnly: true },
  { name: 'workspace-pool-monitor', title: 'App 池监控', description: '查看池负载和槽位状态', path: '/workspace/pool-monitor', adminOnly: true },
  { name: 'workspace-audit-log', title: '操作审计', description: '查看关键操作记录', path: '/workspace/audit-log', adminOnly: true }
]

const adminPages: PageEntry[] = [
  { name: 'admin-overview', title: '管理概览', description: '查看管理端入口和核心数据范围', path: '/admin' },
  { name: 'admin-users', title: '用户管理', description: '维护账号、角色和基础资料', path: '/admin/users' },
  { name: 'admin-tasks', title: '任务数据', description: '维护任务仓库和发布状态', path: '/admin/tasks' },
  { name: 'admin-student-workflows', title: '学生工作流', description: '维护学生工作流与进度数据', path: '/admin/student-workflows' },
  { name: 'admin-execution-traces', title: '执行轨迹', description: '查询和维护执行轨迹反馈标签', path: '/admin/execution-traces' },
  { name: 'admin-execution-snapshots', title: '执行快照', description: '只读查看节点快照数据', path: '/admin/execution-snapshots' },
  { name: 'admin-workflow-app-pool', title: 'App 池', description: '维护池槽位和状态', path: '/admin/workflow-app-pool' },
  { name: 'admin-audit', title: '审计日志', description: '查询管理员和业务操作记录', path: '/admin/audit' }
]

// ---------- composable ----------

export function useCommandPalette(audience: Ref<'student' | 'teacher' | 'admin'>) {
  const router = useRouter()
  const appStore = useAppStore()

  const visible = ref(false)
  const query = ref('')
  const activeIndex = ref(0)
  const loading = ref(false)
  const results = shallowRef<CommandResult[]>([])
  const bizCache = ref<{ tasks: CommandResult[]; users: CommandResult[] } | null>(null)

  const isAdmin = computed(() => {
    try {
      const raw = localStorage.getItem('custom_user')
      const user = raw ? JSON.parse(raw) : null
      return (user?.role ?? '').toString().toLowerCase() === 'admin'
    } catch { return false }
  })

  // ---------- providers ----------

  function pageResults(q: string): CommandResult[] {
    const pages = audience.value === 'student' ? studentPages : audience.value === 'admin' ? adminPages : teacherPages
    const filtered = pages.filter(p => !p.adminOnly || isAdmin.value)
    const t = q.toLowerCase()
    if (!t) return filtered.map(p => pageToResult(p))
    return filtered
      .filter(p => `${p.title} ${p.description}`.toLowerCase().includes(t))
      .map(p => pageToResult(p))
  }

  function pageToResult(p: PageEntry): CommandResult {
    return {
      id: `page_${p.name}`,
      title: p.title,
      description: p.description,
      category: 'page',
      icon: 'Location',
      route: { name: p.name }
    }
  }

  function quickActions(q: string): CommandResult[] {
    const all: CommandResult[] = []
    const t = q.toLowerCase()

    if (audience.value === 'student') {
      all.push(
        { id: 'act_continue', title: '继续最近任务', description: '从上次离开的地方继续', category: 'action', icon: 'VideoPlay', route: { name: 'learning-dashboard' } },
        { id: 'act_failed', title: '查看失败复盘', description: '查看最近的执行失败原因', category: 'action', icon: 'Warning', route: { name: 'learning-execution-trace' } },
        { id: 'act_stats', title: '查看我的统计', description: '成功率、耗时、Token 分析', category: 'action', icon: 'TrendCharts', route: { name: 'learning-my-statistics' } }
      )
    } else if (audience.value === 'teacher') {
      all.push(
        { id: 'act_failed_cases', title: '搜索失败案例', description: '筛选状态为失败的执行记录', category: 'action', icon: 'Warning', route: { name: 'workspace-execution-manage', query: { status: 'failed' } } },
        { id: 'act_reports', title: '导出执行报表', description: '按条件导出 CSV 报表', category: 'action', icon: 'Download', route: { name: 'workspace-execution-manage' } },
        { id: 'act_student_progress', title: '查看学生进度', description: '关注任务完成率和卡点学生', category: 'action', icon: 'UserFilled', route: { name: 'workspace-student-task-progress' } }
      )
      if (isAdmin.value) {
        all.push(
          { id: 'act_pool', title: '检查 App 池', description: '查看槽位占用和排队情况', category: 'action', icon: 'Monitor', route: { name: 'workspace-pool-monitor' } },
          { id: 'act_audit', title: '查看审计日志', description: '检查关键操作记录', category: 'action', icon: 'Document', route: { name: 'workspace-audit-log' } }
        )
      }
    }

    all.push(
      { id: 'act_refresh', title: '刷新当前页面', description: '重新加载当前页面数据', category: 'action', icon: 'Refresh', onSelect: () => router.go(0) },
      { id: 'act_clear_cache', title: '清理本地缓存', description: '清除缓存并刷新页面', category: 'action', icon: 'Delete', onSelect: () => { localStorage.clear(); location.reload() } }
    )

    if (audience.value === 'teacher' || audience.value === 'admin' || isAdmin.value) {
      all.push({
        id: 'act_switch_student',
        title: '切换到学生端',
        description: '以学生视角查看实训平台',
        category: 'action',
        icon: 'Switch',
        route: { name: 'learning-dashboard' }
      })
    }
    if (audience.value === 'student' && isAdmin.value) {
      all.push({
        id: 'act_switch_teacher',
        title: '切换到教师端',
        description: '切换到教师管理与监控视图',
        category: 'action',
        icon: 'Switch',
        route: { name: 'workspace-dashboard' }
      })
    }

    if (!t) return all
    return all.filter(a => `${a.title} ${a.description}`.toLowerCase().includes(t))
  }

  async function businessResults(q: string): Promise<CommandResult[]> {
    const t = q.trim()
    if (t.length < 2) return []

    const out: CommandResult[] = []

    // Search tasks (cached on first open)
    try {
      if (!bizCache.value) {
        const tasks = await taskApi.getAllTasks()
        bizCache.value = {
          tasks: (Array.isArray(tasks) ? tasks : []).map(task => ({
            id: `biz_task_${task.id}`,
            title: task.name || task.id,
            description: `任务 — ${task.difficulty || ''} ${task.publishStatus || ''}`,
            category: 'business' as const,
            icon: 'Collection',
            route: audience.value === 'student'
              ? { name: 'learning-training-mode', params: { taskId: task.id } }
              : { name: 'workspace-task-manage', query: { taskId: task.id } }
          })),
          users: []
        }
      }
      const filtered = bizCache.value.tasks.filter(item =>
        `${item.title} ${item.description}`.toLowerCase().includes(t)
      )
      out.push(...filtered.slice(0, 5))
    } catch { /* no task search available */ }

    // Search users (teacher/admin only)
    if (audience.value === 'teacher' || isAdmin.value) {
      try {
        const userRes = await userApi.listUsers({ keyword: t, page: 0, size: 5 })
        for (const u of (userRes.items || [])) {
          out.push({
            id: `biz_user_${u.id}`,
            title: u.username,
            description: `用户 — ${u.role || '未知角色'}`,
            category: 'business',
            icon: 'User',
            route: { name: 'workspace-student-task-progress', query: { userId: u.id } }
          })
        }
      } catch { /* no user search */ }
    }

    // Search executions by keyword
    try {
      if (audience.value === 'teacher' || isAdmin.value) {
        const execRes = await executionTraceApi.getTeacherExecutions({ keyword: t, page: 0, size: 5 })
        for (const e of (execRes.items || [])) {
          out.push({
            id: `biz_exec_${e.id}`,
            title: `执行 ${e.runIdShort || e.id.slice(0, 8)}`,
            description: `状态: ${e.status} — 用户 ${e.userId?.slice(0, 8) || '?'}`,
            category: 'business',
            icon: 'VideoPlay',
            route: { name: 'workspace-execution-manage', query: { keyword: e.id.slice(0, 8) } }
          })
        }
      }
    } catch { /* no exec search */ }

    return out
  }

  // ---------- debounce ----------

  let debounceTimer: ReturnType<typeof setTimeout> | null = null

  function debouncedSearch(q: string) {
    if (debounceTimer) clearTimeout(debounceTimer)

    const t = q.trim()
    if (!t) {
      results.value = []
      activeIndex.value = 0
      loading.value = false
      return
    }

    // Sync results show immediately
    const syncResults = [...pageResults(t), ...quickActions(t)]
    results.value = syncResults
    activeIndex.value = 0
    loading.value = true

    // Async business search is debounced
    debounceTimer = setTimeout(async () => {
      try {
        const biz = await businessResults(t)
        // Only update if query hasn't changed
        if (query.value.trim() === t) {
          results.value = [...pageResults(t), ...quickActions(t), ...biz]
          if (syncResults.length === 0 && biz.length === 0) {
            results.value = getSuggestions()
          }
        }
      } catch { /* ignore */ }
      finally { loading.value = false }
    }, 300)
  }

  function getSuggestions(): CommandResult[] {
    return [
      { id: 'sug_exec', title: '搜索执行记录', description: `在记录中搜索 "${query.value}"`, category: 'action', icon: 'Search', route: audience.value === 'student' ? { name: 'learning-execution-trace' } : { name: 'workspace-execution-manage', query: { keyword: query.value } } },
      { id: 'sug_user', title: '搜索用户', description: `在用户列表中搜索 "${query.value}"`, category: 'action', icon: 'User', route: { name: 'workspace-user-manage', query: { keyword: query.value } } },
      { id: 'sug_task', title: '搜索任务', description: `在任务配置中搜索 "${query.value}"`, category: 'action', icon: 'Collection', route: { name: 'workspace-task-manage', query: { keyword: query.value } } }
    ]
  }

  // ---------- defaults ----------

  function defaultResults(): CommandResult[] {
    const items: CommandResult[] = []

    // Recent visits
    if (appStore.recentVisits.length > 0) {
      for (const v of appStore.recentVisits.slice(0, 5)) {
        items.push({
          id: `recent_${typeof v.route === 'object' && 'name' in v.route ? String(v.route.name) : ''}`,
          title: v.title,
          description: '最近访问',
          category: 'page',
          icon: v.icon || 'Clock',
          route: v.route
        })
      }
    }

    return items
  }

  // ---------- grouping ----------

  const groupedResults = computed<CommandGroup[]>(() => {
    const list = query.value.trim() ? results.value : defaultResults()
    const groups = new Map<string, CommandResult[]>()

    const labelMap: Record<string, string> = {
      page: '页面导航',
      business: '业务对象',
      action: '快捷操作'
    }

    for (const item of list) {
      const key = item.category
      if (!groups.has(key)) groups.set(key, [])
      groups.get(key)!.push(item)
    }

    return [...groups.entries()].map(([key, items]) => ({
      label: labelMap[key] || key,
      items
    }))
  })

  const flatResults = computed(() => groupedResults.value.flatMap(g => g.items))

  // ---------- actions ----------

  function open() {
    visible.value = true
    query.value = ''
    activeIndex.value = 0
    results.value = []
    loading.value = false
  }

  function close() {
    visible.value = false
    query.value = ''
    activeIndex.value = 0
    results.value = []
    if (debounceTimer) clearTimeout(debounceTimer)
  }

  function toggle() {
    if (visible.value) { close() } else { open() }
  }

  function selectItem(item: CommandResult) {
    const title = item.title
    if (item.onSelect) {
      item.onSelect()
    } else if (item.route) {
      router.push(item.route)
    }
    appStore.recordVisit({ title, route: item.route || {} })
    close()
  }

  function selectAt(index: number) {
    const flat = flatResults.value
    if (index >= 0 && index < flat.length) {
      selectItem(flat[index])
    }
  }

  function onKeydown(e: KeyboardEvent) {
    if (!visible.value) return

    const flat = flatResults.value
    switch (e.key) {
      case 'ArrowDown':
        e.preventDefault()
        activeIndex.value = flat.length > 0 ? (activeIndex.value + 1) % flat.length : 0
        break
      case 'ArrowUp':
        e.preventDefault()
        activeIndex.value = flat.length > 0 ? (activeIndex.value - 1 + flat.length) % flat.length : 0
        break
      case 'Enter':
        e.preventDefault()
        selectAt(activeIndex.value)
        break
      case 'Escape':
        e.preventDefault()
        close()
        break
    }
  }

  // ---------- global keyboard shortcut ----------

  function onGlobalKeydown(e: KeyboardEvent) {
    if ((e.ctrlKey || e.metaKey) && e.key === 'k') {
      e.preventDefault()
      toggle()
    }
  }

  return {
    visible,
    query,
    activeIndex,
    loading,
    results,
    groupedResults,
    flatResults,
    open,
    close,
    toggle,
    selectItem,
    selectAt,
    onKeydown,
    onGlobalKeydown,
    // expose for input watch
    debouncedSearch
  }
}
