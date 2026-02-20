export interface DifyNode {
  id: string
  data: Record<string, any>
  position: { x: number; y: number }
  type: string
  width?: number
  height?: number
  selected?: boolean
  sourcePosition?: string
  targetPosition?: string
}

export interface DifyEdge {
  id: string
  source: string
  target: string
  sourceHandle?: string
  targetHandle?: string
  type?: string
  data?: Record<string, any>
}

export interface DifyViewport {
  x: number
  y: number
  zoom: number
}

export interface DifyGraph {
  nodes: DifyNode[]
  edges: DifyEdge[]
  viewport?: DifyViewport
}
