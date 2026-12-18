import assert from 'node:assert/strict'
import { beforeEach, test } from 'node:test'
import { ref } from 'vue'
import { useProtocolCanvas } from '../src/components/task-manage/config/protocol/useProtocolCanvas.ts'
import { createPinia, setActivePinia } from 'pinia'
import { generatePreview } from '../src/utils/previewGraph.ts'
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

test('原生图重载将 port 和画布出口视为同一条线，删除分支只移除对应连线', () => {
  const store = useTaskStore()
  const edges = ['first', 'elif', 'false'].map(port => ({ id: port, source: 'a', target: 'b', port }))
  store.setTaskData({ nodes: [], edges })
  const visible = edges.map(({ port, ...edge }) => ({ ...edge, sourceHandle: port }))
  store.syncEdges(visible)
  assert.equal(store.hasGraphChanges, false)
  store.syncEdges(visible.map(edge => ({ ...edge, sourceHandle: 'false' })))
  assert.equal(store.hasGraphChanges, true)
  store.syncEdges(visible)
  store.removeBranchEdges('a', 'elif')
  assert.deepEqual(store.currentEdges.map(e => e.sourceHandle), ['first', 'false'])
  assert.equal(store.hasGraphChanges, true)
  assert.equal(edges.length, 3)
})

test('标准演练只展示该步指定的原生字段，模板保持原值且不提前泄露参考答案', () => {
  const template = { nodes: [{ id: 'start', data: { type: 'start', variables: [{ variable: 'q' }] } }], edges: [] }
  const answer = { nodes: [...template.nodes, { id: 'kb', data: {
    type: 'knowledge-retrieval', title: '检索', dataset_id: 'teacher', retrieval: { top_k: 5, search_method: 'hybrid' }
  } }], edges: [] }
  const before = JSON.stringify({ template, answer })
  const steps = [
    { type: 'NODE_EXISTS', nodeId: 'kb' },
    { type: 'FIELD_EQUALS', nodeId: 'kb', fieldPath: 'data.retrieval.top_k' },
    { type: 'FIELD_EQUALS', nodeId: 'kb', fieldPath: 'data.dataset_id' }
  ].map((validator, index) => ({ index, stepId: String(index), title: '', guide: '', validators: [validator] }))
  const preview = (index: number) => generatePreview(steps, template, answer, index).nodes
  assert.deepEqual(preview(-1), template.nodes)
  assert.deepEqual(preview(0)[1]!.data, { type: 'knowledge-retrieval', title: '检索' })
  assert.deepEqual(preview(1)[1]!.data, { type: 'knowledge-retrieval', title: '检索', retrieval: { top_k: 5 } })
  assert.equal(preview(2)[1]!.data.dataset_id, 'teacher')
  assert.equal(JSON.stringify({ template, answer }), before)
})

test('不完整的步骤不会整段回填提示词或虚构连线，分支出口按 port 匹配', () => {
  const nodes = [{ id: 'split', data: { type: 'if-else' } }, { id: 'msg', data: { type: 'llm' } }]
  const template = { nodes, edges: [] }
  const answer = {
    nodes: [nodes[0], { id: 'msg', data: { type: 'llm', prompt_template: [{ role: 'system', text: '答案' }] } }],
    edges: ['yes', 'no'].map(port => ({ id: port, source: 'split', target: 'msg', port }))
  }
  const edge = { type: 'EDGE_EXISTS', sourceNodeId: 'split', targetNodeId: 'msg' }
  const validators = [{ type: 'FIELD_EQUALS', nodeId: 'msg' },
    edge, { ...edge, sourceHandle: 'missing' }, { ...edge, sourceHandle: 'no' }]
  const step = { index: 0, stepId: 's', title: '', guide: '', validators }
  const result = generatePreview([step], template, answer, 0)
  assert.deepEqual(result.nodes[1]!.data, { type: 'llm' })
  assert.deepEqual(result.edges, [answer.edges[1]])
  assert.equal(result.warnings.length, 3)
  assert.ok(result.warnings.some(message => message.includes('多个出口')))
  assert.deepEqual(result.highlightEdgeIds, ['no'])
})

test('切换标准演练步骤时，已打开的节点面板同步显示该步内容', () => {
  const template = { nodes: [], edges: [] }
  const answer = { nodes: [{ id: 'format', data: { type: 'template-transform', template: '{{ topic }}' } }], edges: [] }
  const steps = [{ type: 'NODE_EXISTS', nodeId: 'format' },
    { type: 'FIELD_EQUALS', nodeId: 'format', fieldPath: 'data.template' }]
    .map((rule, index) => ({ stepId: String(index), index, title: '', guide: '', validators: [rule] }))
  const protocol = ref({ mode: 'STANDARD' as const, taskId: 'id', version: 'v1', steps })
  const active = ref(0)
  const canvas = useProtocolCanvas(protocol, active, () => answer, () => template)
  canvas.onPreviewNodeClick(canvas.previewState.value.nodes[0]!)
  const text = () => canvas.previewSelectedNode.value?.data?.template
  assert.equal(text(), undefined)
  active.value = 1
  assert.equal(text(), '{{ topic }}')
  active.value = 0
  assert.equal(text(), undefined)
})
