import assert from 'node:assert/strict'
import { test } from 'node:test'
import { setImmediate } from 'node:timers/promises'
import { getFieldOptionsForNodeType, getLabelForPath, getPathsForEdit } from '../src/components/task-manage/config/protocol/configurableFields.ts'
import { parseWorkflowStreamData, processWorkflowEvent } from '../src/utils/workflowEvents.ts'
import { getOutputText } from '../src/utils/traceOutput.ts'
import { buildTimelineFromSteps, parseTraceToLogEntries } from '../src/utils/executionTraceParse.ts'
import { sseRequest } from '../src/utils/request.ts'
import { nativeSummary, workflowExits, branchHandles, supportsWorkflowNode, initialNodeData, nativeNodeData, nativeNode, nativeEdge, nativeOutputs, nativeSourceVariables } from '../src/utils/workflowGraphSpec.ts'

import { completionForModel, isEcnuChat } from '../src/config/modelParameters.ts'

test('校方模型仅继承公共采样参数，保留零值，切换时不修改原图', () => {
  const previous = { temperature: 0, max_tokens: 64000, top_p: 0, top_k: 50, seed: 12,
    repetition_penalty: 1.2 }
  const snapshot = { ...previous }
  for (const name of ['ecnu-plus', 'ecnu-max']) {
    assert.equal(isEcnuChat('platform', name), true)
    assert.deepEqual(completionForModel('platform', name, previous), { temperature: 0, max_tokens: 4096, top_p: 0 })
    assert.deepEqual(completionForModel('platform', name, { temperature: 1.3, max_tokens: 128 }),
      { temperature: 1, max_tokens: 128 })
    assert.deepEqual(completionForModel('platform', name, {}), {})
  }
  assert.equal(isEcnuChat('platform', 'ecnu-decision'), false)
  assert.deepEqual(completionForModel('other', 'ecnu-plus', previous), snapshot)
  assert.deepEqual(completionForModel('platform', 'custom', previous), snapshot)
  assert.deepEqual(previous, snapshot)
})

test('平台会话保留原始节点标识，只在聊天模式加入本轮问题，确认成功消息后使用运行 ID 续写', () => {
  const start = { id: 'intro', data: { type: 'start', variables: [] } }
  assert.deepEqual(nativeSourceVariables(start), [])
  assert.deepEqual(nativeSourceVariables(start, undefined, true), [{ label: 'query', value: 'query', type: 'String' }])
  assert.equal(start.id, 'intro')
  assert.deepEqual(start.data.variables, [])
  const received: string[] = []
  const handlers = {
    pushEntry() {}, appendLog() {},
    onChatTurn: (id: string, parent: string) => received.push(id, parent),
    onText: (value: string) => received.push(value)
  }
  processWorkflowEvent({ event: 'workflow_started' }, handlers)
  processWorkflowEvent({ event: 'workflow_finished', data: {
    engine: 'JAVA_DAG_V1', status: 'succeeded', conversation_id: 'thread', message_id: 'run', outputs: { answer: '继续' }
  } }, handlers)
  assert.deepEqual(received, ['thread', 'run', '继续'])
})

test('工作流终点保留多个字段，单个文本结果直接展示', () => {
  const fields: Array<{ name: string; value: string }> = []
  const chunks: string[] = []
  const handlers = {
    pushEntry() {}, appendLog() {},
    onText: (s: string) => chunks.push(s),
    onOutputFields: (items: typeof fields) => fields.push(...items)
  }
  const finish = (outputs: Record<string, unknown>) => {
    processWorkflowEvent({ event: 'workflow_started' }, handlers)
    processWorkflowEvent({ event: 'workflow_finished', data: { status: 'succeeded', outputs } }, handlers)
  }
  finish({ answer: '117 分钟', topics: '搜索、评估', attempts: 0, ready: false, list: [{ text: '书' }] })
  assert.deepEqual(fields.slice(0, 4), [
    { name: 'answer', value: '117 分钟' }, { name: 'topics', value: '搜索、评估' },
    { name: 'attempts', value: '0' }, { name: 'ready', value: 'false' }
  ])
  assert.deepEqual(JSON.parse(fields[4]!.value), [{ text: '书' }])
  finish({ answer: '最终回答' })
  assert.deepEqual(chunks, ['最终回答'])
})

