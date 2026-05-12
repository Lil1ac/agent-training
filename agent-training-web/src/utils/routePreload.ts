const viewLoaders = import.meta.glob('@/views/*.vue')
const layoutLoaders = import.meta.glob('@/layout/*.vue')

const routeModuleMap: Record<string, string[]> = {
  'learning-dashboard': ['@/views/TrainingDashboard.vue', '@/layout/StudentLayout.vue'],
  'learning-training-mode': ['@/views/TrainingMode.vue', '@/layout/StudentLayout.vue'],
  'learning-training-standard': [
    '@/views/WorkflowWorkbench.vue',
    '@/views/StandardTraining.vue',
    '@/layout/StudentLayout.vue'
  ],
  'learning-training-experiment': [
    '@/views/WorkflowWorkbench.vue',
    '@/views/StudentWorkflow.vue',
    '@/layout/StudentLayout.vue'
  ],
  'learning-execution-trace': ['@/views/ExecutionTrace.vue', '@/layout/StudentLayout.vue'],
  'learning-my-statistics': ['@/views/MyExecutionStatistics.vue', '@/layout/StudentLayout.vue'],
  'workspace-dashboard': ['@/views/TeacherDashboard.vue', '@/layout/TeacherLayout.vue'],
  'workspace-statistics': ['@/views/ExecutionStatistics.vue', '@/layout/TeacherLayout.vue'],
  'workspace-task-manage': ['@/views/TaskManage.vue', '@/layout/TeacherLayout.vue'],
  'workspace-execution-manage': ['@/views/ExecutionManage.vue', '@/layout/TeacherLayout.vue'],
  'workspace-student-task-progress': ['@/views/StudentTaskProgress.vue', '@/layout/TeacherLayout.vue'],
  'admin-overview': ['@/views/AdminOverview.vue', '@/layout/AdminLayout.vue'],
  'admin-users': ['@/views/UserManage.vue', '@/layout/AdminLayout.vue'],
  'admin-tasks': ['@/views/AdminDataManage.vue', '@/layout/AdminLayout.vue'],
  'admin-student-workflows': ['@/views/AdminDataManage.vue', '@/layout/AdminLayout.vue'],
  'admin-execution-traces': ['@/views/AdminDataManage.vue', '@/layout/AdminLayout.vue'],
  'admin-execution-snapshots': ['@/views/AdminDataManage.vue', '@/layout/AdminLayout.vue'],
  'admin-workflow-app-pool': ['@/views/PoolMonitorView.vue', '@/layout/AdminLayout.vue'],
  'admin-audit': ['@/views/AuditLog.vue', '@/layout/AdminLayout.vue'],
  'workspace-user-manage': ['@/views/UserManage.vue', '@/layout/AdminLayout.vue'],
  'workspace-audit-log': ['@/views/AuditLog.vue', '@/layout/AdminLayout.vue'],
  'workspace-pool-monitor': ['@/views/PoolMonitorView.vue', '@/layout/AdminLayout.vue']
}

const preloadCache = new Map<string, Promise<unknown>>()

function getLoader(path: string) {
  return viewLoaders[path] || layoutLoaders[path]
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
