import { test } from 'node:test'
import assert from 'node:assert/strict'
import { effectScope, nextTick, ref } from 'vue'
import { usePracticeTrial } from '../src/views/practice/practiceTrial.ts'
import type { GenericGradingConfig } from '../src/api/taskManageApi.ts'
import type { Task } from '../src/types/Task.ts'
import { jobLabel, probeSummary, requestedProblemCount, type JobAnswer, type PracticeJob } from '../src/views/practice/practiceJobs.ts'

test('从需求中识别明确的题量，不能将用例数量、题号或难度当作生成数量', () => {
  assert.equal(requestedProblemCount('给我出两道工具题，每题四个用例'), 2)
  assert.equal(requestedProblemCount('请帮我生成 3 个题目'), 3)
  assert.equal(requestedProblemCount('请设计四道中等难度的练习'), 4)
  assert.equal(requestedProblemCount('编写2题，覆盖不同天气'), 2)
  assert.equal(requestedProblemCount('参考 A1005，生成 3 个用例'), 1)
  assert.equal(requestedProblemCount('要求助手输出三道菜的做法'), 1)
  assert.equal(requestedProblemCount('让模型给我生成4道测试用例'), 1)
  assert.equal(requestedProblemCount('出一道题，场景是生成3道数学题'), 1)
  assert.equal(requestedProblemCount('出 8 道题'), 8)
})

test('错误解法只要被一个用例拦截即生效，未运行完或语义未核验均不算漏判', () => {
  const answer = (status: 'PASSED' | 'FAILED' | 'UNKNOWN') => ({
    result: { name: '用例', status: 'PASSED', inputs: {}, output: '演示' },
    probes: [{ code: 'constant', name: '固定输出', status, reason: '实际检查' }]
  }) as JobAnswer
  assert.equal(probeSummary([answer('PASSED')], 2)[0].status, 'unknown')
  assert.equal(probeSummary([answer('PASSED'), answer('UNKNOWN')], 2)[0].status, 'unknown')
  assert.equal(probeSummary([answer('PASSED'), answer('FAILED')], 2)[0].status, 'caught')
  assert.equal(probeSummary([answer('PASSED'), answer('PASSED')], 2)[0].status, 'escaped')
})

function draft(): GenericGradingConfig {
  return {
    enabled: true,
    practice: { code: 'AI-test', inputFormat: '咨询', outputFormat: '分组', hints: [] },
    cases: [
      { name: '借书', inputs: { question: '可以借几本？' }, sample: '借阅组', checks: [] },
      { name: '咨询', inputs: { question: '什么时候开门？' }, checks: [] }
    ]
  }
}

const passed = { name: '借书', status: 'PASSED', inputs: {}, output: '借阅组' } as const

const job: PracticeJob = {
  id: 'job-1', requestId: 'batch-1', ordinal: 1, count: 1, taskId: 'draft', title: '咨询',
  status: 'PASSED', stage: 'RETESTING', completed: 2, passed: 2, total: 2, generated: true,
  repaired: true, stale: false, stopping: false, updatedAt: ''
}

test('试评状态只反映运行结果，不能代替教师审核和当前版本的发布状态', () => {
  assert.equal(jobLabel(job), '修正后通过')
  assert.equal(jobLabel({ ...job, repaired: false }), '试评通过')
  assert.equal(jobLabel({ ...job, stale: true }), '草稿已更改')
})

test('已保存的 AI 草稿手动重测后再打开，保留审核提示，展示最新一次试评', async () => {
  const scope = effectScope()
  const manual = { ...job, id: 'manual', generated: false, repaired: false, stage: 'TESTING' as const }
  const trial = scope.run(() => usePracticeTrial(ref({ id: 'draft' } as Task), ref(draft()), async () => passed, {
    startJobs: async () => { throw new Error('不应新建任务') },
    jobs: async () => [manual, job],
    job: async id => {
      assert.equal(id, 'manual')
      return { job: manual, answers: [{ result: passed, probes: [] }], retryAnswers: [] }
    },
    controlJob: async () => job
  }))!
  await trial.loadReport()
  assert.equal(trial.state.generated, true)
  assert.equal(trial.state.report?.job.id, 'manual')
  assert.equal(trial.passed, 1)
  scope.stop()
})

