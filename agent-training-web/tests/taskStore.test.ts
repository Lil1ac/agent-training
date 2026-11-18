import assert from 'node:assert/strict'
import { beforeEach, test } from 'node:test'
import { createPinia, setActivePinia } from 'pinia'
import { useTaskStore } from '../src/stores/taskStore.ts'

beforeEach(() => setActivePinia(createPinia()))

test('仅增加连线会成为待保存变更，重新载入保存结果后清除脏状态', () => {
  const store = useTaskStore()
  const graph = { nodes: [{ id: 'a' }, { id: 'b' }], edges: [] as any[] }
  store.setTaskData(graph)
  assert.equal(store.hasGraphChanges, false)
  // Vue Flow 可能直接修改同一数组，基线必须与当前数据隔离。
  store.currentEdges.push({ id: 'a-b', source: 'a', target: 'b' })
  assert.equal(store.hasGraphChanges, true)
  assert.equal(Object.keys(store.changedData).length, 0)
  const saved = { nodes: graph.nodes, edges: JSON.parse(JSON.stringify(store.currentEdges)) }
  store.setTaskData(saved)
  assert.equal(store.currentEdges.length, 1)
  assert.equal(store.hasGraphChanges, false)
})

test('仅删除或重新连接已有边也需要保存，撤销后恢复基线', () => {
  const store = useTaskStore()
  const edge = { id: 'a-b', source: 'a', target: 'b', sourceHandle: 'yes' }
  store.setTaskData({ nodes: [], edges: [edge] })
  store.syncEdges([])
  assert.equal(store.hasGraphChanges, true)
  store.syncEdges([{ ...edge }])
  assert.equal(store.hasGraphChanges, false)
  store.syncEdges([{ ...edge, sourceHandle: 'no' }])
  assert.equal(store.hasGraphChanges, true)
})

test('选择、高亮、连线排序不会制造未保存提示', () => {
  const store = useTaskStore()
  const edges = [{ id: '1', source: 'a', target: 'b' }, { id: '2', source: 'b', target: 'c' }]
  store.setTaskData({ nodes: [], edges })
  store.syncEdges([...edges].reverse().map(edge => ({ ...edge, selected: true, class: 'highlight' })))
  assert.equal(store.hasGraphChanges, false)
})
