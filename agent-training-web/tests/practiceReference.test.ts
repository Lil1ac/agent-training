import assert from 'node:assert/strict'
import { test } from 'node:test'
import type { EvaluationCaseResult } from '../src/api/labApi.ts'
import { fillPracticeAnswers } from '../src/components/task-manage/config/practiceReference.ts'

const jobs = [0, 2, 4].map(index => ({ index, inputs: { question: String(index) } }))
const success: EvaluationCaseResult = {
  name: '参考答案第 1 行',
  inputs: jobs[0].inputs,
  output: '  原文  ',
  status: 'PASSED',
  checks: [{ code: 'reference', status: 'PASSED', message: '符合配置要求' }]
}

test('仅探测指定的文本字段，按原行号依次补全并保留原文', async () => {
  const { signal } = new AbortController()
  const calls: string[] = []
  await fillPracticeAnswers(jobs, 'reply', async (item, requestSignal) => {
    assert.equal(requestSignal, signal)
    assert.deepEqual(Object.keys(item).sort(), ['checks', 'inputs', 'name'])
    assert.deepEqual(item.checks, [
      { id: 'reference', label: '核对文本输出', type: 'FIELD_TYPE', output: 'reply', outputFormat: 'TEXT', valueType: 'STRING' }
    ])
    calls.push(item.inputs.question)
    return { ...success, name: item.name, inputs: item.inputs }
  }, signal, (index, answer) => calls.push(index + answer))
  assert.deepEqual(calls, ['0', '0  原文  ', '2', '2  原文  ', '4', '4  原文  '])
})

test('网络异常保留之前的结果，按表格行号提示并停止，不重复发起请求', async () => {
  let requests = 0
  const filled: number[] = []
  await assert.rejects(fillPracticeAnswers(jobs, 'answer', async () => {
    if (++requests === 2) throw new Error('连接中断')
    return success
  }, new AbortController().signal, index => filled.push(index)), /第 3 行.*连接中断/)
  assert.equal(requests, 2)
  assert.deepEqual(filled, [0])
})

test('试评失败、缺失类型证据、空白、超限与多字段结果均不可写入', async () => {
  const invalid: Partial<EvaluationCaseResult>[] = [
    { status: 'ERROR', reason: '服务不可用' },
    { status: 'FAILED' },
    { checks: [{ code: 'reference', status: 'FAILED', message: '类型错误' }] },
    { checks: [{ code: 'OJ:steps', status: 'PASSED', message: '执行步数 1' }] },
    { output: '  ' }, { output: null }, { output: 'a'.repeat(4001) }, { output: 'b'.repeat(48000) },
    { output: '{"answer":"原文","note":"细节"}' }
  ]
  for (const result of invalid) {
    let requests = 0
    await assert.rejects(fillPracticeAnswers(jobs, 'answer', async () => {
      requests++
      return { ...success, ...result }
    }, new AbortController().signal, () => assert.fail('无效结果被写入')), /第 1 行/)
    assert.equal(requests, 1)
  }
})

test('取消后丢弃迟到的结果和请求错误，后续行不再试评', async () => {
  for (const reject of [false, true]) {
    const controller = new AbortController()
    let requests = 0
    await fillPracticeAnswers(jobs, 'answer', async () => {
      requests++
      controller.abort()
      if (reject) throw new Error('已取消')
      return success
    }, controller.signal, () => assert.fail('取消后仍写入答案'))
    assert.equal(requests, 1)
  }
})
