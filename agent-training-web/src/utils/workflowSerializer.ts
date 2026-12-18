/**
 * 将画布变更应用到原图，生成可保存、可执行的完整工作流。
 */
import { useTaskStore } from '@/stores/taskStore'
import { deepClone, getActiveWorkflowNodes, setByPath } from '@/utils/workflowGraph'
import { FLOW_VERSION, nativeEdge, nativeNode, supportsWorkflowNode } from '@/utils/workflowGraphSpec'

interface GenerateDiffResult {
  flowVersion: string
  nodes: any[]
  edges: any[]
  viewport?: { x: number; y: number; zoom: number } | null
}

export const generateDiff = (): GenerateDiffResult => {
  const taskStore = useTaskStore()
  const changes = taskStore.changedData
  const active = getActiveWorkflowNodes(taskStore.originalGraph?.nodes, taskStore.addedNodes, taskStore.deletedNodes)
  // 已保存节点和新节点走同一条路径。只复制可编辑对象，避免序列化 Vue Flow 的内部引用。
  const nodes = active.map(node => {
    const updated = { ...node, position: { ...node.position }, data: deepClone(node.data) }
    for (const [path, value] of Object.entries(changes[node.id] ?? {})) setByPath(updated, path, value)
    return nativeNode(updated)
  })
  return {
    flowVersion: FLOW_VERSION,
    nodes,
    edges: taskStore.currentEdges.map(nativeEdge),
    viewport: taskStore.viewport ?? undefined
  }
}

/** 允许保存未接线的教学草稿，发布和执行再校验完整的有向图。 */
export function validateWorkflowGraph(graph: { nodes?: any[]; edges?: any[] }): boolean {
  return Array.isArray(graph?.nodes) && Array.isArray(graph.edges) &&
    graph.nodes.every(node => typeof node?.id === 'string' && node.id.trim() &&
      supportsWorkflowNode(node.data?.type) && Number.isFinite(node.position?.x) && Number.isFinite(node.position?.y))
}

/** 任务包以 graph 存放工作流，画布和运行单直接使用图对象。 */
export function processGraphData(data: any): { nodes?: any[]; edges?: any[] } | null {
  if (!data) return null
  const o = typeof data === 'string' ? JSON.parse(data) : data
  if (o?.graph) return o.graph
  return o
}

/** 运行记录按图中的节点 ID 关联节点详情。 */
export function getWorkflowNodesFromGraphData(raw: any): any[] {
  const graph = processGraphData(raw)
  return Array.isArray(graph?.nodes) ? graph.nodes : []
}
