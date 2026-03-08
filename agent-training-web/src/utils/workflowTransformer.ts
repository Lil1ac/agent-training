import type { DifyGraph } from '@/types'
import type { Node, Edge } from '@vue-flow/core'

/**
 * 将 Dify DSL 图结构转换为 Vue Flow 的 nodes/edges。
 *
 * 核心逻辑：
 * - loop 节点 → Vue Flow type='custom-loop'，显式 style width/height 使其成为容器
 * - loop-start 节点 → Vue Flow type='custom-loop-start'，不可拖拽/选中
 * - iteration 节点 → Vue Flow type='custom-iteration'，显式 style width/height 使其成为容器
 * - iteration-start 节点 → Vue Flow type='custom-iteration-start'，不可拖拽/选中
 * - 有 parentId 的节点 → 设置 parentNode，保持相对定位（Vue Flow 原生父子关系）
 * - 其他节点 → type='custom'，绝对定位
 */
export const difyToVueFlow = (graph: DifyGraph): { nodes: Node[]; edges: Edge[] } => {
  if (!graph) return { nodes: [], edges: [] }

  const rawNodes = graph.nodes || []

  // 父节点（loop / iteration）必须排在子节点之前，Vue Flow 才能正确解析 parentNode
  const sorted = [...rawNodes].sort((a, b) => {
    const aIsLoop = a.data?.type === 'loop'
    const bIsLoop = b.data?.type === 'loop'
    const aIsIteration = a.data?.type === 'iteration'
    const bIsIteration = b.data?.type === 'iteration'
    const aIsContainer = aIsLoop || aIsIteration
    const bIsContainer = bIsLoop || bIsIteration
    if (aIsContainer && !bIsContainer && b.parentId === a.id) return -1
    if (bIsContainer && !aIsContainer && a.parentId === b.id) return 1
    if (aIsContainer && !bIsContainer) return -1
    if (bIsContainer && !aIsContainer) return 1
    return 0
  })

  const nodes: Node[] = sorted.map((node) => {
    const nodeType = node.data?.type || node.type || 'default'

    let vfType = 'custom'
    if (nodeType === 'loop') vfType = 'custom-loop'
    if (nodeType === 'loop-start' || node.type === 'custom-loop-start') vfType = 'custom-loop-start'
    if (nodeType === 'iteration') vfType = 'custom-iteration'
    if (nodeType === 'iteration-start' || node.type === 'custom-iteration-start') vfType = 'custom-iteration-start'

    const data: Record<string, unknown> = {
      ...node.data,
      originalType: nodeType,
      label: node.data?.title || node.id
    }

    const result: Record<string, unknown> = {
      id: node.id,
      position: node.position || { x: 0, y: 0 },
      type: vfType,
      data
    }

    if (vfType === 'custom-loop' || vfType === 'custom-iteration') {
      const w = node.width || node.data?.width || (vfType === 'custom-iteration' ? 386 : 800)
      const h = node.height || node.data?.height || (vfType === 'custom-iteration' ? 175 : 300)
      result.style = { width: `${Math.round(Number(w))}px`, height: `${Math.round(Number(h))}px` }
      result.zIndex = node.zIndex ?? 1
    } else {
      if (node.width) result.width = node.width
      if (node.height) result.height = node.height
    }

    if (node.parentId) {
      result.parentNode = node.parentId
      result.expandParent = false
      result.zIndex = node.zIndex ?? 1002
      const parentId = node.parentId
      const parent = rawNodes.find((n: any) => n.id === parentId)
      const parentType = parent?.data?.type
      if (parentType === 'iteration') {
        data.isInIteration = true
        data.iteration_id = parentId
      } else {
        data.isInLoop = true
        data.loop_id = parentId
      }
    }

    if (vfType === 'custom-loop-start' || vfType === 'custom-iteration-start') {
      result.draggable = false
      result.selectable = false
    }

    return result as Node
  })

  const edges: Edge[] = (graph.edges || []).map((edge) => ({
    id: edge.id,
    source: edge.source,
    target: edge.target,
    sourceHandle: edge.sourceHandle,
    targetHandle: edge.targetHandle,
    type: 'smoothstep',
    class: 'edge-data-packet',
    animated: false,
    data: edge.data,
    zIndex: edge.zIndex ?? 0,
    selectable: true
  }))

  return { nodes, edges }
}
