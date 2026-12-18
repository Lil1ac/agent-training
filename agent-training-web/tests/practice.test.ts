import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  csvCell,
  groupScores,
  limits,
  sampleRule,
  skillsFor,
  solveRoute,
  suggestedCode,
  searchable,
  walkthrough
} from '../src/views/practice/practice.ts'
import { draftKey, getDraft, putDraft } from '../src/views/practice/drafts.ts'
import { comparisons, exitSummary, canonicalOperator } from '../src/components/workflow/nodes/shared/conditions.ts'
import { nodeGuide, toolLabel } from '../src/components/workflow/nodeGuide.ts'
import type { PracticeAttempt, PracticeProblem, PracticeSample } from '../src/types/Practice.ts'
import type { Task } from '../src/types/Task.ts'

import { insertionPosition, makesCycle, splitConnection } from '../src/components/workflow/insertion.ts'
import { isPracticeSolve, studentTaskRoute } from '../src/utils/studentNavigation.ts'

test('实训目录和搜索结果按任务是否有题号选择入口，作答画布仍归题库', () => {
  assert.deepEqual(studentTaskRoute({ id: 't', practiceCode: 'A1001' }),
    { name: 'learning-problem', params: { taskId: 't' } })
  assert.deepEqual(studentTaskRoute({ id: 't', practiceCode: null }),
    { name: 'learning-training-mode', params: { taskId: 't' } })
  assert.equal(isPracticeSolve(solveRoute('t', 'starter')), true)
  assert.equal(isPracticeSolve(solveRoute('t', 'blank')), true)
  assert.equal(isPracticeSolve({ name: 'learning-training-experiment', query: {} }), false)
  assert.equal(isPracticeSolve({ name: 'learning-training-exam', query: { from: 'starter' } }), false)
})

test('逐步回看按记录的轮次分组，保留同节点多次执行，最后查看循环条件和结果', () => {
  const repeated = { node_id: 'tool', node_type: 'tool', title: '审校' }
  const items = walkthrough([
    { type: 'step', step: { node_id: 'start', node_type: 'start' }, rounds: [] },
    {
      type: 'loop',
      step: { node_id: 'loop', node_type: 'loop' },
      rounds: [
        { roundIndex: 0, steps: [repeated, { node_id: 'write', node_type: 'assigner' }] },
        { roundIndex: 2, steps: [repeated] }
      ]
    },
    { type: 'iteration', step: { node_id: 'list', node_type: 'iteration' }, rounds: [] }
  ])
  assert.deepEqual(
    items.map((item) => item.step.node_id),
    ['start', 'tool', 'write', 'tool', 'loop', 'list']
  )
  assert.deepEqual(
    items.map((item) => item.scope),
    ['', '循环第 1 轮', '循环第 1 轮', '循环第 3 轮', '循环结果', '迭代结果']
  )
  assert.equal(walkthrough([]).length, 0)
})

test('插入节点保留原分支出口，拒绝连到上游形成回路', () => {
  const edge = { source: 'route', sourceHandle: 'yes', target: 'end' }
  const edges = splitConnection(edge, 'trans')
  assert.deepEqual(edges, [
    { source: 'route', sourceHandle: 'yes', target: 'trans', targetHandle: 'target' },
    { source: 'trans', sourceHandle: 'source', target: 'end', targetHandle: 'target' }
  ])
  assert.ok(makesCycle(edges, 'end', 'route'))
  assert.ok(!makesCycle(edges, 'another', 'end'))
  const boxes = [
    { id: 'route', x: 20, y: 20, width: 240, height: 100, locked: false },
    { id: 'end', x: 310, y: 30, width: 240, height: 100, locked: false }
  ]
  const layout = insertionPosition(boxes, edge, 240)!
  assert.ok(layout.position.x > 260)
  assert.equal(layout.moves.length, 1)
  assert.ok(layout.moves[0]!.position.x > layout.position.x + 240)
  boxes[1]!.locked = true
  const locked = insertionPosition(boxes, edge, 240)!
  assert.equal(locked.moves.length, 0)
  assert.ok(locked.position.y > 130)
})

test('题号建议同时避开在架版本和草稿，术语搜索保留题面原名', () => {
  assert.equal(suggestedCode('A1001', [{ code: 'a1001-2', publishedCode: 'A1001' }]), 'A1001-3')
  assert.equal(suggestedCode('A1002', [{ code: 'A1001' }]), 'A1002')
  const longest = 'X'.repeat(24)
  assert.equal(suggestedCode(longest, [{ code: longest }]), 'X'.repeat(22) + '-2')
  assert.match(searchable({ tags: ['智能体'] } as Task), /agent/)
  assert.match(searchable({ tags: ['结构化输出'] } as Task), /json/)
  assert.match(searchable({ tags: ['循环'] } as Task), /loop/)
})

const submission = (userId: string, versionId: string, score: number | null) =>
  ({ userId, versionId, score }) as PracticeAttempt