test('历史回放按实例保留两轮决策与一次工具，交错的容器只展示一次', () => {
  const engine = 'JAVA_DAG_V1'
  const agent = (phase: string, turn: number) => ({
    node_id: 'm', title: '复核', event: 'node_finished', node_type: 'agent', index: 2,
    execution_metadata: { engine, instance: 'm:' + phase + ':' + turn, agent_phase: phase, agent_step: turn }
  })
  const body = (index: number) => ({
    node_id: 't', event: 'node_finished', node_type: 'tool', iteration_id: 'each', index: 3,
    execution_metadata: { engine, instance: 't@' + index, iteration_id: 'each', iteration_index: index }
  })
  const steps = [body(1), agent('model', 1), body(0), agent('tool', 1),
    { node_id: 'each', event: 'node_finished', node_type: 'iteration', index: 1,
      execution_metadata: { engine, instance: 'each' } }, agent('model', 2)]
  const timeline = buildTimelineFromSteps(steps)
  assert.deepEqual(timeline.map(item => item.type), ['iteration', 'step', 'step', 'step'])
  assert.equal(timeline[0]?.type === 'iteration' && timeline[0].rounds.length, 2)
  assert.deepEqual(timeline.slice(1).map(item => item.type === 'step' && item.step.title),
    ['复核 · 决策 1', '复核 · 工具 1', '复核 · 决策 2'])
  const replay = parseTraceToLogEntries({ steps })
  assert.deepEqual(replay.map(row => row.step.node_id), steps.map(step => step.node_id))
  assert.equal('title' in steps[1]! && steps[1].title, '复核')
})

test('报告保留所有输出字段、嵌套结果和文本标签', () => {
  const outputs = { topics: ['搜索', '评估'], answer: '117 分钟', count: 0, flag: false, text: '<think>原文</think>' }
  const trace = { parsedLogs: JSON.stringify({ summary: { engine: 'JAVA_DAG_V1' } }), outputs }
  const exported = getOutputText(trace)
  assert.deepEqual(JSON.parse(exported.split('\n').slice(1, -1).join('\n')), outputs)
  assert.match(getOutputText({ outputs: { answer: '正文', extra: 1 } }), /extra/)
  assert.equal(getOutputText({ ...trace, outputs: { answer: '单轮回答' } }), '单轮回答')
})

test('引擎返回未知终态时不能提示运行成功', () => {
  const logs: string[] = []
  processWorkflowEvent({ event: 'workflow_finished', data: { engine: 'JAVA_DAG_V1', status: 'unknown' } }, {
    pushEntry() {}, appendLog: (_, kind) => logs.push(String(kind))
  })
  assert.deepEqual(logs, ['warning'])
})

test('节点目录只开放可执行节点，并且新建检索不携带默认重排策略', () => {
  for (const type of ['start', 'template-transform', 'knowledge-retrieval', 'llm', 'end', 'agent', 'loop',
    'if-else', 'tool', 'http-request', 'iteration', 'loop-start', 'iteration-start', 'loop-end', 'assigner', 'variable-aggregator',
    'code', 'answer', 'document-extractor', 'question-classifier', 'parameter-extractor', 'list-operator']) {
    assert.equal(supportsWorkflowNode(type), true)
  }
  for (const type of ['custom-plugin', 'unknown', '']) {
    assert.equal(supportsWorkflowNode(type), false)
  }
  const node = initialNodeData('knowledge-retrieval', {})
  assert.equal(node.dataset_id, '')
  assert.deepEqual(node.retrieval, { top_k: 4, search_method: 'semantic_search',
    reranking_enable: false, reranking_model: null })
})

test('原生课程只列出当前引擎可配置的步骤字段', () => {
  const keys = (type: string) => getFieldOptionsForNodeType(type).map(item => item.value)
  assert.deepEqual(keys('http-request'), ['data.title', 'data.endpoint', 'data.arguments'])
  assert.ok(keys('agent').includes('data.max_steps'))
  assert.ok(keys('agent').includes('data.context_bytes'))
  assert.ok(keys('question-classifier').includes('data.classes'))
  assert.equal(getLabelForPath('data.selector', 'list-operator'), '输入列表')
  assert.deepEqual(getPathsForEdit('data.dataset_id', 'document-extractor'), ['data.dataset_id', 'data.document_id'])
  assert.ok(!keys('http-request').includes('data.url'))
})

