/**
 * 与后端 {@code com.agent.training.common.exception.PoolErrorCodes} 对齐，供运行/池错误分支判断。
 */
export const POOL_ERROR_CODES = {
  WORKFLOW_POOL_EXHAUSTED: 'workflow_pool_exhausted',
  APP_POOL_QUEUED: 'app_pool_queued',
  APP_POOL_UNAVAILABLE: 'app_pool_unavailable'
} as const

export const POOL_ERROR_CODE_SET = new Set<string>(Object.values(POOL_ERROR_CODES))
