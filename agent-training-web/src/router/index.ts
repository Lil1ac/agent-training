import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import StudentLayout from '@/layout/StudentLayout.vue'
import TeacherLayout from '@/layout/TeacherLayout.vue'
import TrainingDashboard from '@/views/TrainingDashboard.vue'
import TrainingMode from '@/views/TrainingMode.vue'
import WorkflowWorkbench from '@/views/WorkflowWorkbench.vue'
import ExecutionTrace from '@/views/ExecutionTrace.vue'
import ExecutionStatistics from '@/views/ExecutionStatistics.vue'
import MyExecutionStatistics from '@/views/MyExecutionStatistics.vue'
import TaskManage from '@/views/TaskManage.vue'
import TeacherDashboard from '@/views/TeacherDashboard.vue'
import ExecutionManage from '@/views/ExecutionManage.vue'
import StudentTaskProgress from '@/views/StudentTaskProgress.vue'
import UserManage from '@/views/UserManage.vue'
import AuditLog from '@/views/AuditLog.vue'
import PoolMonitorView from '@/views/PoolMonitorView.vue'
import Login from '@/views/Login.vue'

const STORAGE_KEY_USER = 'custom_user'
const STORAGE_KEY_TOKEN = 'custom_auth_token'

function getRoleRedirectPath(): string {
  try {
    const userStr = localStorage.getItem(STORAGE_KEY_USER)
    const user = userStr ? JSON.parse(userStr) : null
    const role = (user?.role ?? '').toString().toLowerCase()
    if (role === 'teacher' || role === 'admin') return '/workspace'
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
        component: TrainingDashboard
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
        component: UserManage
      },
      {
        path: 'report',
        redirect: { name: 'workspace-execution-manage' }
      },
      {
        path: 'audit-log',
        name: 'workspace-audit-log',
        component: AuditLog
      },
      {
        path: 'pool-monitor',
        name: 'workspace-pool-monitor',
        component: PoolMonitorView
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
  const token = localStorage.getItem(STORAGE_KEY_TOKEN)
  if (to.matched.some(record => record.meta.requiresAuth) && !token) {
    next('/login')
    return
  }
  // 教师端路由：仅教师/管理员可访问
  if (to.meta.requiresTeacher) {
    try {
      const userStr = localStorage.getItem(STORAGE_KEY_USER)
      const user = userStr ? JSON.parse(userStr) : null
      const role = (user?.role ?? '').toString().toLowerCase()
      const isTeacher = role === 'teacher' || role === 'admin'
      if (!isTeacher) {
        next({ name: 'learning-dashboard' })
        return
      }
    } catch {
      next({ name: 'learning-dashboard' })
      return
    }
  }
  next()
})

export default router
