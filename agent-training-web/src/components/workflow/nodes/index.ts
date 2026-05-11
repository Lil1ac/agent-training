import type { Component } from 'vue'
import {
  User,
  Flag,
  MagicStick,
  Cpu,
  Search,
  EditPen,
  Share,
  Monitor,
  Connection,
  Collection,
  SetUp,
  DataAnalysis,
  Edit,
  Tickets,
  Document,
  List,
  UserFilled,
  Refresh,
  RefreshLeft,
  RefreshRight,
  Sort,
  SortUp,
  SortDown,
  ChatLineSquare,
  Setting
} from '@element-plus/icons-vue'

import * as startMeta from './start/meta'
import * as endMeta from './end/meta'
import * as llmMeta from './llm/meta'
import * as agentMeta from './agent/meta'
import * as knowledgeRetrievalMeta from './knowledge-retrieval/meta'
import * as ifElseMeta from './if-else/meta'
import * as codeMeta from './code/meta'
import * as httpRequestMeta from './http-request/meta'
import * as templateTransformMeta from './template-transform/meta'
import * as questionClassifierMeta from './question-classifier/meta'
import * as toolMeta from './tool/meta'
import * as variableAggregatorMeta from './variable-aggregator/meta'
import * as assignerMeta from './assigner/meta'
import * as parameterExtractorMeta from './parameter-extractor/meta'
import * as documentExtractorMeta from './document-extractor/meta'
import * as listOperatorMeta from './list-operator/meta'
import * as loopMeta from './loop/meta'
import * as loopEndMeta from './loop-end/meta'
import * as iterationMeta from './iteration/meta'
import * as answerMeta from './answer/meta'

import StartConfig from './start/Config.vue'
import EndConfig from './end/Config.vue'
import LLMConfig from './llm/Config.vue'
import AgentConfig from './agent/Config.vue'
import KnowledgeRetrievalConfig from './knowledge-retrieval/Config.vue'
import IfElseConfig from './if-else/Config.vue'
import CodeConfig from './code/Config.vue'
import HttpRequestConfig from './http-request/Config.vue'
import TemplateTransformConfig from './template-transform/Config.vue'
import QuestionClassifierConfig from './question-classifier/Config.vue'
import ToolConfig from './tool/Config.vue'
import VariableAggregatorConfig from './variable-aggregator/Config.vue'
import AssignerConfig from './assigner/Config.vue'
import ParameterExtractorConfig from './parameter-extractor/Config.vue'
import DocumentExtractorConfig from './document-extractor/Config.vue'
import ListOperatorConfig from './list-operator/Config.vue'
import LoopConfig from './loop/Config.vue'
import LoopStartConfig from './loop-start/Config.vue'
import LoopEndConfig from './loop-end/Config.vue'
import IterationConfig from './iteration/Config.vue'
import IterationStartConfig from './iteration-start/Config.vue'
import AnswerConfig from './answer/Config.vue'

export interface NodeTypeItem {
  type: string
  label: string
  icon: Component
  defaultData: Record<string, unknown>
}

const metaList = [
  startMeta,
  endMeta,
  llmMeta,
  knowledgeRetrievalMeta,
  ifElseMeta,
  codeMeta,
  httpRequestMeta,
  templateTransformMeta,
  agentMeta,
  questionClassifierMeta,
  toolMeta,
  variableAggregatorMeta,
  assignerMeta,
  parameterExtractorMeta,
  documentExtractorMeta,
  listOperatorMeta,
  loopMeta,
  loopEndMeta,
  iterationMeta,
  answerMeta
]

export const NODE_TYPES: NodeTypeItem[] = metaList.map(m => ({
  type: m.type,
  label: m.label,
  icon: m.icon,
  defaultData: (m.defaultData as () => Record<string, unknown>)()
}))

/** 用于 NodeSidebar：拖拽时需要按节点类型取 defaultData，故暴露 getDefaultData */
export function getDefaultDataForType(type: string): Record<string, unknown> {
  const meta = metaList.find(m => m.type === type)
  if (!meta || typeof meta.defaultData !== 'function') return {}
  return (meta.defaultData as () => Record<string, unknown>)()
}

/** 循环节点：生成 loop-start 节点 id（与 Dify start_node_id 约定一致） */
export { getStartNodeIdForNewLoop } from './loop/meta'
/** 迭代节点：生成 iteration-start 节点 id（与 Dify start_node_id 约定一致） */
export { getStartNodeIdForNewIteration } from './iteration/meta'

