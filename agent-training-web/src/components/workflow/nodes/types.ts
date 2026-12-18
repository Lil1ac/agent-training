import type { Component } from 'vue'

export interface CanvasNodeContext {
  nodeId: string
}

export interface SourceHandle {
  id: string
  label: string
}

export interface NormalizeFormDataContext {
  isChatWorkflow?: boolean
}

export interface WorkflowNodeSidebarMeta {
  category?: string
  draggable?: boolean
  internal?: boolean
}

export interface WorkflowNodeDefinition {
  type: string
  label: string
  icon: Component
  defaultData: () => Record<string, unknown>
  configComponent?: Component
  canvasSummary: (data: Record<string, any>, context: CanvasNodeContext) => string[]
  sourceHandles: (data: Record<string, any>, context: CanvasNodeContext) => SourceHandle[]
  normalizeFormData: (
    data: Record<string, any>,
    context: NormalizeFormDataContext
  ) => Record<string, any>
  sidebar: WorkflowNodeSidebarMeta
}
