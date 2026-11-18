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
  /** 父节点 id（如循环容器），与 Dify 导出一致 */
  parentId?: string
  /** 画布绝对坐标，用于布局与 hit-test */
  positionAbsolute?: { x: number; y: number }
  draggable?: boolean
  selectable?: boolean
  zIndex?: number
}

export interface DifyEdge {
  id: string
  source: string
  target: string
  sourceHandle?: string
  targetHandle?: string
  type?: string
  /** 连线层级由平台保存，并在加载画布时恢复。 */
  zIndex?: number
  data?: {
    sourceType?: string
    targetType?: string
    isInIteration?: boolean
    isInLoop?: boolean
    loop_id?: string
    iteration_id?: string
    [key: string]: any
  }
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
