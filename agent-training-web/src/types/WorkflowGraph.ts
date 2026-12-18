export interface WorkflowNode {
  id: string
  data: Record<string, any>
  position: { x: number; y: number }
  width?: number
  height?: number
  /** 迭代或循环容器的节点 ID */
  parentId?: string
  zIndex?: number
}

export interface WorkflowEdge {
  id: string
  source: string
  target: string
  port?: string
  /** 连线层级由平台保存，并在加载画布时恢复。 */
  zIndex?: number
}

export interface WorkflowViewport {
  x: number
  y: number
  zoom: number
}

export interface WorkflowGraph {
  nodes: WorkflowNode[]
  edges: WorkflowEdge[]
  viewport?: WorkflowViewport
}
