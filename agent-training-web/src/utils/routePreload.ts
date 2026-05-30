const viewLoaders = import.meta.glob('@/views/**/*.vue')
const layoutLoaders = import.meta.glob('@/layout/*.vue')
const workflowLoaders = import.meta.glob('@/components/workflow/*.vue')

const routeModuleMap: Record<string, string[]> = {
  'learning-dashboard': ['@/views/student/TrainingDashboard.vue', '@/layout/StudentLayout.vue'],
  'learning-training-mode': ['@/views/student/TrainingMode.vue', '@/layout/StudentLayout.vue'],
  'learning-training-standard': [
    '@/views/student/WorkflowWorkbench.vue',
    '@/components/workflow/WorkflowEditor.vue',
    '@/layout/StudentLayout.vue'
  ],
  'learning-training-experiment': [
    '@/views/student/WorkflowWorkbench.vue',
    '@/components/workflow/WorkflowEditor.vue',
    '@/layout/StudentLayout.vue'
  ],
  'learning-execution-trace': ['@/views/student/ExecutionTrace.vue', '@/layout/StudentLayout.vue'],
  'learning-my-statistics': ['@/views/student/MyExecutionStatistics.vue', '@/layout/StudentLayout.vue'],
  'workspace-dashboard': ['@/views/teacher/TeacherDashboard.vue', '@/layout/TeacherLayout.vue'],
  'workspace-statistics': ['@/views/teacher/ExecutionStatistics.vue', '@/layout/TeacherLayout.vue'],
  'workspace-task-manage': ['@/views/teacher/TaskManage.vue', '@/layout/TeacherLayout.vue'],
  'workspace-execution-manage': ['@/views/teacher/ExecutionManage.vue', '@/layout/TeacherLayout.vue'],
  'workspace-student-task-progress': ['@/views/teacher/StudentTaskProgress.vue', '@/layout/TeacherLayout.vue'],
  'admin-overview': ['@/views/admin/AdminOverview.vue', '@/layout/AdminLayout.vue'],
  'admin-users': ['@/views/admin/UserManage.vue', '@/layout/AdminLayout.vue'],
  'admin-tasks': ['@/views/admin/AdminDataManage.vue', '@/layout/AdminLayout.vue'],
  'admin-student-workflows': ['@/views/admin/AdminDataManage.vue', '@/layout/AdminLayout.vue'],
  'admin-execution-traces': ['@/views/admin/AdminDataManage.vue', '@/layout/AdminLayout.vue'],
  'admin-execution-snapshots': ['@/views/admin/AdminDataManage.vue', '@/layout/AdminLayout.vue'],
  'admin-workflow-app-pool': ['@/views/admin/PoolMonitorView.vue', '@/layout/AdminLayout.vue'],
  'admin-audit': ['@/views/admin/AuditLog.vue', '@/layout/AdminLayout.vue'],
  'workspace-user-manage': ['@/views/admin/UserManage.vue', '@/layout/AdminLayout.vue'],
  'workspace-audit-log': ['@/views/admin/AuditLog.vue', '@/layout/AdminLayout.vue'],
  'workspace-pool-monitor': ['@/views/admin/PoolMonitorView.vue', '@/layout/AdminLayout.vue']
}

const preloadCache = new Map<string, Promise<unknown>>()

function getLoader(path: string) {
  return viewLoaders[path] || layoutLoaders[path] || workflowLoaders[path]
}

function preloadPath(path: string) {
  const existing = preloadCache.get(path)
  if (existing) return existing

  const loader = getLoader(path)
  if (!loader) {
    const noop = Promise.resolve()
    preloadCache.set(path, noop)
    return noop
  }

  const promise = loader()
  preloadCache.set(path, promise)
  return promise
}

export function preloadRouteByName(routeName: string | undefined | null) {
  if (!routeName) return
  const paths = routeModuleMap[routeName]
  if (!paths?.length) return
  paths.forEach(preloadPath)
}
