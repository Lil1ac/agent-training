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
      originalType: node.data.type || node.type || 'default', 
      label: node.data.title || node.id
    },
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
