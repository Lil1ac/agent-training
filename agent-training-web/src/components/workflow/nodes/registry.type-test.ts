import type { Component } from 'vue'
import {
  getCanvasSummary,
  getNodeDefinition,
  getSourceHandles,
  normalizeNodeDataForDify,
  normalizeNodeFormData,
  type WorkflowNodeDefinition
} from './index'

const definition = getNodeDefinition('llm')

const _typeCheck: WorkflowNodeDefinition = {
  type: 'example',
  label: 'Example',
  icon: definition?.icon as Component,
  defaultData: () => ({ type: 'example' }),
  configComponent: definition?.configComponent,
  outputVariables: () => [],
  canvasSummary: () => [],
  sourceHandles: () => [],
  normalizeFormData: data => data,
  normalizeDifyData: data => data,
  sidebar: { category: 'example', draggable: true }
}

const summary = getCanvasSummary('llm', { model: { name: 'model-a' } }, { nodeId: 'llm-1' })
const handles = getSourceHandles('if-else', { cases: [] }, { nodeId: 'branch-1' })
const normalized = normalizeNodeFormData('start', { type: 'start' }, { isChatWorkflow: false })
const difyData = normalizeNodeDataForDify('start', { type: 'start', variables: [] })

void _typeCheck
void summary
void handles
void normalized
void difyData