test('原生数据处理节点显式声明类型，分类出口使用稳定 ID', () => {
  const defaults = { title: '计算', language: 'python3', code: 'print(1)', outputs: {} }
  const code = initialNodeData('code', defaults)
  assert.equal(code.language, 'training.expr/1')
  assert.equal(code.code, '')
  assert.equal(code.title, '代码计算')
  assert.deepEqual(nativeOutputs({ type: 'tool', tool: 'mcp.catalog' }), [{ name: 'text', type: 'String' }])
  const script = { ...code, language: 'javascript', code: 'function main(){}', outputs: [{ name: 'list', type: 'array[number]' }] }
  assert.deepEqual(nativeNodeData({ ...script, image: 'not-allowed' }), script)
  assert.deepEqual(nativeOutputs(script), [{ name: 'list', type: 'Array[Number]' }])
  assert.deepEqual(nativeNodeData({ ...script, language: 'training.expr/1' }).outputs, undefined)
  assert.deepEqual(nativeSummary('code', script), ['JavaScript · 1 个输出'])
  assert.deepEqual(nativeSummary('code', { ...code, code: 'x * 3' }), ['x * 3'])
  assert.deepEqual(nativeSummary('list-operator', { selector: ['s', 'items'], order: 'desc', limit: 6 }), ['降序 · 最多 6 项'])
  assert.deepEqual(nativeNodeData({ ...code, unused: 1 }), code)
  assert.deepEqual(nativeOutputs(code), [{ name: 'result', type: 'Number' }])
  assert.deepEqual(nativeOutputs({ type: 'list-operator', input_type: 'array[number]' }), [
    { name: 'result', type: 'Array[Number]' }, { name: 'length', type: 'Number' }])
  const node = initialNodeData('question-classifier', {})
  assert.equal(workflowExits({ data: node }).length, 2)
  const classes = [{ id: 'b', name: '咨询' }, { id: 'a', name: '订单' }]
  assert.deepEqual(workflowExits({ data: { ...node, classes } }), [{ id: 'b', label: '咨询' }, { id: 'a', label: '订单' }])
  assert.deepEqual(nativeOutputs(node).map(out => out.name), ['class_id', 'class_name'])
  assert.deepEqual(nativeOutputs({ type: 'parameter-extractor', parameters: [{ name: 'ready', type: 'boolean' }] }),
    [{ name: 'ready', type: 'Boolean' }])
  assert.deepEqual(nativeOutputs({ type: 'document-extractor' }), [{ name: 'text', type: 'String' }])
})

test('导入未设置轮数的 Agent 按引擎缺省上限显示，新建节点保留教学默认值', () => {
  const created = initialNodeData('agent', { type: 'agent' })
  assert.deepEqual(nativeSummary('agent', {}), ['待选择模型 · 最多 4 轮', '待授权工具'])
  assert.deepEqual(nativeSummary('agent', created), ['待选择模型 · 最多 3 轮', '待授权工具'])
  assert.deepEqual(nativeSummary('agent', { max_steps: 1 }), ['待选择模型 · 最多 1 轮', '待授权工具'])
  assert.deepEqual(nativeSummary('agent', {max_steps: 3, tools: ['library.stock', 'library.policy']}),
    ['待选择模型 · 最多 3 轮', '馆藏查询、借阅规则检索'])
})

test('知识片段迭代向子图提供正文字符串和下标', () => {
  assert.deepEqual(nativeOutputs({ type: 'iteration', iterator_input_type: 'array[object]' }, true),
    [{ name: 'item', type: 'String' }, { name: 'index', type: 'Number' }])
})

