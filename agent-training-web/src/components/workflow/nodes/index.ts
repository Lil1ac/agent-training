import type { Component } from 'vue'
import {
  agentDefinition,
  answerDefinition,
  assignerDefinition,
  codeDefinition,
  documentExtractorDefinition,
  httpRequestDefinition,
  listOperatorDefinition,
  parameterExtractorDefinition,
  questionClassifierDefinition,
  toolDefinition
} from './actionNodes'
import { Setting } from '@element-plus/icons-vue'
import type {
  CanvasNodeContext,
  SourceHandle,
  WorkflowNodeDefinition
} from './types'

import { definition as startDefinition } from './start/definition'
import { definition as endDefinition } from './end/definition'
import { definition as llmDefinition } from './llm/definition'
import { definition as knowledgeRetrievalDefinition } from './knowledge-retrieval/definition'
import { definition as ifElseDefinition } from './if-else/definition'
import { definition as templateTransformDefinition } from './template-transform/definition'
import { definition as variableAggregatorDefinition } from './variable-aggregator/definition'
import { definition as loopDefinition } from './loop/definition'
import { definition as loopEndDefinition } from './loop-end/definition'
import { definition as iterationDefinition } from './iteration/definition'
import { definition as loopStartDefinition } from './loop-start/definition'
import { definition as iterationStartDefinition } from './iteration-start/definition'

export type {
  CanvasNodeContext,
  NormalizeFormDataContext,
  SourceHandle,
  WorkflowNodeDefinition,
  WorkflowNodeSidebarMeta,
} from './types'

export interface NodeTypeItem {
  type: string
  label: string
  icon: Component
  defaultData: Record<string, unknown>
}

const definitions: WorkflowNodeDefinition[] = [
  startDefinition,
  endDefinition,
  llmDefinition,
  knowledgeRetrievalDefinition,
  ifElseDefinition,
  codeDefinition,
  httpRequestDefinition,
  templateTransformDefinition,
  agentDefinition,
  questionClassifierDefinition,
  toolDefinition,
  variableAggregatorDefinition,
  assignerDefinition,
  parameterExtractorDefinition,
  documentExtractorDefinition,
  listOperatorDefinition,
  loopDefinition,
  loopEndDefinition,
  iterationDefinition,
  answerDefinition,
  loopStartDefinition,
  iterationStartDefinition
]

const definitionMap = new Map(definitions.map(definition => [definition.type, definition]))

function normalizeType(type: string | undefined): string {
  return (type || '').toLowerCase().replace(/_/g, '-')
}

export const NODE_DEFINITIONS = definitions

export const NODE_TYPES: NodeTypeItem[] = definitions
  .filter(definition => !definition.sidebar.internal)
  .map(definition => ({
    type: definition.type,
    label: definition.label,
    icon: definition.icon,
    defaultData: definition.defaultData()
  }))

export function getNodeDefinition(type: string | undefined): WorkflowNodeDefinition | undefined {
  return definitionMap.get(normalizeType(type))
}

/** 仅使用注册表中的类型生成主题变量，旧图或未知节点沿用中性色。 */
export function getNodeColor(type: string | undefined): string {
  return `var(--node-type-${getNodeDefinition(type)?.type ?? 'generic'})`
}

export function getDefaultDataForType(type: string): Record<string, unknown> {
  return getNodeDefinition(type)?.defaultData() ?? {}
}

export { getStartNodeIdForNewLoop } from './loop/meta'
export { getStartNodeIdForNewIteration } from './iteration/meta'

export function getConfigComponent(type: string): Component | undefined {
  return getNodeDefinition(type)?.configComponent
}

export function getIcon(type: string): Component {
  return getNodeDefinition(type)?.icon ?? Setting
}

export function getNodeTypeLabel(type: string): string {
  return getNodeDefinition(type)?.label ?? type ?? ''
}

export function getCanvasSummary(
  type: string,
  nodeData: Record<string, any>,
  context: CanvasNodeContext
): string[] {
  return getNodeDefinition(type)?.canvasSummary(nodeData || {}, context) ?? []
}

export function getSourceHandles(
  type: string,
  nodeData: Record<string, any>,
  context: CanvasNodeContext
): SourceHandle[] {
  return getNodeDefinition(type)?.sourceHandles(nodeData || {}, context) ?? []
}

export function normalizeNodeFormData(
  type: string,
  data: Record<string, any>,
  context: { isChatWorkflow?: boolean } = {}
): Record<string, any> {
  return getNodeDefinition(type)?.normalizeFormData(data, context) ?? data
}
