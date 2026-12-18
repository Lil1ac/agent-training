import type { Component } from 'vue'
import type {
  CanvasNodeContext,
  NormalizeFormDataContext,
  SourceHandle,
  WorkflowNodeDefinition,
  WorkflowNodeSidebarMeta,
} from '../types'
import { initialNodeData, nativeSummary } from '@/utils/workflowGraphSpec'

interface NodeMetaLike {
  type: string
  label: string
  icon: Component
  defaultData: () => Record<string, unknown>
}

interface DefineNodeOptions {
  configComponent?: Component
  canvasSummary?: (data: Record<string, any>, context: CanvasNodeContext) => string[]
  sourceHandles?: (data: Record<string, any>, context: CanvasNodeContext) => SourceHandle[]
  normalizeFormData?: (
    data: Record<string, any>,
    context: NormalizeFormDataContext
  ) => Record<string, any>
  sidebar?: WorkflowNodeSidebarMeta
}

export function defineNode(meta: NodeMetaLike, options: DefineNodeOptions = {}): WorkflowNodeDefinition {
  return {
    type: meta.type,
    label: meta.label,
    icon: meta.icon,
    defaultData: () => initialNodeData(meta.type, meta.defaultData()),
    configComponent: options.configComponent,
    canvasSummary: (data, context) => nativeSummary(meta.type, data) ?? options.canvasSummary?.(data, context) ?? [],
    sourceHandles: options.sourceHandles ?? (() => []),
    normalizeFormData: options.normalizeFormData ?? (data => data),
    sidebar: options.sidebar ?? { draggable: true }
  }
}

export function ensureArrayField(data: Record<string, any>, key: string, fallback: any[] = []) {
  if (!Array.isArray(data[key])) data[key] = fallback
}

export function ensureObjectField(data: Record<string, any>, key: string, fallback: Record<string, any>) {
  if (!data[key] || typeof data[key] !== 'object') data[key] = fallback
}
