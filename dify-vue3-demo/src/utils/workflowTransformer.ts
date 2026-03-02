import type { DifyGraph } from '@/types'
import type { Node, Edge } from '@vue-flow/core'

/**
 * 画布逻辑：扁平节点。不依赖 Vue Flow 的 parentNodeId，所有节点同一层级。
 * - 加载 Dify DSL 时：把带 parentId 的节点转为绝对坐标，并在 data 中存 loop_id 便于序列化写回
 * - 导出时由 WorkflowSerializer 根据 data.loop_id 写回 parentId 和相对位置
 */
export const difyToVueFlow = (graph: DifyGraph): { nodes: Node[]; edges: Edge[] } => {
  if (!graph) return { nodes: [], edges: [] }

  const rawNodes = graph.nodes || []
  const idToNode = new Map<string, (typeof rawNodes)[0]>()
  rawNodes.forEach((n) => idToNode.set(n.id, n))

  // 先算每个节点的绝对坐标（有 parent 的用 parent 位置 + 自身相对位置）
  const absolutePosition = new Map<string, { x: number; y: number }>()
  function getAbsPos(node: (typeof rawNodes)[0]): { x: number; y: number } {
    const cached = absolutePosition.get(node.id)
    if (cached) return cached
    const pos = node.position || { x: 0, y: 0 }
    if (!node.parentId) {
      absolutePosition.set(node.id, pos)
      return pos
    }
    const parent = idToNode.get(node.parentId)
    const parentPos = parent ? getAbsPos(parent) : { x: 0, y: 0 }
    const abs = { x: parentPos.x + pos.x, y: parentPos.y + pos.y }
    absolutePosition.set(node.id, abs)
    return abs
  }
  rawNodes.forEach((n) => getAbsPos(n))

  const nodes: Node[] = rawNodes.map((node) => {
    const nodeType = node.data?.type || node.type || 'default'
    const pos = absolutePosition.get(node.id) || node.position || { x: 0, y: 0 }
    const data: Record<string, unknown> = {
      ...node.data,
      originalType: nodeType,
      label: node.data?.title || node.id
    }
    if (node.parentId) {
      const parent = idToNode.get(node.parentId)
      const pt = parent?.data?.type || parent?.type || ''
      if (pt === 'loop') data.loop_id = node.parentId
    }
    return {
      id: node.id,
      position: pos,
      type: 'custom',
      data,
      width: node.width,
      height: node.height
    } as Node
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
    data: edge.data
  }))

  return { nodes, edges }
}
