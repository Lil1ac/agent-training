import assert from 'node:assert/strict'
import { test } from 'node:test'
import {
  acceptsConstantText, batchInputs, batchRow, generatePracticeCases, type BatchOptions
} from '../src/components/task-manage/config/practiceBatch.ts'
import { parsePracticeTable } from '../src/components/task-manage/config/practiceTable.ts'

const options: BatchOptions = {
  inputs: [{ name: 'question', label: '问题', required: true, multiline: true, maxLength: 2000 }],
  output: 'answer', action: '', criterion: '', mode: 'text',
  settings: { code: 'B2001', inputFormat: '问题', outputFormat: '答案', hints: [] }
}
const row = (input: string, expected: string, visible = false) => ({ ...batchRow(1, [input, expected]), visible })
const initial = [row('很好', '正面', true), row('很差', '负面')]

test('按整批输入同步生成展示答案与实际检查，每次生成独立 ID，默认不限制实现方式', () => {
  const cases = generatePracticeCases(initial, options, [])
  assert.deepEqual(cases.map(c => c.sample), ['正面', null])
  assert.deepEqual(cases.map(c => c.checks[0].expected), ['正面', '负面'])
  assert.ok(cases.every(c => c.action === null && c.exactTools == null && c.checks[0].type === 'EQUALS'))
  assert.notEqual(cases[0].checks[0].id, cases[1].checks[0].id)
  assert.equal(cases[0].checks[0].output, 'answer')
  assert.deepEqual(cases[0].inputs, { question: '很好' })
})

test('追加自动避让原名称，原有轨迹与权重不参与重建', () => {
  const retained = generatePracticeCases(initial, options, [])
  retained[0].weight = 80
  retained[0].name = '用例 3'
  retained[0].checks.push({ id: 'extra', type: 'FIELD_TYPE', label: '类型', output: 'answer', valueType: 'STRING' })
  const snapshot = JSON.stringify(retained)
  const additions = generatePracticeCases([row('普通', ' 中性 ')], { ...options, action: 'any-tool' }, retained)
  assert.equal(additions.length, 1)
  assert.equal(additions[0].action, 'any-tool')
  assert.equal(additions[0].name, '用例 4')
  assert.equal(additions[0].checks[0].expected, ' 中性 ')
  assert.equal(JSON.stringify(retained), snapshot)
  assert.throws(() => generatePracticeCases(initial, options, retained), /已有用例/)
})

test('同一问题不同城市可用，按变量名和列顺序识别重复行、空值和长度', () => {
  const inputs = [...options.inputs, { ...options.inputs[0], name: 'city', required: false, maxLength: 2, label: '城市' }]
  const rows = parsePracticeTable('天气\t苏州\t晴\r\n天气\t杭州\t雨', 12, 3).map(cells => batchRow(2, cells))
  assert.deepEqual(batchInputs(rows, inputs, [])[1], { question: '天气', city: '杭州' })
  assert.throws(() => batchInputs([...rows, rows[0]], inputs, []), /第 3 行与第 1 行/)
  assert.throws(() => batchInputs([batchRow(2, [' ', '杭州'])], inputs, []), /缺少/)
  assert.throws(() => batchInputs([batchRow(2, ['天气', '杭州市'])], inputs, []), /超过/)
})

test('JSON 比较保留对象、数组及成员类型，拒绝错误或可能被静默改写的输入', () => {
  const json = { ...options, mode: 'json' } as const
  const cases = generatePracticeCases([row('甲', '{ "n": 3 }', true), row('乙', '[false,"1",2]')], json, [])
  assert.equal(cases[0].sample, '{"n":3}')
  assert.equal(cases[0].checks[0].type, 'JSON_EQUALS')
  assert.equal(cases[0].checks[0].outputFormat, 'JSON')
  assert.deepEqual(cases[1].checks[0].expected, [false, '1', 2])
  for (const bad of ['12', 'null', '{abc}', '{"id":9007199254740993}', '[1e999]']) {
    assert.throws(() => generatePracticeCases([row('甲', '[]', true), row('乙', bad)], json, []), /第 2 行/)
  }
})

