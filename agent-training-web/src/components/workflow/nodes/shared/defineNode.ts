import type { Component } from 'vue'
import type {
  CanvasNodeContext,
  GetOutputVariablesOptions,
  NormalizeDifyDataContext,
  NormalizeFormDataContext,
  SourceHandle,
  WorkflowNodeDefinition,
  WorkflowNodeSidebarMeta,
  WorkflowOutputVariable
} from '../types'

interface NodeMetaLike {
  type: string
  label: string
  icon: Component
  defaultData: () => Record<string, unknown>
  outputVariables?: (
    data: Record<string, any>,
    options?: GetOutputVariablesOptions
  ) => WorkflowOutputVariable[]
}

interface DefineNodeOptions {
  configComponent?: Component
  canvasSummary?: (data: Record<string, any>, context: CanvasNodeContext) => string[]
  sourceHandles?: (data: Record<string, any>, context: CanvasNodeContext) => SourceHandle[]
  normalizeFormData?: (
    data: Record<string, any>,
    context: NormalizeFormDataContext
  ) => Record<string, any>
  normalizeDifyData?: (
    data: Record<string, any>,
    context: NormalizeDifyDataContext
  ) => Record<string, any>
  sidebar?: WorkflowNodeSidebarMeta
}

export function defineNode(meta: NodeMetaLike, options: DefineNodeOptions = {}): WorkflowNodeDefinition {
  return {
    type: meta.type,
    label: meta.label,
    icon: meta.icon,
    defaultData: meta.defaultData,
    configComponent: options.configComponent,
    outputVariables: (data, outputOptions) => meta.outputVariables?.(data || {}, outputOptions) ?? [],
    canvasSummary: options.canvasSummary ?? (() => []),
    sourceHandles: options.sourceHandles ?? (() => []),
    normalizeFormData: options.normalizeFormData ?? (data => data),
    normalizeDifyData: options.normalizeDifyData ?? (data => data),
    sidebar: options.sidebar ?? { draggable: true }
  }
}

export function ensureArrayField(data: Record<string, any>, key: string, fallback: any[] = []) {
  if (!Array.isArray(data[key])) data[key] = fallback
}

export function ensureObjectField(data: Record<string, any>, key: string, fallback: Record<string, any>) {
  if (!data[key] || typeof data[key] !== 'object') data[key] = fallback
}
