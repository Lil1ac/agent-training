import type { RouteLocationNormalizedLoaded } from 'vue-router'
import type { Task } from '@/types/Task'

// 题库作答和普通自由实验共用画布。高亮入口和侧栏收起策略必须识别同一种作答路由。
export function isPracticeSolve(route: Pick<RouteLocationNormalizedLoaded, 'name' | 'query'>) {
  return route.name === 'learning-training-experiment' &&
    (route.query.from === 'starter' || route.query.from === 'blank')
}

// 已发布的题库题先读题，普通实训先选择标准演练或自由实验。
export function studentTaskRoute(task: Pick<Task, 'id' | 'practiceCode'>) {
  return {
    name: task.practiceCode ? 'learning-problem' : 'learning-training-mode',
    params: { taskId: task.id }
  }
}
