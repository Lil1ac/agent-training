import request from '@/utils/request'
import type { Task, CreateTaskRequest } from './types'

const TASK_LIST_CACHE_KEY = 'agent-training:task-list:v1'
const TASK_LIST_CACHE_TTL = 60 * 1000

interface TaskListCache {
  items: Task[]
  cachedAt: number
}

let taskListCache: TaskListCache | null = null
let taskListRequest: Promise<Task[]> | null = null

const isFresh = (cache: TaskListCache | null) => {
  return !!cache && Date.now() - cache.cachedAt < TASK_LIST_CACHE_TTL
}

const readStoredTaskList = (): TaskListCache | null => {
  if (typeof sessionStorage === 'undefined') return null

  try {
    const raw = sessionStorage.getItem(TASK_LIST_CACHE_KEY)
    if (!raw) return null

    const parsed = JSON.parse(raw) as TaskListCache
    if (!Array.isArray(parsed.items) || typeof parsed.cachedAt !== 'number') return null

    return parsed
  } catch (error) {
    console.warn('[taskApi] 读取任务列表缓存失败:', error)
    return null
  }
}

const writeStoredTaskList = (cache: TaskListCache) => {
  if (typeof sessionStorage === 'undefined') return

  try {
    sessionStorage.setItem(TASK_LIST_CACHE_KEY, JSON.stringify(cache))
  } catch (error) {
    console.warn('[taskApi] 写入任务列表缓存失败:', error)
  }
}

const setTaskListCache = (items: Task[]) => {
  taskListCache = { items, cachedAt: Date.now() }
  writeStoredTaskList(taskListCache)
}

const clearTaskListCache = () => {
  taskListCache = null
  if (typeof sessionStorage !== 'undefined') {
    sessionStorage.removeItem(TASK_LIST_CACHE_KEY)
  }
}

const loadTaskList = async () => {
  if (taskListRequest) return taskListRequest

  taskListRequest = request.get<any, Task[]>('/task/list')
    .then((res) => {
      const items = res || []
      setTaskListCache(items)
      return items
    })
    .catch((error) => {
      console.error('[taskApi] 获取任务列表失败:', error)
      throw error
    })
    .finally(() => {
      taskListRequest = null
    })

  return taskListRequest
}

const taskApi = {
  getAllTasks: async (options?: { forceRefresh?: boolean }) => {
    if (!options?.forceRefresh) {
      if (isFresh(taskListCache)) return taskListCache.items

      const stored = readStoredTaskList()
      if (isFresh(stored)) {
        taskListCache = stored
        return stored.items
      }
    }

    return loadTaskList()
  },

  getCachedTasks: () => {
    if (taskListCache) return taskListCache.items

    const stored = readStoredTaskList()
    if (!stored) return null

    taskListCache = stored
    return stored.items
  },

  refreshTaskList: () => {
    return loadTaskList()
  },

  invalidateTaskListCache: () => {
    clearTaskListCache()
  },

  getTaskById: async (id: string) => {
    try {
      const res = await request.get<any, Task>(`/task/${id}`)
      return res
    } catch (error) {
      console.error(`[taskApi] 获取任务详情失败 id=${id}:`, error)
      throw error
    }
  },

  createTask: async (task: CreateTaskRequest) => {
    try {
      const res = await request.post<any, Task>('/task/create', task)
      clearTaskListCache()
      return res
    } catch (error) {
      console.error('[taskApi] 创建任务失败:', error)
      throw error
    }
  },

  updateTask: async (id: string, task: Partial<CreateTaskRequest>) => {
    try {
      const res = await request.put<any, Task>(`/task/${id}`, task)
      clearTaskListCache()
      return res
    } catch (error) {
      console.error(`[taskApi] 更新任务失败 id=${id}:`, error)
      throw error
    }
  },

  deleteTask: async (id: string) => {
    try {
      const res = await request.delete<any, void>(`/task/${id}`)
      clearTaskListCache()
      return res
    } catch (error) {
      console.error(`[taskApi] 删除任务失败 id=${id}:`, error)
      throw error
    }
  }
}

export default taskApi
