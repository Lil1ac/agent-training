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
  'if-else',
  'question-classifier',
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
  'if-else': { label: '条件分支', description: '根据条件走不同的流程分支', icon: 'Setting' },
  'question-classifier': { label: '问题分类', description: '对输入进行分类并选择后续路径', icon: 'ChatDotRound' },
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

