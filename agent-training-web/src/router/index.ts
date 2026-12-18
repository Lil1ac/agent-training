import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { startRouteLoading, doneRouteLoading, abortRouteLoading } from '@/router/routeLoading'

const Login = () => import('@/views/public/Login.vue')
const SsoCallback = () => import('@/views/public/SsoCallback.vue')
const StudentLayout = () => import('@/layout/StudentLayout.vue')
const TeacherLayout = () => import('@/layout/TeacherLayout.vue')
const AdminLayout = () => import('@/layout/AdminLayout.vue')
const TrainingDashboard = () => import('@/views/student/TrainingDashboard.vue')
const TrainingMode = () => import('@/views/student/TrainingMode.vue')
const WorkflowWorkbench = () => import('@/views/student/WorkflowWorkbench.vue')
const ExecutionTrace = () => import('@/views/student/ExecutionTrace.vue')
const MyExecutionStatistics = () => import('@/views/student/MyExecutionStatistics.vue')
const TeacherDashboard = () => import('@/views/teacher/TeacherDashboard.vue')
const ExecutionStatistics = () => import('@/views/teacher/ExecutionStatistics.vue')
const TaskManage = () => import('@/views/teacher/TaskManage.vue')
const ExecutionManage = () => import('@/views/teacher/ExecutionManage.vue')
const StudentTaskProgress = () => import('@/views/teacher/StudentTaskProgress.vue')
const UserManage = () => import('@/views/admin/UserManage.vue')
const AuditLog = () => import('@/views/admin/AuditLog.vue')
const AdminOverview = () => import('@/views/admin/AdminOverview.vue')
const WorkflowModelSettings = () => import('@/views/admin/WorkflowModelSettings.vue')
const KnowledgeArchiveView = () => import('@/views/admin/KnowledgeArchiveView.vue')
const AdminDataManage = () => import('@/views/admin/AdminDataManage.vue')

const STORAGE_KEY_USER = 'custom_user'
const STORAGE_KEY_TOKEN = 'custom_auth_token'

function getRoleRedirectPath(): string {
  try {
    const userStr = localStorage.getItem(STORAGE_KEY_USER)
    const user = userStr ? JSON.parse(userStr) : null
    const role = (user?.role ?? '').toString().toLowerCase()
    if (role === 'admin') return '/admin'
    if (role === 'teacher') return '/workspace'
    return '/learning/dashboard'
  } catch {
    return '/learning/dashboard'
  }
}

