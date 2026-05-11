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
  agent: { label: 'Agent 节点', description: '自主工具调用（Function Calling 等）', icon: 'Cpu', recommended: true },
  'knowledge-retrieval': {
    label: '知识库检索',
    description: '从知识库中检索相关信息并注入上下文',
    icon: 'Search',
    recommended: true
  },
  'template-transform': {
    label: '模板转换',
    description: '根据上游检索/计算结果填充模板文本',
    icon: 'EditPen'
  },
  'http-request': { label: 'HTTP 请求', description: '可调用外部 API 并处理响应', icon: 'Connection' },
  code: { label: '代码执行', description: '执行代码片段以完成计算与数据处理', icon: 'Monitor' },
  tool: { label: '工具', description: '调用工具节点', icon: 'SetUp' },
  'if-else': { label: '条件分支', description: '根据条件走不同的流程分支', icon: 'Share' },
  'question-classifier': { label: '问题分类', description: '对输入进行分类并选择后续路径', icon: 'Collection' },
  'variable-aggregator': { label: '变量聚合器', description: '聚合多个变量', icon: 'DataAnalysis' },
  assigner: { label: '变量赋值', description: '为变量赋值，支持多个变量', icon: 'Edit' },
  loop: { label: '循环', description: '循环容器，内含循环开始，内部可添加节点', icon: 'Refresh' },
  'loop-start': { label: '循环开始', description: '循环结构一部分（系统）', icon: 'RefreshLeft' },
  'loop-end': { label: '循环结束', description: '循环结构一部分（系统）', icon: 'RefreshRight' },
  iteration: { label: '迭代', description: '迭代容器，内部可添加节点', icon: 'Sort' },
  'iteration-start': { label: '迭代开始', description: '迭代结构一部分（系统）', icon: 'SortUp' },
  'parameter-extractor': { label: '参数提取', description: '从输入中提取参数', icon: 'Tickets' },
  'document-extractor': { label: '文档提取', description: '从文档中提取内容', icon: 'Document' },
  'list-operator': { label: '列表操作', description: '对列表进行操作', icon: 'List' },
  'human-input': { label: '人工输入', description: '等待人工输入', icon: 'UserFilled' },
  answer: { label: '直接回复', description: '聊天工作流终点（仅 Chat）', icon: 'ChatLineSquare' },
  start: { label: 'Start', description: '工作流入口节点（系统节点）', icon: 'User' },
  end: { label: 'End', description: '工作流结束节点（系统节点）', icon: 'Flag' }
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

