import { NODE_DEFINITIONS } from '@/components/workflow/nodes'

export type WorkflowNodeCardOption = {
  value: string
  label: string
  description: string
  icon?: string
  recommended?: boolean
}

const DESCRIPTION_MAP: Record<string, string> = {
  llm: '用于调用大模型进行推理',
  agent: '自主工具调用（Function Calling 等）',
  'knowledge-retrieval': '从知识库中检索相关信息并注入上下文',
  'template-transform': '根据上游检索/计算结果填充模板文本',
  'http-request': '可调用外部 API 并处理响应',
  code: '执行代码片段以完成计算与数据处理',
  tool: '调用工具节点',
  'if-else': '根据条件走不同的流程分支',
  'question-classifier': '对输入进行分类并选择后续路径',
  'variable-aggregator': '聚合多个变量',
  assigner: '为变量赋值，支持多个变量',
  loop: '循环容器，内含循环开始，内部可添加节点',
  'loop-start': '循环结构一部分（系统）',
  'loop-end': '循环结构一部分（系统）',
  iteration: '迭代容器，内部可添加节点',
  'iteration-start': '迭代结构一部分（系统）',
  'parameter-extractor': '从输入中提取参数',
  'document-extractor': '从文档中提取内容',
  'list-operator': '对列表进行操作',
  answer: '聊天工作流终点（仅 Chat）',
  start: '工作流入口节点（系统节点）',
  end: '工作流结束节点（系统节点）'
}

const ICON_NAME_MAP: Record<string, string> = {
  llm: 'MagicStick',
  agent: 'Cpu',
  'knowledge-retrieval': 'Search',
  'template-transform': 'EditPen',
  'http-request': 'Connection',
  code: 'Monitor',
  tool: 'SetUp',
  'if-else': 'Share',
  'question-classifier': 'Collection',
  'variable-aggregator': 'DataAnalysis',
  assigner: 'Edit',
  loop: 'Refresh',
  'loop-start': 'RefreshLeft',
  'loop-end': 'RefreshRight',
  iteration: 'Sort',
  'iteration-start': 'SortUp',
  'parameter-extractor': 'Tickets',
  'document-extractor': 'Document',
  'list-operator': 'List',
  answer: 'ChatLineSquare',
  start: 'User',
  end: 'Flag'
}

export const WORKFLOW_NODE_CARD_OPTIONS: WorkflowNodeCardOption[] = NODE_DEFINITIONS.map(definition => ({
  value: definition.type,
  label: definition.label,
  description: DESCRIPTION_MAP[definition.type] || definition.label,
  icon: ICON_NAME_MAP[definition.type],
  recommended: ['llm', 'agent', 'knowledge-retrieval'].includes(definition.type)
}))

export const WORKFLOW_NODE_LABEL_MAP: Record<string, string> = Object.fromEntries(
  NODE_DEFINITIONS.map(definition => [definition.type, definition.label])
)