test('同一固定文本可满足整题检查时提示，追加时须连同已有用例核对，避免跨字段或语义误报', () => {
  const same = generatePracticeCases([initial[0], row('乙', '正面')], options, [])
  assert.ok(acceptsConstantText(same))
  assert.ok(!acceptsConstantText([...same, ...generatePracticeCases(initial, options, [])]))
  const config = { ...options, mode: 'words' } as const
  const words = generatePracticeCases(initial, config, [])
  assert.ok(acceptsConstantText(words))
  words[0].checks.push({ type: 'EXCLUDES', label: '排除', expected: '负面', id: 'ex', output: 'answer' })
  assert.ok(!acceptsConstantText(words))
  same[0].checks[0].output = 'other'
  assert.ok(!acceptsConstantText(same))
  assert.ok(!acceptsConstantText(generatePracticeCases(initial, { ...options, mode: 'semantic', criterion: '同义' }, [])))
})

test('旅行题一行生成三条包含和一条排除，能核对公开答案且不向学生暴露排除词', () => {
  const config = { ...options, mode: 'words', action: 'tools:travel.weather,travel.hours' } as const
  const rows = parsePracticeTable('苏州\t晴 | 拙政园 | 07:30 | 晴\t小雨\n杭州\t小雨｜博物馆\t晴', 12, 4)
    .map(cells => batchRow(1, cells))
  rows[0].visible = true
  const generated = generatePracticeCases(rows, config, [])
  assert.equal(generated[0].sample, '晴 拙政园 07:30')
  assert.equal(generated[0].action, config.action)
  assert.equal(generated[0].exactTools, undefined)
  assert.deepEqual(generated[0].checks.map(c => c.type), ['CONTAINS', 'CONTAINS', 'CONTAINS', 'EXCLUDES'])
  assert.equal(generated[1].sample, null)
  assert.equal(new Set(generated.flatMap(c => c.checks.map(check => check.id))).size, 7)
  rows[0].example = '晴'
  assert.throws(() => generatePracticeCases(rows, config, []), /公开答案/)
  rows[0].excluded = '拙政'
  assert.throws(() => generatePracticeCases(rows, config, []), /冲突/)
  rows[0].answer = Array.from({ length: 12 }, (_, i) => '词' + i).join('|')
  assert.throws(() => generatePracticeCases(rows, config, []), /最多 12/)
})

test('语义评审使用同一标准和各自的参考答案，保留评分模型交给原判题表单选择', () => {
  const config = { ...options, mode: 'semantic', criterion: '与参考含义一致' } as const
  const cases = generatePracticeCases(initial, config, [])
  assert.deepEqual(cases.map(c => c.checks[0].referenceText), ['正面', '负面'])
  assert.ok(cases.every(c => c.checks[0].type === 'SEMANTIC' && c.checks[0].criterion === config.criterion))
  assert.throws(() => generatePracticeCases(initial, { ...config, criterion: ' ' }, []), /评审标准/)
  assert.throws(() => generatePracticeCases([initial[0], row('乙', 'a'.repeat(2001))], config, []), /2000/)
})

test('生成前拦截资源冲突、首尾空白、重复、超限和可见性错误', () => {
  for (const [action, maxTools] of [['any-tool', 0], ['tool:library.stock', 0], ['tools:travel.weather,travel.hours', 1]] as const) {
    assert.throws(() => generatePracticeCases(initial, { ...options, action, settings: { ...options.settings, maxTools } }, []), /工具调用/)
  }
  assert.throws(() => generatePracticeCases(initial, { ...options, action: 'agent', settings: { ...options.settings, maxModels: 0 } }, []), /模型/)
  assert.throws(() => generatePracticeCases([row('甲', ' 正面', true), initial[1]], options, []), /空白/)
  assert.throws(() => generatePracticeCases([initial[0], row('乙', '')], options, []), /第 2 行/)
  assert.throws(() => generatePracticeCases([initial[0], initial[0]], options, []), /重复/)
  assert.throws(() => generatePracticeCases(Array(13).fill(initial[0]), options, []), /12/)
  assert.throws(() => generatePracticeCases([initial[1]], options, []), /公开样例/)
  assert.throws(() => generatePracticeCases([initial[0]], options, []), /隐藏用例/)
})
