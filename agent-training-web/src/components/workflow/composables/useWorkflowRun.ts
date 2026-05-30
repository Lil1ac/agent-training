/**
 * 工作流运行前置检查组合逻辑：统一执行 Redis 运行锁/排队状态预检。
 * 这里也重新导出 App 池错误工具，方便运行入口集中引用。
 */
import { ElMessage } from 'element-plus'
import labApi from '@/api/labApi'
export {
  useWorkflowPool,
  isPoolUnavailableError,
  isPoolQueuedError,
  isWorkflowRunningError,
  waitForPoolSlot
} from '@/components/workflow/composables/useWorkflowPool'

export interface UseWorkflowRunPreflightOptions {
  getUserId: () => string
  /** 预检被阻止时向执行流追加提示（如 appendLog） */
  onPreflightBlocked?: (message: string) => void
  /** 模式，默认 standard */
  mode?: 'standard' | 'experiment'
}

/**
 * 运行前置检查：预检用户是否已有进行中的实验（与后端 Redis 锁/登记一致）。
 * 两模式（standard / experiment）通用。
 */
export function useWorkflowRunPreflight(options: UseWorkflowRunPreflightOptions) {
  const { getUserId, onPreflightBlocked, mode = 'standard' } = options

  async function assertPreflightNotRunning(runMode?: 'standard' | 'experiment'): Promise<boolean> {
    const userId = getUserId()
    if (!userId) return false
    try {
      const pre = await labApi.getRunPreflight(userId, runMode ?? mode)
      if (pre.running) {
        const msg = '该学生已有正在运行的实验，请稍后重试'
        ElMessage.warning(msg)
        onPreflightBlocked?.(msg)
        return false
      }
      return true
    } catch (e: any) {
      ElMessage.error(e?.message || '无法检查运行状态')
      return false
    }
  }

  return { assertPreflightNotRunning }
}
