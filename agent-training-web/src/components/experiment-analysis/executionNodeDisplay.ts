import type { Component } from 'vue'
import {
  CaretRight,
  ChatDotRound,
  Document,
  RefreshRight,
  Search,
  SwitchButton
} from '@element-plus/icons-vue'
import type { MergedNode } from '@/api/types'

const NODE_ICON_MAP: Record<string, Component> = {
  start: CaretRight,
  end: SwitchButton,
  knowledge: Search,
  retrieval: Search,
  llm: ChatDotRound,
  agent: ChatDotRound,
  loop: RefreshRight,
  default: Document
}

const NODE_TYPE_CLASS_MAP: Record<string, string> = {
  start: 'exec-node--type-start',
  end: 'exec-node--type-end',
  llm: 'exec-node--type-llm',
  agent: 'exec-node--type-agent',
  'knowledge-retrieval': 'exec-node--type-knowledge-retrieval',
  tool: 'exec-node--type-tool',
  'template-transform': 'exec-node--type-template-transform',
  'if-else': 'exec-node--type-if-else',
  code: 'exec-node--type-code',
  'http-request': 'exec-node--type-http-request',
  'question-classifier': 'exec-node--type-question-classifier',
  'variable-aggregator': 'exec-node--type-variable-aggregator',
  'variable-assigner': 'exec-node--type-variable-assigner',
  assigner: 'exec-node--type-assigner',
  loop: 'exec-node--type-loop',
  'loop-start': 'exec-node--type-loop-start',
  'loop-end': 'exec-node--type-loop-end',
  iteration: 'exec-node--type-iteration',
  'iteration-start': 'exec-node--type-iteration-start',
  'parameter-extractor': 'exec-node--type-parameter-extractor',
  'document-extractor': 'exec-node--type-document-extractor',
  'list-operator': 'exec-node--type-list-operator',
  answer: 'exec-node--type-answer'
}

const OUTPUT_TEXT_KEYS = ['text', 'result', 'answer', 'response', 'content', 'reasoning_content']

export function isMinorExecutionNode(node: MergedNode): boolean {
  const type = (node.nodeType || node.title || '').toLowerCase()
  return type.includes('start') || type.includes('end') || type === '开始' || type === '结束'
}

export function executionNodeIcon(node: MergedNode): Component {
  const type = (node.nodeType || node.title || '').toLowerCase()
  if (type.includes('start') || type === '开始') return NODE_ICON_MAP.start
  if (type.includes('end') || type === '结束') return NODE_ICON_MAP.end
  if (type.includes('knowledge') || type.includes('retrieval')) return NODE_ICON_MAP.knowledge
  if (type.includes('llm') || type.includes('agent')) return NODE_ICON_MAP.llm
  if (type === 'loop' || type === '循环') return NODE_ICON_MAP.loop
  return NODE_ICON_MAP.default
}

export function executionNodeName(node: MergedNode): string {
  const title = node.title || node.nodeType
  const base = !title ? '节点' : (() => {
    const lower = (title || '').toLowerCase()
    if (lower.includes('start') || lower === '开始') return '开始'
    if (lower.includes('end') || lower === '结束') return '结束'
    if (lower.includes('llm')) return 'LLM'
    if (lower.includes('knowledge') || lower.includes('retrieval')) return '知识检索'
    if (lower.includes('agent')) return 'Agent'
    if (lower === 'loop' || lower === '循环') return '循环'
    return title
  })()
  if (node.loop_index !== undefined) return `${base} · 第 ${node.loop_index + 1} 轮`
  return base
}

export function isExecutionNodeDone(node: MergedNode): boolean {
  return node.event === 'node_finished'
}

export function isExecutionNodeFailed(node: MergedNode): boolean {
  const status = (node.status || '').toUpperCase()
  return status === 'FAILED' || status === 'ERROR' || status === 'STOPPED'
}

export function executionNodeTypeClass(node: MergedNode): string {
  const type = (node.nodeType || '').toLowerCase().replace(/_/g, '-')
  if (type.includes('start') && type !== 'iteration-start' && type !== 'loop-start') return NODE_TYPE_CLASS_MAP.start
  if (type.includes('end')) return NODE_TYPE_CLASS_MAP.end
  if (type.includes('knowledge') || type.includes('retrieval')) return NODE_TYPE_CLASS_MAP['knowledge-retrieval']
  const mapped = NODE_TYPE_CLASS_MAP[type]
  if (mapped) return mapped
  if (type.includes('llm')) return NODE_TYPE_CLASS_MAP.llm
  return 'exec-node--type-generic'
}

export function outputTextSummary(node: MergedNode): string {
  const outputs = node.outputs
  if (!outputs || typeof outputs !== 'object') return ''
  const parts: string[] = []
  for (const key of OUTPUT_TEXT_KEYS) {
    const value = outputs[key]
    if (value == null) continue
    if (typeof value === 'string' && value.trim() !== '') parts.push(value.trim())
    else if (Array.isArray(value) && value.length > 0) {
      const first = value[0]
      if (typeof first === 'string' && first.trim() !== '') parts.push(first.trim())
    }
  }
  return parts.length ? parts.join('\n') : ''
}
