export type WorkflowNodeCardOption = {
  value: string
  label: string
  description: string
  icon?: string
  recommended?: boolean
}

const ORDER: string[] = [
  'llm',
  'agent',
  'knowledge-retrieval',
  'http-request',
  'template-transform',
  'code',
  'tool',
  'if-else',
  'question-classifier',
  'variable-aggregator',
  'variable-assigner',
  'assigner',
  'loop',
  'loop-start',
  'loop-end',
  'iteration',
  'iteration-start',
  'parameter-extractor',
  'document-extractor',
  'list-operator',
  'human-input',
  'answer',
  'start',
  'end'
]

const META: Record<string, Omit<WorkflowNodeCardOption, 'value'>> = {
  llm: { label: 'LLM 节点', description: '用于调用大模型进行推理', icon: 'MagicStick', recommended: true },
  agent: { label: 'Agent 节点', description: '自主工具调用（Function Calling 等）', icon: 'ChatDotRound', recommended: true },
  'knowledge-retrieval': {
    label: '知识库检索',
    description: '从知识库中检索相关信息并注入上下文',
    icon: 'Document',
    recommended: true
  },
  'template-transform': {
    label: '模板转换',
    description: '根据上游检索/计算结果填充模板文本',
    icon: 'Document'
  },
  'http-request': { label: 'HTTP 请求', description: '可调用外部 API 并处理响应', icon: 'Connection' },
  code: { label: '代码执行', description: '执行代码片段以完成计算与数据处理', icon: 'Operation' },
  tool: { label: '工具', description: '调用工具节点', icon: 'Setting' },
  'if-else': { label: '条件分支', description: '根据条件走不同的流程分支', icon: 'Setting' },
  'question-classifier': { label: '问题分类', description: '对输入进行分类并选择后续路径', icon: 'ChatDotRound' },
  'variable-aggregator': { label: '变量聚合器', description: '聚合多个变量', icon: 'Connection' },
  'variable-assigner': { label: '变量赋值器', description: '变量赋值（旧版/兼容）', icon: 'Setting' },
  assigner: { label: '赋值器', description: '变量赋值', icon: 'Setting' },
  loop: { label: '循环', description: '循环容器，内含循环开始，内部可添加节点', icon: 'Connection' },
  'loop-start': { label: '循环开始', description: '循环结构一部分（系统）', icon: 'Connection' },
  'loop-end': { label: '循环结束', description: '循环结构一部分（系统）', icon: 'Connection' },
  iteration: { label: '迭代', description: '迭代容器，内部可添加节点', icon: 'Connection' },
  'iteration-start': { label: '迭代开始', description: '迭代结构一部分（系统）', icon: 'Connection' },
  'parameter-extractor': { label: '参数提取', description: '从输入中提取参数', icon: 'Document' },
  'document-extractor': { label: '文档提取', description: '从文档中提取内容', icon: 'Document' },
  'list-operator': { label: '列表操作', description: '对列表进行操作', icon: 'Operation' },
  'human-input': { label: '人工输入', description: '等待人工输入', icon: 'ChatDotRound' },
  answer: { label: '直接回复', description: '聊天工作流终点（仅 Chat）', icon: 'InfoFilled' },
  start: { label: 'Start', description: '工作流入口节点（系统节点）', icon: 'Compass' },
  end: { label: 'End', description: '工作流结束节点（系统节点）', icon: 'InfoFilled' }
}

const WORKFLOW_NODE_CARD_OPTIONS: WorkflowNodeCardOption[] = ORDER.filter(t => META[t])
  .map(value => ({
    value,
    ...META[value]
  }))
  .concat(
    Object.keys(META)
      .filter(k => !ORDER.includes(k))
      .sort((a, b) => a.localeCompare(b))
      .map(value => ({ value, ...META[value] }))
  )

export const WORKFLOW_NODE_LABEL_MAP: Record<string, string> = Object.fromEntries(
  Object.entries(META).map(([k, v]) => [k, v.label])
)

