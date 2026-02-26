import type { DifyGraph } from '@/types'
import type { Node, Edge } from '@vue-flow/core'

export const difyToVueFlow = (graph: DifyGraph): { nodes: Node[], edges: Edge[] } => {
  if (!graph) return { nodes: [], edges: [] }

  const nodes: Node[] = (graph.nodes || []).map((node) => ({
    id: node.id,
    position: node.position,
    type: 'custom', 
    data: {
      ...node.data,
      originalType: node.data.type || 'default', 
      label: node.data.title || node.id
    },
    // 如果需要保留尺寸，可以取消注释，但 Vue Flow 通常会自动计算
    // width: node.width,
    // height: node.height
  }))

  const edges: Edge[] = (graph.edges || []).map((edge) => ({
    id: edge.id,
    source: edge.source,
    target: edge.target,
    sourceHandle: edge.sourceHandle,
    targetHandle: edge.targetHandle,
    type: 'smoothstep',
    class: 'edge-data-packet',
    animated: false
  }))

  return { nodes, edges }
}
