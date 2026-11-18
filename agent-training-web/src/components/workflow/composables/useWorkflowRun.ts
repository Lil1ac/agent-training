/** 运行前查询 Dify 工作区中的学生运行状态。 */
import { ElMessage } from 'element-plus'
import labApi from '@/api/labApi'

export function isWorkflowRunningError(error: any): boolean {
  const raw = error?.code ?? error?.response?.data?.error?.code ?? error?.response?.data?.code
  const code = raw != null ? String(raw) : ''
  const msg = String(error?.message || '')
  return code === 'workflow_running' || /已有正在运行|正在执行其他工作流/i.test(msg)
}

export interface UseWorkflowRunPreflightOptions {
  getUserId: () => string
  /** 预检被阻止时向执行流追加提示（如 appendLog） */
  onPreflightBlocked?: (message: string) => void
  /** 模式，默认 standard */
  mode?: 'standard' | 'experiment'
}

/**
 * 运行前置检查：预检用户是否已有进行中的实验（执行入口仍负责并发校验）。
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
