import { test } from 'node:test'
import { chooseDraft } from '../src/views/practice/drafts.ts'
import { labExample, loopCases } from '../src/views/practice/labExamples.ts'
import { branchSummary } from '../src/components/workflow/nodes/shared/conditions.ts'

test('分支摘要按实际出口排列，保留比较值的类型、条件关系和默认出口', () => {
  const rule = { variable_selector: ['start', 'question'], comparison_operator: 'contains', value: '退款' }
  const flag = { variable_selector: ['start', 'vip'], comparison_operator: 'is', value: false }
  const empty = { ...rule, comparison_operator: 'empty' }
  assert.deepEqual(branchSummary([]), ['待设置条件', '其他情况'])
  assert.deepEqual(branchSummary([
    { conditions: [rule] },
    { logical_operator: 'or', conditions: [flag, empty] }
  ]), ['question 包含 “退款”', 'vip 等于 假 (false) 或 question 为空', '其他情况'])
  const group = { logical_operator: 'and', conditions: [rule, { ...flag, varType: 'string', value: 'false' }] }
  assert.equal(branchSummary([group])[0], 'question 包含 “退款” 且 vip 等于 “false”')
  assert.match(branchSummary([{ conditions: [{ ...rule, value: '' }] }])[0], /始终成立/)
})

test('退出循环实验用独立的布尔输入决定是否保留原文，并返回引擎给出的轮数与退出原因', () => {
  const { graph } = labExample('loop-end', {})
  const branch = graph.nodes.find((node) => node.id === 'keep')
  const decision = branch.data.cases[0].conditions[0]
  assert.deepEqual(decision.variable_selector, ['start', 'preserve'])
  assert.equal(decision.value, true)
  assert.equal(loopCases[0].text, loopCases[1].text)
  assert.equal(loopCases[0].preserve, true)
  assert.equal(loopCases[1].preserve, false)
  assert.deepEqual(
    graph.edges.filter((e) => e.source === 'keep').map((e) => [e.port, e.target]),
    [
      ['true', 'break'],
      ['false', 'fix']
    ]
  )
  assert.deepEqual(
    graph.nodes.find((node) => node.id === 'end').data.outputs.map((o: any) => o.value_selector),
    [
      ['loop', 'draft'],
      ['loop', 'loop_round'],
      ['loop', 'exit']
    ]
  )
})

test('草稿冲突只在未同步的两个版本间提示，不覆盖离线笔记', () => {
  assert.equal(chooseDraft(null, 4, false), 'remote')
  assert.equal(chooseDraft({ pending: false, revision: 1 }, 4, false), 'remote')
  assert.equal(chooseDraft({ pending: true, revision: 2 }, 2, false), 'local')
  assert.equal(chooseDraft({ pending: true, revision: 2 }, 3, false), 'conflict')
  assert.equal(chooseDraft({}, 3, false), 'conflict')
  assert.equal(chooseDraft({ pending: true, revision: 2 }, 3, true), 'remote')
})
import assert from 'node:assert/strict'
import { changes, advice, tokenText, payloadFields, proofSummary } from '../src/views/practice/practiceReview.ts'

test('试评未运行或终态未知时不能算作学生未通过', () => {
  assert.equal(proofSummary([{ status: 'UNTESTED' }]), '未试评')
  assert.equal(
    proofSummary([{ status: 'UNKNOWN' }, { status: 'PASSED' }, { status: 'UNTESTED' }]),
    '1 / 3 通过 · 1 待确认 · 1 未试评'
  )
  assert.equal(proofSummary([{ status: 'NOT_PASSED' }]), '0 / 1 通过')
})

test('实验输出可直接阅读响应正文，保留字面量、布尔值和截断记录', () => {
  const fields = payloadFields(
    JSON.stringify({ code: '0012', ok: false, body: '{"name":"苏州"}', str: '{片段', items: [] })
  )
  assert.deepEqual(fields[0], { key: 'code', type: '文本', text: '0012' })
  assert.deepEqual(fields[1], { key: 'ok', type: '布尔', text: 'false' })
  assert.equal(fields[2].type, '文本 · JSON')
  assert.match(fields[2].text, /"name": "苏州"/)
  assert.equal(fields[3].text, '{片段')
  assert.equal(fields[4].type, '列表')
  assert.deepEqual(payloadFields('截断…'), [])
})

test('比较按节点 id 和连线端口核对，不受移动、键顺序和连线 id 干扰', () => {
  const a = {
    nodes: [{ id: 'n', data: { title: '改写', model: { id: '1', temperature: 0.5 } } }],
    edges: [{ id: 1, source: 'n', port: 'true', target: 'z' }]
  }
  const b = {
    nodes: [{ id: 'n', position: { x: 1 }, data: { model: { temperature: 0.5, id: '1' }, title: '改写' } }],
    edges: [{ id: 2, target: 'z', port: 'true', source: 'n' }]
  }
  assert.deepEqual(changes(a, b), [])
  b.nodes[0].data.model.temperature = 0.7
  b.edges[0].port = 'false'
  const list = changes(a, b)
  assert.equal(list.length, 3)
  assert.deepEqual(list[0], { title: '改写 · 模型 / 温度', before: '0.5', after: '0.7' })
})
test('从原卷输出引用定位，不为隐藏用例推断节点或捏造 Token', () => {
  const graph = {
    nodes: [
      { id: 'z', data: { type: 'end', outputs: [{ value_selector: ['l', 'text'] }] } },
      { id: 'l', data: { type: 'llm' } }
    ]
  }
  const result = { index: 0, weight: 1, status: 'FAILED' as const, checks: [] }
  assert.equal(advice(result, graph), undefined)
  const hint = advice({ ...result, sample: { index: 0, name: 'a', weight: 1, expected: '1', inputs: {} } }, graph)
  assert.equal(hint?.id, 'l')
  assert.match(hint!.steps[1], /提示词/)
  assert.match(tokenText({ models: 1, measuredModels: 0, inputTokens: 0, outputTokens: 0 }), /未返回/)
})
