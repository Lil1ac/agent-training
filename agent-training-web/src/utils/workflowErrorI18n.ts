// 业务错误由服务端给出具体原因。连接断开时，客户端不能推断工作流已失败。
export function workflowErrorToChinese(error: string | null | undefined): string {
  const message = error?.trim()
  if (!message) return '执行失败，请检查工作流配置。'
  if (/^(network error|failed to fetch|connection refused|timeout of .* exceeded)$/i.test(message)) {
    return '连接中断，请查询运行记录确认执行状态。'
  }
  return message
}
