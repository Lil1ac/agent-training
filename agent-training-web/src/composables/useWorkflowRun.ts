import { ElMessage } from 'element-plus'
import standardTrainingApi from '@/api/standardTrainingApi'
export { useWorkflowPool, isPoolUnavailableError, isWorkflowRunningError } from '@/composables/useWorkflowPool'

export interface UseStandardWorkflowRunOptions {
  getUserId: () => string
  /** 可选：标准演练里向执行流追加提示（如 appendLog） */
  onPreflightBlocked?: (message: string) => void
}

/**
 * 标准演练运行前置逻辑：预检是否已有进行中的实验（与后端 Redis 锁/登记一致）。
 * 自由实验若无对等 API，请继续使用 isPoolUnavailableError / isWorkflowRunningError 与池重试逻辑。
 */
export function useStandardWorkflowRunPreflight(options: UseStandardWorkflowRunOptions) {
  const { getUserId, onPreflightBlocked } = options

  async function assertPreflightNotRunning(): Promise<boolean> {
    const userId = getUserId()
    if (!userId) return false
    try {
      const pre = await standardTrainingApi.getRunPreflight(userId)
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
