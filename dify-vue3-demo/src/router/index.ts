import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import MainLayout from '@/layout/MainLayout.vue'
import WorkflowExecution from '@/views/WorkflowExecution.vue'
import TrainingDashboard from '@/views/TrainingDashboard.vue'
import TrainingMode from '@/views/TrainingMode.vue'
import StandardTraining from '@/views/StandardTraining.vue'
import ExperimentWorkflow from '@/views/StudentWorkflow.vue'
import ExecutionTrace from '@/views/ExecutionTrace.vue'
import ExecutionStatistics from '@/views/ExecutionStatistics.vue'
import TaskManage from '@/views/TaskManage.vue'
import Login from '@/views/Login.vue'

const routes: Array<RouteRecordRaw> = [
  {
    path: '/login',
    name: 'login',
    component: Login
  },
  {
    path: '/',
    component: MainLayout,
    meta: { requiresAuth: true },
    redirect: '/task-management',
    children: [
      {
        path: 'task-management',
        name: 'task-management',
        component: TrainingDashboard
      },
      {
        path: 'training/:taskId/mode',
        name: 'training-mode',
        component: TrainingMode
      },
      {
        path: 'training/:taskId/standard',
        name: 'training-standard',
        component: StandardTraining
      },
      {
        path: 'training/:taskId/experiment',
        name: 'training-experiment',
        component: ExperimentWorkflow
      },
      {
        path: 'student-workflow',
        name: 'student-workflow',
        redirect: (to) => {
          const taskId = to.query.taskId as string | undefined
          if (taskId) {
            return { name: 'training-mode', params: { taskId } }
          }
          return { name: 'task-management' }
        }
      },
      {
        path: 'execution-trace',
        name: 'execution-trace',
        component: ExecutionTrace
      },
      {
        path: 'statistics',
        name: 'statistics',
        component: ExecutionStatistics,
        meta: { requiresTeacher: true }
      },
      {
        path: 'workflow-execution',
        name: 'workflow-execution',
        component: WorkflowExecution
      },
      {
        path: 'task-manage',
        name: 'task-manage',
        component: TaskManage,
        meta: { requiresTeacher: true }
      },
      {
        path: 'dify-management',
        name: 'dify-management',
        redirect: { name: 'task-management' }
      }
    ]
  }
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes
})

// 修复：浏览器最小化后自动弹回问题
// 原因：Vue Router 在 visibilitychange 事件中调用 history.replaceState 保存滚动位置，导致部分浏览器唤醒窗口
// 方案：在页面不可见时拦截 history.replaceState
const originalReplaceState = history.replaceState
history.replaceState = function (state: any, title: string, url?: string | URL | null) {
  if (document.visibilityState === 'hidden') {
    return
  }
  return originalReplaceState.apply(history, [state, title, url])
}
const STORAGE_KEY_USER = 'custom_user'

router.beforeEach((to, _from, next) => {
  const token = localStorage.getItem('token')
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
        next({ name: 'task-management' })
        return
      }
    } catch {
      next({ name: 'task-management' })
      return
    }
  }
  next()
})

export default router