const CONFIG_COMPONENTS: [string, Component][] = [
  ['start', StartConfig],
  ['end', EndConfig],
  ['llm', LLMConfig],
  ['agent', AgentConfig],
  ['knowledge-retrieval', KnowledgeRetrievalConfig],
  ['if-else', IfElseConfig],
  ['code', CodeConfig],
  ['http-request', HttpRequestConfig],
  ['template-transform', TemplateTransformConfig],
  ['question-classifier', QuestionClassifierConfig],
  ['tool', ToolConfig],
  ['variable-aggregator', VariableAggregatorConfig],
  ['assigner', AssignerConfig],
  ['parameter-extractor', ParameterExtractorConfig],
  ['document-extractor', DocumentExtractorConfig],
  ['list-operator', ListOperatorConfig],
  ['loop', LoopConfig],
  ['loop-start', LoopStartConfig],
  ['loop-end', LoopEndConfig],
  ['iteration', IterationConfig],
  ['iteration-start', IterationStartConfig],
  ['answer', AnswerConfig]
]

export const CONFIG_MAP: Record<string, Component> = Object.fromEntries(CONFIG_COMPONENTS)

export function getConfigComponent(type: string): Component | undefined {
  const normalized = (type || '').toLowerCase().replace(/_/g, '-')
  return CONFIG_MAP[normalized]
}

const ICON_MAP: Record<string, Component> = {
  start: User,
  end: Flag,
  llm: MagicStick,
  agent: Cpu,
  'knowledge-retrieval': Search,
  'template-transform': EditPen,
  'if-else': Share,
  code: Monitor,
  'http-request': Connection,
  'question-classifier': Collection,
  tool: SetUp,
  'variable-aggregator': DataAnalysis,
  assigner: Edit,
  'parameter-extractor': Tickets,
  'document-extractor': Document,
  'list-operator': List,
  'human-input': UserFilled,
  loop: Refresh,
  'loop-start': RefreshLeft,
  'loop-end': RefreshRight,
  iteration: Sort,
  'iteration-start': SortUp,
  'iteration-end': SortDown,
  answer: ChatLineSquare
}

export function getIcon(type: string): Component {
  const normalized = (type || '').toLowerCase().replace(/_/g, '-')
  return ICON_MAP[normalized] ?? Setting
}

export function getNodeTypeLabel(type: string): string {
  const normalized = (type || '').toLowerCase().replace(/_/g, '-')
  if (normalized === 'if-else') return 'IF-ELSE'
  if (normalized === 'question-classifier') return '问题分类'
  if (normalized === 'loop-start') return '循环开始'
  if (normalized === 'loop-end') return '退出循环'
  if (normalized === 'iteration') return '迭代'
  if (normalized === 'iteration-start') return '迭代开始'
  return type || ''
}

export interface GetOutputVariablesOptions {
  difyAppMode?: string
  /** 当前正在编辑的节点若在迭代内，为其 iteration_id；用于迭代节点暴露「当前迭代」item/index */
  iterationContextNodeId?: string
  /** 当前变量来源节点 id（与 iterationContextNodeId 相同时表示「在迭代内选该迭代节点的变量」） */
  currentSourceNodeId?: string
}

const OUTPUT_VARS_META = new Map<string, (data: Record<string, any>, options?: GetOutputVariablesOptions) => { name: string; type: string }[]>()
metaList.forEach(m => {
  if (typeof (m as any).outputVariables === 'function') {
    OUTPUT_VARS_META.set(m.type, (m as any).outputVariables)
  }
})

const STATIC_OUTPUT_VARS: Record<string, { name: string; type: string }[]> = {
  llm: [{ name: 'text', type: 'String' }],
  agent: [{ name: 'text', type: 'String' }],
  'knowledge-retrieval': [{ name: 'result', type: 'Array' }],
  'template-transform': [{ name: 'output', type: 'String' }],
  tool: [{ name: 'text', type: 'String' }],
  'http-request': [
    { name: 'body', type: 'Any' },
    { name: 'status_code', type: 'Number' }
  ],
  assigner: [{ name: 'result', type: 'Any' }],
  'parameter-extractor': [{ name: 'result', type: 'Object' }],
  'document-extractor': [
    { name: 'text', type: 'String' },
    { name: 'result', type: 'Any' }
  ],
  'list-operator': [{ name: 'result', type: 'Any' }],
  'human-input': [{ name: 'result', type: 'Any' }]
}

export function getOutputVariables(
  type: string,
  nodeData: Record<string, any>,
  options?: GetOutputVariablesOptions
): { name: string; type: string }[] {
  if (type === 'end') return []
  if (type === 'if-else') return []
  if (type === 'question-classifier') return []

  const normalized = (type || '').toLowerCase().replace(/_/g, '-')
  const fromMeta = OUTPUT_VARS_META.get(normalized)
  if (fromMeta) return fromMeta(nodeData || {}, options)

  return STATIC_OUTPUT_VARS[normalized] ?? []
}
