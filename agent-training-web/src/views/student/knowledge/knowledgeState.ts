import type { DatasetItem } from '@/api/knowledgeApi'

// 后端按当前身份计算 manageable。属性缺失时仅展示，不从可见性推断写权限。
export function canManage(dataset: DatasetItem) {
  return dataset.manageable === true
}

export function documentCount(dataset: DatasetItem) {
  return dataset.totalDocuments ?? 0
}

// 库本身创建成功时，个别文档仍可能在解析或已失败，此时不能承诺全库可检索。
export function datasetStatus(dataset: DatasetItem) {
  if (dataset.syncStatus === 'READY' && dataset.readyDocuments != null && dataset.readyDocuments < documentCount(dataset)) {
    return 'PARTIAL'
  }
  return dataset.syncStatus
}

export function indexLabel(dataset: DatasetItem) {
  if (dataset.indexingTechnique === 'economy') return '关键词索引'
  if (dataset.indexingTechnique === 'high_quality') return '向量索引'
  return ''
}

const processing = new Set(['PENDING', 'SYNCING', 'INDEXING', 'REBUILDING', 'DELETING'])

export function isProcessing(status?: string) {
  return !!status && processing.has(status)
}

const labels: Record<string, string> = {
  EMPTY: '暂无文档', READY: '可检索', PARTIAL: '未全部就绪', FAILED: '同步失败', REBUILDING: '重建中',
  PENDING: '等待处理', SYNCING: '处理中', INDEXING: '索引中', DELETING: '清理中', DELETED: '已清理',
}

export function statusLabel(status?: string) {
  return labels[status ?? ''] ?? '状态未知'
}

export function statusTone(status?: string) {
  if (status === 'READY') return 'success'
  if (status === 'FAILED') return 'danger'
  return isProcessing(status) ? 'primary' : 'info'
}
