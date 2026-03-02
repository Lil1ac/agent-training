/**
 * Dify 工作流节点类型清单（与 Dify DSL / 执行引擎对齐）
 * 用于校验、文档与序列化时保证 data.type 与 Dify 一致。
 * 不含 human-input（老版本 Dify 无此类型，当前项目不纳入）。
 */
export const DIFY_NODE_TYPES = [
  'start',
  'end',
  'llm',
  'answer',
  'agent',
  'knowledge-retrieval',
  'if-else',
  'question-classifier',
  'code',
  'template-transform',
  'document-extractor',
  'list-operator',
  'variable-aggregator',
  'assigner',
  'parameter-extractor',
  'http-request',
  'tool',
  'loop',
  'loop-start',
  'loop-end',
  'iteration',
  'iteration-start'
] as const

export type DifyNodeType = (typeof DIFY_NODE_TYPES)[number]

/** 侧栏可拖拽的节点类型（不含仅内部生成的 loop-start / iteration-start） */
export const DIFY_NODE_TYPES_DRAGGABLE = DIFY_NODE_TYPES.filter(
  t => t !== 'loop-start' && t !== 'iteration-start'
)

/**
 * 校验节点是否为合法 Dify 业务类型（用于保存前轻量校验）
 */
export function isDifyNodeType(type: string): boolean {
  const normalized = (type || '').toLowerCase().replace(/_/g, '-')
  return (DIFY_NODE_TYPES as readonly string[]).includes(normalized)
}