test('打开和重开草稿只读后台报告，主动试评才创建新任务，修正通过后按复试结果展示', async () => {
  const task = ref({ id: 'draft' } as Task)
  const config = ref(draft())
  const scope = effectScope()
  const calls: string[] = []
  const background: NonNullable<Parameters<typeof usePracticeTrial>[3]> = {
    startJobs: async data => { calls.push('开始' + data.taskId); return [job] },
    jobs: async id => { calls.push('读取' + id); return [job] },
    job: async id => {
      calls.push('报告' + id)
      return {
        job, answers: [{ result: { ...passed, status: 'FAILED' }, probes: [] }],
        retryAnswers: ['借书', '咨询'].map(name => ({ result: { ...passed, name }, probes: [] }))
      }
    },
    controlJob: async () => { throw new Error('不应停止') }
  }
  const create = () => usePracticeTrial(task, config, async () => { throw new Error('不应前台重放') }, background, () => true)
  const trial = scope.run(create)!
  const loading = trial.loadReport()
  assert.equal(trial.awaitingTrial, true)
  await loading
  assert.deepEqual(calls, ['读取draft', '报告job-1'])
  assert.equal(trial.awaitingTrial, false)
  assert.equal(trial.passed, 2)
  config.value.practice!.code = 'B1009'
  await nextTick()
  assert.match(trial.review, /2 \/ 2/)
  scope.stop()
  const reopened = effectScope()
  const second = reopened.run(create)!
  await second.loadReport()
  assert.deepEqual(calls.slice(2), ['读取draft', '报告job-1'])
  await second.run(false)
  assert.deepEqual(calls.slice(4), ['开始draft', '报告job-1'])
  config.value.practice!.maxTokens = 100
  await nextTick()
  assert.equal(second.state.rows.length, 0)
  reopened.stop()
})

test('仅打开草稿不触发试评，手动试评遇到传输错误保留前面的结果', async () => {
  const scope = effectScope()
  let calls = 0
  const trial = scope.run(() => usePracticeTrial(ref({ id: 'canceled' } as Task), ref(draft()), async () => {
    if (++calls > 1) throw new Error('网络中断')
    return passed
  }))!
  assert.equal(calls, 0)
  await trial.run(false)
  assert.equal(trial.state.rows.length, 1)
  assert.equal(trial.state.error, '网络中断')
  assert.match(trial.review, /未完成/)
  assert.equal(calls, 2)
  scope.stop()
})

test('停止后等当前用例完成，变更参考图后丢弃迟到的试评响应', async () => {
  const task = ref({ id: 't' } as Task)
  const scope = effectScope()
  let finish!: () => void
  let signal!: AbortSignal
  let calls = 0
  const trial = scope.run(() => usePracticeTrial(task, ref(draft()), async (_, payload, current) => {
    calls++
    signal = current
    assert.equal(payload.useTemplate, calls === 1)
    await new Promise<void>(resolve => { finish = resolve })
    return passed
  }))!
  const starter = trial.run(true)
  trial.state.stopping = true
  finish()
  await starter
  assert.equal(trial.state.rows.length, 1)
  assert.equal(calls, 1)
  assert.match(trial.review, /尚无参考图/)
  const reference = trial.run(false)
  task.value.referenceGraph = { graph: { nodes: [], edges: [] } }
  await nextTick()
  assert.ok(signal.aborted)
  finish()
  await reference
  assert.equal(trial.state.rows.length, 0)
  assert.equal(trial.state.running, false)
  assert.equal(calls, 2)
  scope.stop()
})
