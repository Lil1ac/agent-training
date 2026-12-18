const viewLoaders = import.meta.glob('@/views/**/*.vue')
// 只有路由直接挂载的角色布局需要预取；公共框架随这些布局一起加载。
const layoutLoaders = import.meta.glob('@/layout/{Student,Teacher,Admin}Layout.vue')
const workflowLoaders = import.meta.glob('@/components/workflow/*.vue')

const routeModuleMap: Record<string, string[]> = {
  'learning-dashboard': ['@/views/practice/PracticeHub.vue', '@/layout/StudentLayout.vue'],
  'learning-overview': ['@/views/student/TrainingDashboard.vue', '@/layout/StudentLayout.vue'],
  'learning-exams': ['@/views/exam/ExamList.vue', '@/layout/StudentLayout.vue'],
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
  'learning-knowledge': ['@/views/student/MyKnowledge.vue', '@/layout/StudentLayout.vue'],
  'learning-execution-trace': ['@/views/student/ExecutionTrace.vue', '@/layout/StudentLayout.vue'],
  'learning-my-statistics': ['@/views/student/MyExecutionStatistics.vue', '@/layout/StudentLayout.vue'],
  'workspace-dashboard': ['@/views/teacher/TeacherDashboard.vue', '@/layout/TeacherLayout.vue'],
  'workspace-exams': ['@/views/exam/ExamList.vue', '@/layout/TeacherLayout.vue'],
  'workspace-statistics': ['@/views/teacher/ExecutionStatistics.vue', '@/layout/TeacherLayout.vue'],
  'workspace-task-manage': ['@/views/teacher/TaskManage.vue', '@/layout/TeacherLayout.vue'],
  'workspace-execution-manage': ['@/views/teacher/ExecutionManage.vue', '@/layout/TeacherLayout.vue'],
  'workspace-student-task-progress': ['@/views/teacher/StudentTaskProgress.vue', '@/layout/TeacherLayout.vue'],
  'admin-overview': ['@/views/admin/AdminOverview.vue', '@/layout/AdminLayout.vue'],
  'admin-users': ['@/views/admin/UserManage.vue', '@/layout/AdminLayout.vue'],
  'admin-workflow-models': ['@/views/admin/WorkflowModelSettings.vue', '@/layout/AdminLayout.vue'],
  'admin-knowledge-archive': ['@/views/admin/KnowledgeArchiveView.vue', '@/layout/AdminLayout.vue'],
  'admin-tasks': ['@/views/admin/AdminDataManage.vue', '@/layout/AdminLayout.vue'],
  'admin-student-workflows': ['@/views/admin/AdminDataManage.vue', '@/layout/AdminLayout.vue'],
  'admin-execution-traces': ['@/views/admin/AdminDataManage.vue', '@/layout/AdminLayout.vue'],
  'admin-execution-snapshots': ['@/views/admin/AdminDataManage.vue', '@/layout/AdminLayout.vue'],
  'admin-audit': ['@/views/admin/AuditLog.vue', '@/layout/AdminLayout.vue'],
  'workspace-user-manage': ['@/views/admin/UserManage.vue', '@/layout/AdminLayout.vue'],
  'workspace-audit-log': ['@/views/admin/AuditLog.vue', '@/layout/AdminLayout.vue'],
}

const preloadCache = new Map<string, Promise<unknown>>()

function getLoader(path: string) {
  // Vite 将 glob 的别名展开为项目绝对路径，再按该路径提供加载函数。
  const key = path.replace(/^@\//, '/src/')
  return viewLoaders[key] || layoutLoaders[key] || workflowLoaders[key]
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

  const promise = loader().catch(() => {
    // 悬停预取失败时允许下次重试，正常点击仍由路由处理。
    preloadCache.delete(path)
  })
  preloadCache.set(path, promise)
  return promise
}

export function preloadRouteByName(routeName: string | undefined | null) {
  if (!routeName) return
  const paths = routeModuleMap[routeName]
  if (!paths?.length) return
  paths.forEach(preloadPath)
}