const routes: Array<RouteRecordRaw> = [
  {
    path: '/login',
    name: 'login',
    component: Login
  },
  {
    path: '/sso-callback',
    name: 'sso-callback',
    component: SsoCallback
  },
  {
    path: '/',
    meta: { requiresAuth: true },
    redirect: () => getRoleRedirectPath()
  },
  {
    path: '/learning',
    component: StudentLayout,
    meta: { requiresAuth: true },
    redirect: '/learning/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'learning-dashboard',
        alias: 'problems',
        component: () => import('@/views/practice/PracticeHub.vue')
      },
      {
        path: 'overview', name: 'learning-overview', component: TrainingDashboard
      },
      {
        path: 'problems/:taskId', name: 'learning-problem', component: () => import('@/views/practice/ProblemPage.vue')
      },
      {
        path:'problems/:taskId/experiment',name:'learning-problem-lab',component:()=>import('@/views/practice/PracticeLab.vue')
      },
      {
        path: 'submissions/:runId', name: 'learning-submission', component: () => import('@/views/practice/SubmissionPage.vue')
      },
      {
        path: 'tests', alias: 'exams', name: 'learning-exams', component: () => import('@/views/exam/ExamList.vue')
      },
      {
        path: 'tests/:examId', alias: 'exams/:examId', name: 'learning-exam', component: () => import('@/views/exam/ExamRoom.vue')
      },
      {
        path: 'tests/:examId/tasks/:taskId/standard', alias: 'exams/:examId/tasks/:taskId/standard', name: 'learning-training-exam', component: WorkflowWorkbench
      },
      {
        path: 'training/:taskId/mode',
        name: 'learning-training-mode',
        component: TrainingMode
      },
      {
        path: 'training/:taskId/standard',
        name: 'learning-training-standard',
        component: WorkflowWorkbench
      },
      {
        path: 'training/:taskId/experiment',
        name: 'learning-training-experiment',
        component: WorkflowWorkbench
      },
      {
        path: 'student-workflow',
        name: 'learning-student-workflow',
        redirect: (to) => {
          const taskId = to.query.taskId as string | undefined
          if (taskId) {
            return { name: 'learning-training-mode', params: { taskId } }
          }
          return { name: 'learning-dashboard' }
        }
      },
      {
        path: 'knowledge',
        name: 'learning-knowledge',
        component: () => import('@/views/student/MyKnowledge.vue')
      },
      {
        path: 'execution-trace',
        name: 'learning-execution-trace',
        component: ExecutionTrace
      },
      {
        path: 'my-statistics',
        name: 'learning-my-statistics',
        component: MyExecutionStatistics
      }
    ]
  },
  {
    path: '/admin',
    component: AdminLayout,
    meta: { requiresAuth: true, requiresAdmin: true },
    children: [
      {
        path: '',
        name: 'admin-overview',
        component: AdminOverview
      },
      {
        path: 'users',
        name: 'admin-users',
        component: UserManage
      },
      {
        path: 'tasks',
        name: 'admin-tasks',
        component: AdminDataManage,
        meta: { resource: 'tasks' }
      },
      {
        path: 'student-workflows',
        name: 'admin-student-workflows',
        component: AdminDataManage,
        meta: { resource: 'studentWorkflows' }
      },
      {
        path: 'execution-traces',
        name: 'admin-execution-traces',
        component: AdminDataManage,
        meta: { resource: 'executionTraces' }
      },
      {
        path: 'execution-snapshots',
        name: 'admin-execution-snapshots',
        component: AdminDataManage,
        meta: { resource: 'executionSnapshots' }
      },
      {
        path: 'workflow-models',
        name: 'admin-workflow-models',
        component: WorkflowModelSettings
      },
      {
        path: 'knowledge-archive',
        name: 'admin-knowledge-archive',
        component: KnowledgeArchiveView
      },
      {
        path: 'audit',
        name: 'admin-audit',
        component: AuditLog
      }
    ]
  },
  {
    path: '/workspace',
    component: TeacherLayout,
    meta: { requiresAuth: true, requiresTeacher: true },
    children: [
      {
        path: '',
        name: 'workspace-dashboard',
        component: TeacherDashboard
      },
      {
        path: 'statistics',
        name: 'workspace-statistics',
        component: ExecutionStatistics
      },
      {
        path: 'tests', alias: 'exams', name: 'workspace-exams', component: () => import('@/views/exam/ExamList.vue'), props: { teacher: true }
      },
      {
        path: 'tests/:examId', alias: 'exams/:examId', name: 'workspace-exam', component: () => import('@/views/exam/ExamRoom.vue')
      },
      {
        path: 'problems', name: 'workspace-practice', component: () => import('@/views/practice/PracticeManage.vue')
      },
      {
        path: 'task-manage',
        name: 'workspace-task-manage',
        component: TaskManage
      },
      {
        path: 'execution-manage',
        name: 'workspace-execution-manage',
        component: ExecutionManage
      },
      {
        path: 'student-task-progress',
        name: 'workspace-student-task-progress',
        component: StudentTaskProgress
      },
      {
        path: 'user-manage',
        name: 'workspace-user-manage',
        redirect: { name: 'admin-users' }
      },
      {
        path: 'report',
        redirect: { name: 'workspace-execution-manage' }
      },
      {
        path: 'audit-log',
        name: 'workspace-audit-log',
        redirect: { name: 'admin-audit' }
      }
    ]
  }
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes
})

// 修复：浏览器最小化后自动弹回问题
const originalReplaceState = history.replaceState
history.replaceState = function (state: any, title: string, url?: string | URL | null) {
  if (document.visibilityState === 'hidden') {
    return
  }
  return originalReplaceState.apply(history, [state, title, url])
}

router.beforeEach((to, _from, next) => {
  startRouteLoading()
  const token = localStorage.getItem(STORAGE_KEY_TOKEN)

  // 1. 非法路由 → 重定向到首页
  if (to.matched.length === 0) {
    next(getRoleRedirectPath())
    return
  }

  // 2. 已登录用户访问 /login → 弹回首页
  if (to.name === 'login' && token) {
    next(getRoleRedirectPath())
    return
  }

  // 3. 未登录访问受保护页面 → 跳转登录
  if (to.matched.some(record => record.meta.requiresAuth) && !token) {
    next({ name: 'login' })
    return
  }

  let userRole = ''
  try {
    const userStr = localStorage.getItem(STORAGE_KEY_USER)
    const user = userStr ? JSON.parse(userStr) : null
    userRole = (user?.role ?? '').toString().toLowerCase()
  } catch {
    userRole = ''
  }
  const isTeacher = userRole === 'teacher' || userRole === 'admin'
  const isAdmin = userRole === 'admin'

  if (to.meta.requiresTeacher && !isTeacher) {
    next({ name: 'learning-dashboard' })
    return
  }

  if (to.meta.requiresAdmin && !isAdmin) {
    next({ name: 'workspace-dashboard' })
    return
  }

  next()
})

router.afterEach(() => {
  requestAnimationFrame(() => {
    doneRouteLoading()
  })
})

router.onError(() => {
  abortRouteLoading()
})

export default router