test('平台动作只保存新参数，分支、层级和引用可以往返', () => {
  assert.deepEqual(branchHandles([{ case_id: 'ok' }, { case_id: 'retry' }]), [
    { id: 'ok', label: 'IF' }, { id: 'retry', label: 'ELIF 1' }, { id: 'false', label: 'ELSE' }
  ])
  assert.equal(branchHandles([])[0]?.id, 'true')
  const agent = initialNodeData('agent', { type: 'agent', title: '助手' })
  assert.deepEqual(nativeOutputs({ type: 'llm' }), [{ name: 'text', type: 'String' }])
  assert.deepEqual(nativeOutputs({ type: 'start', variables: [{ variable: 'n', type: 'number' }, { variable: 'ok', type: 'checkbox' }] }),
    [{ name: 'n', type: 'Number' }, { name: 'ok', type: 'Boolean' }])
  const loop = { type: 'loop', loop_variables: [{ label: 'sum', var_type: 'number' }] }
  assert.deepEqual(nativeOutputs(loop, true).map(out => out.name), ['sum', 'index'])
  assert.deepEqual(nativeOutputs(loop).map(out => out.name), ['sum', 'loop_round', 'exit'])
  assert.deepEqual(nativeOutputs({ type: 'iteration', iterator_input_type: 'array[number]' }, true),
    [{ name: 'item', type: 'Number' }, { name: 'index', type: 'Number' }])
  assert.equal(agent.max_steps, 3)
  assert.equal(agent.context_bytes, 32768)
  assert.equal(nativeNodeData({ ...agent, context_bytes: 4096 }).context_bytes, 4096)
  assert.ok(nativeOutputs(agent).some(out => out.name === 'observation_reads' && out.type === 'Number'))
  assert.equal(nativeNodeData({ ...agent, history_turns: 0 }).history_turns, 0)
  assert.equal(nativeNodeData({ type: 'llm', history_turns: 1 }).history_turns, 1)
  const http = initialNodeData('http-request', { type: 'http-request', title: '查询', url: 'https://example.org', headers: {} })
  assert.equal('url' in http || 'headers' in http, false)
  const tool = { ...initialNodeData('tool', { type: 'tool', credential: 'secret' }),
    tool: 'text.split', arguments: { separator: ',', text: { ref: ['s', 'query'] } }, iteration_id: 'items' }
  assert.deepEqual(nativeNodeData(tool).arguments, tool.arguments)
  assert.equal('credential' in nativeNodeData(tool), false)
  assert.equal('iteration_id' in nativeNodeData(tool), false)
  assert.deepEqual(nativeOutputs(tool), [{ name: 'items', type: 'Array[String]' }])
  assert.equal(initialNodeData('iteration', { parallel_nums: 10 }).parallel_nums, 2)
  assert.equal(nativeEdge({ source: 's', target: 't', sourceHandle: 'false' }).port, 'false')
  assert.equal(nativeEdge({ source: 's', target: 't', port: 'true' }).port, 'true')
  assert.deepEqual(nativeNodeData({ type: 'agent', max_steps: 3, credentials: {} }),
    { type: 'agent', max_steps: 3 })
})

test('终态未确认成功时不输出回答，也不改变会话游标', () => {
  const received: string[] = []
  const handlers = {
    pushEntry() {}, appendLog() {},
    onChatTurn: (id: string) => received.push(id),
    onText: (value: string) => received.push(value)
  }
  for (const status of ['failed', 'stopped', 'unknown']) {
    processWorkflowEvent({ event: 'workflow_finished', data: {
      status, conversation_id: 'invalid', message_id: 'invalid', outputs: { answer: 'discard' }
    } }, handlers)
  }
  processWorkflowEvent({ event: 'workflow_finished', data: { status: 'succeeded', conversation_id: 'incomplete' } }, handlers)
  assert.deepEqual(received, [])
})

