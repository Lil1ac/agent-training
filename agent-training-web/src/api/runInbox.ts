import request from '@/utils/request'

export const runResultLabels = {
  SUCCEEDED: '运行成功',
  FAILED: '运行失败',
  STOPPED: '运行已停止',
  UNKNOWN: '运行结果待确认',
}

export interface RunNotice {
  noticeId: string
  traceId: string | null
  submittedRunId: string | null
  examId: string | null
  kind: 'RUN_ARCHIVED' | 'SUBMITTED' | 'RESULT_READY'
  reviewed: boolean
  taskId: string | null
  status: keyof typeof runResultLabels | 'PASSED' | 'ERROR' | null
  occurredAt: string
  seen: boolean
}

export function noticeTitle(item: RunNotice) {
  if (item.kind === 'SUBMITTED') return '答卷已提交'
  if (item.kind === 'RESULT_READY') {
    if (item.status === 'ERROR') return '自动评测异常'
    const result = item.status === 'PASSED' ? '通过' : '未全部通过'
    return (item.reviewed ? '老师已复核' : '自动评测完成') + ' · ' + result
  }
  return runResultLabels[item.status as keyof typeof runResultLabels] ?? '运行已归档'
}

export interface InboxPage {
  notices: { items: RunNotice[], page: number, total: number, pageSize: number }
  unread: number
}

export const getInbox = (page: number) =>
  request.get<unknown, InboxPage>('/users/me/notifications', { params: { page }, silentError: true })

export const getUnread = () =>
  request.get<unknown, number>('/users/me/notifications/unread', { silentError: true })

export const readNotice = (noticeId: string) =>
  request.post('/users/me/notifications/' + encodeURIComponent(noticeId) + '/read')
