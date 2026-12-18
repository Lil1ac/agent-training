import assert from 'node:assert/strict'
import { test } from 'node:test'
import { canManage, datasetStatus, documentCount, indexLabel, isProcessing, statusLabel } from '../src/views/student/knowledge/knowledgeState.ts'

const library = { id: 'notes', name: '课程笔记' }

test('知识库管理权限只使用服务端返回的明确授权', () => {
  assert.equal(canManage({ ...library, visibility: 'PRIVATE' }), false)
  assert.equal(canManage({ ...library, visibility: 'TEACHER_SHARED', manageable: false }), false)
  assert.equal(canManage({ ...library, visibility: 'PRIVATE', manageable: true }), true)
})

test('知识库和文档的状态分开判断，部分就绪时不标为全库可检索', () => {
  const partial = { ...library, syncStatus: 'READY', totalDocuments: 3, readyDocuments: 2 }
  assert.equal(statusLabel(datasetStatus(partial)), '未全部就绪')
  assert.equal(statusLabel(datasetStatus({ ...partial, readyDocuments: 3 })), '可检索')
  assert.equal(datasetStatus({ ...partial, syncStatus: 'FAILED' }), 'FAILED')
  assert.equal(documentCount({ ...library, totalDocuments: 0 }), 0)
  assert.equal(documentCount(partial), 3)
  assert.equal(indexLabel({ ...library, indexingTechnique: 'economy' }), '关键词索引')
  assert.equal(indexLabel({ ...library, indexingTechnique: 'high_quality' }), '向量索引')
})

test('索引和清理未完成时继续检查，失败或状态未知时停止自动刷新', () => {
  for (const status of ['PENDING', 'SYNCING', 'REBUILDING', 'INDEXING', 'DELETING']) {
    assert.equal(isProcessing(status), true)
  }
  for (const status of ['FAILED', 'EMPTY', 'READY', 'DELETED', undefined, 'unknown']) {
    assert.equal(isProcessing(status), false)
  }
})
