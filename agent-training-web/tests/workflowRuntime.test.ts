import assert from 'node:assert/strict'
import { test } from 'node:test'
import { setImmediate } from 'node:timers/promises'
import { normalizeWorkflowForDify, readConversationVariablesFrom } from '../src/utils/workflowDifyNormalize.ts'
import { parseWorkflowStreamData } from '../src/utils/difySSE.ts'
import { sseRequest } from '../src/utils/request.ts'

test('导入 Dify 数值变量后保存和运行仍保留数值类型，包括 0 与小数', () => {
  const source = { workflow: {
    conversation_variables: [
      { id: 'counter', name: 'turns', value_type: 'integer', value: 0 },
      { id: 'rate', name: 'rate', value_type: 'float', value: 1.25 },
      { id: 'flag', name: 'enabled', value_type: 'boolean', value: false }
    ],
    environment_variables: [{ id: 'limit', name: 'limit', value_type: 'integer', value: 5 }]
  } }
  const original = JSON.stringify(source)
  const variables = readConversationVariablesFrom(source, 'advanced-chat')
  assert.deepEqual(variables.map(item => [item.value_type, item.value]),
    [['number', 0], ['number', 1.25], ['boolean', false]])
  const saved = normalizeWorkflowForDify({ base: source, graph: { nodes: [], edges: [] }, appMode: 'advanced-chat' })
  assert.deepEqual(readConversationVariablesFrom(saved, 'advanced-chat'), variables)
  assert.equal((saved.environment_variables as any[])[0].value_type, 'number')
  assert.equal((saved.environment_variables as any[])[0].value, 5)
  assert.equal(JSON.stringify(source), original)
})

test('显式空数组清空变量，普通工作流不发送聊天会话变量', () => {
  const base = { conversation_variables: [{ id: 'x', name: 'x', value_type: 'integer', value: 1 }] }
  const cleared = normalizeWorkflowForDify({ base, graph: {}, appMode: 'advanced-chat', conversationVariables: [] })
  assert.deepEqual(cleared.conversation_variables, [])
  assert.deepEqual(readConversationVariablesFrom(base, 'workflow'), [])
})

test('SSE 按接收顺序分发并忽略无效 JSON，处理器异常不能被吞掉', () => {
  const seen: string[] = []
  const handle = (event: any) => { seen.push(event.event) }
  for (const value of ['{"event":"run_receipt"}', 'not-json', '{"event":"workflow_finished"}', '{"event":"message_end"}']) {
    parseWorkflowStreamData(value, handle)
  }
  assert.deepEqual(seen, ['run_receipt', 'workflow_finished', 'message_end'])
  assert.throws(() => parseWorkflowStreamData('{}', () => { throw new Error('handler failed') }), /handler failed/)
})

test('SSE 命名错误保留业务错误码，仅通知一次并释放连接', async (t) => {
  const originalStorage = Object.getOwnPropertyDescriptor(globalThis, 'localStorage')
  Object.defineProperty(globalThis, 'localStorage', {
    configurable: true,
    value: { getItem: () => null }
  })
  t.after(() => {
    if (originalStorage) Object.defineProperty(globalThis, 'localStorage', originalStorage)
    else Reflect.deleteProperty(globalThis, 'localStorage')
  })

  let responseBody: ReadableStream<Uint8Array> | undefined
  t.mock.method(globalThis, 'fetch', async (_url: string, options: RequestInit) => {
    const signal = options.signal!
    responseBody = new ReadableStream({
      start(stream) {
        // 一次读取可返回多个事件，即使收到错误，传输层仍可能交付同批数据。
        stream.enqueue(new TextEncoder().encode([
          'data: {"event":"run_receipt"}',
          'event: error\ndata: {"code":"run_result_unknown","message":"未确认引擎终态"}',
          'data: {"event":"workflow_finished"}',
          ''
        ].join('\n\n')))
        signal.addEventListener('abort', () => stream.error(signal.reason), { once: true })
      }
    })
    return new Response(responseBody)
  })

  const seen: string[] = []
  const firstError = Promise.withResolvers<Error & { code?: string }>()
  const controller = sseRequest('/lab/test-run', {},
    (data) => seen.push(JSON.parse(data).event),
    (error) => {
      seen.push(error.code ?? error.name)
      firstError.resolve(error)
    },
    () => seen.push('complete'))
  const error = await firstError.promise
  await setImmediate()

  assert.equal(error.code, 'run_result_unknown')
  assert.equal(error.message, '未确认引擎终态')
  assert.deepEqual(seen, ['run_receipt', 'run_result_unknown'])
  assert.equal(controller.signal.aborted, true)
  assert.equal(responseBody?.locked, false)
})
