import type { PracticeUsage, PracticeOutcome, PracticeCaseProof } from '../../types/Practice'

/** 显式区分未运行、终态未定和确实未通过的试评。 */
export function proofSummary(list: Pick<PracticeCaseProof, 'status'>[]) {
  if (!list.length) return '没有用例'
  if (list.every((row) => row.status === 'UNTESTED')) return '未试评'
  const passed = list.filter((row) => row.status === 'PASSED').length
  const uncertain = list.filter((row) => row.status === 'UNKNOWN').length
  const untested = list.filter((row) => row.status === 'UNTESTED').length
  return [
    passed + ' / ' + list.length + ' 通过',
    uncertain ? uncertain + ' 待确认' : '',
    untested ? untested + ' 未试评' : ''
  ]
    .filter(Boolean)
    .join(' · ')
}

// 仅把结构化的响应正文展开一层，保留编号、空白文本和布尔量的原始类型。原始报文始终可查看。
export function payloadFields(text: string) {
  let payload: unknown
  try {
    payload = JSON.parse(text)
  } catch {
    return []
  }
  if (!payload || typeof payload !== 'object' || Array.isArray(payload)) return []
  return Object.entries(payload).map(([key, raw]) => {
    if (typeof raw !== 'string') {
      const type =
        raw === null
          ? '空值'
          : Array.isArray(raw)
            ? '列表'
            : typeof raw === 'boolean'
              ? '布尔'
              : typeof raw === 'number'
                ? '数字'
                : '对象'
      return { key, type, text: JSON.stringify(raw, null, 2) }
    }
    if (/^\s*[\[{]/.test(raw)) {
      try {
        return { key, type: '文本 · JSON', text: JSON.stringify(JSON.parse(raw), null, 2) }
      } catch {
        /* 截断或普通文本保持原样 */
      }
    }
    return { key, type: '文本', text: raw === '' ? '（空文本）' : raw }
  })
}

export type SnapshotGraph = { nodes?: any[]; edges?: any[] }

const labels: Record<string, string> = {
  model: '模型',
  temperature: '温度',
  top_p: '核采样',
  max_tokens: '输出长度',
  max_steps: '最大步数',
  prompt_template: '提示词',
  text: '内容',
  id: '标识',
  name: '名称',
  title: '名称',
  tools: '可用工具',
  tool: '工具',
  arguments: '工具参数',
  value_selector: '引用变量',
  variable_selector: '引用变量',
  outputs: '输出',
  variables: '变量',
  value: '值',
  variable: '变量名',
  query_variable_selector: '检索问题',
  query: '查询',
  top_k: '召回数量',
  conditions: '条件',
  logical_operator: '条件关系',
  comparator: '比较方式',
  comparison_operator: '比较方式',
  cases: '分支',
  loop_count: '轮数上限',
  break_conditions: '退出条件',
  loop_variables: '循环变量',
  iterator_selector: '迭代列表',
  output_selector: '收集结果',
  template: '模板',
  role: '角色',
  answer: '回复',
  instruction: '指令',
  completion_params: '生成参数'
}

export function nodeTitle(graph: SnapshotGraph | null | undefined, id: string) {
  const node = graph?.nodes?.find((n) => n.id === id)
  return node?.data?.title || node?.label || id
}

export function tokenText(u: Pick<PracticeUsage, 'models' | 'measuredModels' | 'inputTokens' | 'outputTokens'>) {
  if (!u.models) return '未调用模型'
  if (!u.measuredModels) return '模型未返回 Token 用量'
  const part = u.measuredModels < u.models ? '（仅 ' + u.measuredModels + ' / ' + u.models + ' 次有记录）' : ''
  return 'Token 输入 ' + u.inputTokens + '，输出 ' + u.outputTokens + part
}

const value = (v: unknown) => (v === undefined ? '未设置' : typeof v === 'string' ? v : JSON.stringify(v))
type Change = { title: string; before: string; after: string }
export function changes(before: SnapshotGraph, after: SnapshotGraph) {
  const list: Change[] = []
  function compare(a: any, b: any, title: string, levels = 0) {
    if (Object.is(a, b)) return
    if (
      levels < 24 &&
      a &&
      b &&
      typeof a === 'object' &&
      typeof b === 'object' &&
      Array.isArray(a) === Array.isArray(b)
    ) {
      for (const field of new Set([...Object.keys(a), ...Object.keys(b)])) {
        const label = Array.isArray(a) ? '第 ' + (Number(field) + 1) + ' 项' : labels[field] || field
        compare(a[field], b[field], title + (levels ? ' / ' : ' · ') + label, levels + 1)
      }
    } else list.push({ title, before: value(a), after: value(b) })
  }
  const oldNodes = new Map((before.nodes || []).map((n) => [n.id, n]))
  for (const node of after.nodes || []) {
    const other = oldNodes.get(node.id)
    const name = nodeTitle(after, node.id)
    if (!other) list.push({ title: '新增节点', before: '—', after: name })
    else compare(other.data, node.data, name)
    oldNodes.delete(node.id)
  }
  for (const id of oldNodes.keys()) list.push({ title: '删除节点', before: nodeTitle(before, id), after: '—' })
  // 同一对节点的不同条件出口语义不同，拖动画布时生成的连线 id 不参与比较。
  const links = (g: SnapshotGraph) =>
    new Map(
      (g.edges || []).map((e) => [
        JSON.stringify([e.source, e.port || e.sourceHandle || 'source', e.target, e.targetHandle || '']),
        nodeTitle(g, e.source) +
          ((e.port || e.sourceHandle) && (e.port || e.sourceHandle) !== 'source'
            ? ' [' + (e.port || e.sourceHandle) + ']'
            : '') +
          ' → ' +
          nodeTitle(g, e.target) +
          (e.targetHandle ? ' [' + e.targetHandle + ']' : '')
      ])
    )
  const prev = links(before),
    now = links(after)
  for (const [k, v] of prev) if (!now.has(k)) list.push({ title: '删除连线', before: v, after: '—' })
  for (const [k, v] of now) if (!prev.has(k)) list.push({ title: '新增连线', before: '—', after: v })
  return list
}

const prompts: Record<string, string[]> = {
  start: [
    '本次输入中的字段都能在开始节点找到吗？',
    '核对输入变量名、必填项和文本类型。',
    '用同一字段名引用输入，先检查开始节点实际输出。'
  ],
  end: [
    '最后一步读到了哪一个节点？',
    '检查输出变量名与引用字段，尤其是 text 和 result。',
    '用回放中的上游值逐项核对输出格式，移除题面没有要求的前后缀。'
  ],
  llm: [
    '模型收到了这次样例的具体内容吗？',
    '检查用户提示词里的变量引用，以及系统提示词中的格式要求。',
    '换一个输入再试，区分固定示例与要求模型处理的变量。'
  ],
  agent: [
    '观察每轮决策，在哪一轮提前结束或重复操作了？',
    '核对可用工具、最大步数和指令中的停止条件。',
    '先写清何时查工具，再说明拿到结果后如何提取答案，并留出最后一轮作答。'
  ],
  tool: [
    '调用的工具和题目要求一致吗？',
    '把工具参数与上一步输出逐项比较，确认传入了实际值。',
    '从工具返回值里选取题目要求的字段，避免直接输出整个对象。'
  ],
  memory: [
    '追问里缺少哪个信息？',
    '在多轮记录中核对前一轮的回答，再检查历史消息的轮数。',
    '让模型保留上文，并用两组不同的首轮问题测试相同的追问。'
  ],
  teamwork: [
    '上一个智能体实际输出了什么？',
    '在后续智能体的输入中插入前一个智能体的文本输出。',
    '分别试运行两个智能体，检查下游是否确实在使用前一步的结果。'
  ],
  loop: [
    '最后一轮是满足条件退出，还是达到上限？',
    '核对退出条件、比较值的类型以及多个条件之间的关系。',
    '对照相邻两轮的变量值，确认循环体将结果写回被检查的变量。'
  ],
  iteration: [
    '列表长度与处理次数一致吗？',
    '核对迭代列表和每一项的引用。',
    '选中单项处理的输出作为收集结果，检查列表顺序。'
  ],
  'if-else': [
    '样例实际进入了哪个出口？',
    '核对比较操作、条件顺序和默认出口。',
    '分别用边界值和边界外的值测试，检查后续节点是否收到正确分支的结果。'
  ],
  'knowledge-retrieval': [
    '检索结果里有能回答问题的原文吗？',
    '核对知识库、检索问题和召回数量。',
    '把检索结果引用到模型提示词中，并保留对应的来源编号。'
  ],
  'template-transform': [
    '模板展开后多了哪些固定文字？',
    '核对模板变量名与上游字段。',
    '尝试只输出一个变量，再逐行补充格式。'
  ],
  'parameter-extractor': [
    '每个值都被提取到正确字段了吗？',
    '检查字段名、类型和描述。',
    '为容易混淆的字段补充区别，再检查缺失字段时的输出。'
  ],
  'question-classifier': [
    '输入应属于哪个类别？',
    '检查各类别的边界描述和出口。',
    '对两类相似的输入分别试跑，找到发生误判的条件。'
  ]
}
export function advice(item: PracticeOutcome, graph?: SnapshotGraph | null) {
  if (!item.sample || !['FAILED', 'ERROR'].includes(item.status)) return
  const log = item.usage?.replay || []
  const stopped = log.find((f) => !['EXECUTED', 'REUSED'].includes(f.status))
  const failed = item.checks.find((c) => c.status === 'FAILED' && c.code.startsWith('OJ:'))
  const action =
    failed?.code === 'OJ:memory' || failed?.code === 'OJ:dialogue' ? 'memory' : item.sample.action || ''
  const target = failed
    ? action === 'teamwork'
      ? ['agent']
      : action === 'memory'
        ? ['llm', 'agent']
        : action.includes('tool') || ['OJ:source', 'OJ:state', 'OJ:exact', 'OJ:tools'].includes(failed.code)
          ? ['agent', 'tool', 'if-else']
          : failed.code === 'OJ:models'
            ? ['llm', 'agent', 'question-classifier', 'parameter-extractor']
            : [action]
    : []
  const seen = log
    .slice()
    .reverse()
    .find((f) => target.includes(f.type))
  const nodes = graph?.nodes || []
  const final = nodes.find((n) => n.data?.type === 'end')
  const out = final?.data?.outputs?.[0]?.value_selector?.[0]
  const id =
    stopped?.nodeId ||
    seen?.nodeId ||
    nodes.find((n) => target.includes(n.data?.type))?.id ||
    out ||
    log[log.length - 1]?.nodeId ||
    final?.id
  const type =
    stopped?.type ||
    seen?.type ||
    nodes.find((n) => n.id === id)?.data?.type ||
    log.find((f) => f.nodeId === id)?.type
  const steps = (!stopped && ['teamwork', 'memory'].includes(action) && prompts[action]) ||
    prompts[type] || [
      '哪个节点的输出第一次与预期不同？',
      '检查该节点的上游变量、参数类型和执行路径。',
      '只改动一项参数，用同一个公开样例再试。'
    ]
  return { id, type, steps: stopped?.hint ? [stopped.hint, ...steps.slice(1)] : steps }
}