test('比较方式按引擎的变量类型收敛，空条件只提示轮次上限，多个条件区分且与或', () => {
  assert.deepEqual(
    comparisons('Boolean').map((o) => o.value),
    ['=', '!=']
  )
  assert.deepEqual(
    comparisons('Array[String]').map((o) => o.value),
    ['empty', 'not empty']
  )
  assert.ok(comparisons('String').every((o) => o.value !== '>'))
  assert.ok(comparisons('Number').every((o) => o.value !== 'contains'))
  assert.equal(canonicalOperator('is'), '=')
  assert.equal(canonicalOperator('≥'), '>=')
  assert.match(exitSummary([], 'and', 3), /3 轮/)
  const tests = [
    { variable_selector: ['loop', 'done'], comparison_operator: 'is', value: true },
    { variable_selector: ['loop', 'score'], comparison_operator: '≥', value: '80' }
  ]
  assert.match(exitSummary(tests, 'and', 3), /done 等于 真.*且.*score 大于等于 80/)
  assert.match(exitSummary(tests, 'or', 3), /或/)
  const flag = { variable_selector: ['loop', 'text'], comparison_operator: '=', value: 'true' }
  assert.match(exitSummary([flag], 'and', 3, { text: 'string' }), /text 等于 “true”/)
  assert.match(exitSummary([flag], 'and', 3, { text: 'boolean' }), /text 等于 真/)
  const blank = { ...flag, value: '', comparison_operator: 'contains' }
  assert.match(exitSummary([blank], 'or', 3, { text: 'string' }), /始终成立/)
  assert.doesNotMatch(
    exitSummary([{ ...blank, comparison_operator: 'empty' }], 'and', 3, { text: 'string' }),
    /始终成立/
  )
  assert.match(exitSummary([{ ...flag, value: '' }], 'and', 3, { text: 'number' }), /待填写数字/)
})

test('能力分析隔离发布版本，未结算不记为零，实际零分参与统计', () => {
  const tasks = ['v1', 'v2', 'v3'].map(
    (publishedVersionId) => ({ publishedVersionId, tags: ['条件分支'] }) as Task
  )
  const rows = [
    submission('a', 'old', 100),
    submission('a', 'v3', null),
    submission('a', 'v1', 100),
    submission('a', 'v2', 0)
  ].map((latest) => ({ latest, best: latest.score, attempts: 1 }))
  const [feature] = skillsFor(tasks, rows)
  assert.equal(feature?.tried, 2)
  assert.equal(feature?.solved, 1)
  assert.equal(feature?.average, 50)
  assert.equal(skillsFor(tasks, [])[0]?.average, null)
})

test('教师统计保留最近一次和最高分，导出时转义引号与公式', () => {
  const latest = submission('a', 'v', null)
  const groups = groupScores([
    latest,
    submission('a', 'v', 33),
    submission('b', 'v', null),
    submission('a', 'v', 100)
  ])
  assert.equal(groups[0]?.latest, latest)
  assert.equal(groups[0]?.best, 100)
  assert.equal(groups[0]?.attempts, 3)
  assert.equal(groups[1]?.best, null)
  assert.equal(csvCell('三,四"五'), '"三,四""五"')
  assert.equal(csvCell('  =1+1'), '"\'  =1+1"')
  assert.equal(csvCell(0), '"0"')
})

test('作答起点、用户、题目、版本互相隔离，损坏和写满时不阻止操作', () => {
  const key = draftKey('a', 't', 'v1', 'blank')
  assert.equal(
    new Set([
      key,
      draftKey('b', 't', 'v1', 'blank'),
      draftKey('a', 'x', 'v1', 'blank'),
      draftKey('a', 't', 'v2', 'blank'),
      draftKey('a', 't', 'v1', 'starter')
    ]).size,
    5
  )
  const original = Object.getOwnPropertyDescriptor(globalThis, 'localStorage')
  const saved = new Map<string, string>()
  try {
    Object.defineProperty(globalThis, 'localStorage', {
      configurable: true,
      value: {
        getItem: (id: string) => saved.get(id),
        setItem: (id: string, value: string) => {
          if (id === 'full') throw Error()
          saved.set(id, value)
        }
      }
    })
    assert.equal(getDraft(key), null)
    assert.equal(putDraft(key, { nodes: [], edges: [] }, '检查迭代次数'), true)
    assert.equal(getDraft(key)?.note, '检查迭代次数')
    saved.set(key, '{"graph":{"nodes":[]}}')
    assert.equal(getDraft(key), null)
    saved.set(key, '{')
    assert.equal(getDraft(key), null)
    assert.equal(putDraft('full', {}, ''), false)
  } finally {
    if (original) Object.defineProperty(globalThis, 'localStorage', original)
    else Reflect.deleteProperty(globalThis, 'localStorage')
  }
  assert.equal(solveRoute('t', 'blank', { sample: '2' }).query.sample, '2')
})

test('展示零次调用上限、循环退出方式与工具术语，未知工具保留注册名', () => {
  assert.deepEqual(limits({ settings: { maxModels: 0, maxTools: 3 } } as PracticeProblem), [
    '模型调用 ≤ 0',
    '工具调用 ≤ 3'
  ])
  assert.equal(sampleRule({ action: 'loop', exactTools: 1 } as PracticeSample), '循环按条件退出 · 工具调用 1 次')
  assert.equal(toolLabel('library.stock'), '馆藏查询')
  assert.equal(toolLabel('other.lookup'), 'other.lookup')
  for (const kind of [
    'llm',
    'agent',
    'tool',
    'if-else',
    'iteration',
    'loop',
    'assigner',
    'loop-end',
    'end',
    'start'
  ]) {
    assert.equal(nodeGuide[kind]?.length, 3)
  }
})