test('交错运行互不抑制终点输出，保留原始节点实例', () => {
  const result: string[] = []
  const steps: any[] = []
  const handlers = { pushEntry: (log: any) => steps.push(log.step), appendLog() {},
    onText: (text: string) => result.push(text) }
  for (const id of ['a', 'b']) {
    processWorkflowEvent({ event: 'node_started', data: { node_id: 'x', execution_metadata: { instance: id } } }, handlers)
  }
  for (const text of ['B', 'A']) {
    processWorkflowEvent({ event: 'workflow_finished', data: { status: 'succeeded', outputs: { text } } }, handlers)
  }
  assert.deepEqual(steps.slice(0, 2).map(s => s.execution_metadata.instance), ['a', 'b'])
  assert.deepEqual(result, ['B', 'A'])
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

test('附件变量只保存字段声明，不把每轮上传的文件写回画布', () => {
  const raw = { type: 'start', variables: [
    { variable: 'material', type: 'file', label: '材料', max_length: 1, required: true,
      default: 'private', allowed_file_upload_methods: ['remote_url'] }
  ] }
  assert.deepEqual(nativeNodeData(raw).variables, [{ variable: 'material', type: 'file', label: '材料', required: true }])
  assert.deepEqual(nativeOutputs(raw), [{ name: 'material', type: 'String' }])
  assert.equal(raw.variables[0]!.default, 'private')
})

test('保存只保留一个容器归属和一套节点类型，剔除拖动状态与展示字段', () => {
  const node = { id: 'label', parentNode: 'each', type: 'custom', selected: true,
    position: { x: 12, y: 20 }, positionAbsolute: { x: 88, y: 92 },
    data: { type: 'template-transform', title: '标签', template: 'ok', variables: [],
      originalType: 'template-transform', isInIteration: true, iteration_id: 'each', label: '内部展示' } }
  const saved = nativeNode(node)
  assert.deepEqual(saved, {
    id: 'label', parentId: 'each', position: { x: 12, y: 20 },
    data: { type: 'template-transform', title: '标签', template: 'ok', variables: [] }
  })
  assert.deepEqual(nativeNode(saved), saved)
  assert.equal(node.selected, true)
})

test('实时执行与回放按实例合并，轮次取自执行元数据，不按到达顺序补号', () => {
  const entries: any[] = []
  const handlers = { pushEntry: (row: any) => entries.push(row.step), appendLog() {} }
  const data = (index: number) => ({
    node_type: 'tool', node_id: 'call', title: '处理',
    execution_metadata: { instance: 'call@' + index, loop_id: 'repeat', loop_index: index }
  })
  processWorkflowEvent({ event: 'workflow_started' }, handlers)
  processWorkflowEvent({ event: 'node_started', data: data(2) }, handlers)
  processWorkflowEvent({ event: 'node_finished', data: { ...data(2), status: 'succeeded', outputs: { ok: true } } }, handlers)
  processWorkflowEvent({ event: 'node_started', data: data(0) }, handlers)
  const [group] = buildTimelineFromSteps(entries)
  assert.equal(group?.type, 'loop')
  assert.deepEqual(group?.rounds.map(round => [round.roundIndex, round.steps.length]), [[0, 1], [2, 1]])
  assert.equal(group?.rounds[1]?.steps[0]?.event, 'node_finished')
  assert.equal(group?.step.event, 'node_started')
  assert.equal(group?.step.outputs, undefined)
  const interrupted = buildTimelineFromSteps(entries, true)[0]
  assert.equal(interrupted?.step.status, 'unknown')
  assert.equal(interrupted?.rounds[0]?.steps[0]?.status, 'unknown')
  assert.equal(interrupted?.rounds[1]?.steps[0]?.status, 'succeeded')
  processWorkflowEvent({ event: 'node_finished', data: {
    node_id: 'repeat', node_type: 'loop', status: 'stopped', execution_metadata: { instance: 'repeat' }
  } }, handlers)
  processWorkflowEvent({ event: 'workflow_finished', data: { status: 'stopped', total_tokens: 7 } }, handlers)
  assert.equal(entries[0].event, 'workflow_started')
  assert.equal(entries.at(-1).total_tokens, 7)
  const timeline = buildTimelineFromSteps(entries)
  assert.equal(timeline.length, 1)
  assert.equal(timeline[0]?.step.status, 'stopped')
})

test('增量试跑只展示已确认的跨次命中，不能把中断恢复计入复用数量', () => {
  const messages: string[] = []
  const handlers = { appendLog(message: string) { messages.push(message) }, pushEntry() {} }
  for (const status of ['failed', 'unknown', 'stopped', 'succeeded']) {
    processWorkflowEvent({ event: 'workflow_finished', data: {
      status, total_tokens: 0, base_run_id: 'baseline', restored_nodes: 5, reused_nodes: 2,
    } }, handlers)
  }
  assert.deepEqual(messages.filter(message => message.includes('复用')), ['增量试跑完成，复用 2 个节点实例'])
})
