import type { MergedNode } from '@/api/types'
import { getNodeTypeLabel } from '@/components/workflow/nodes'

export function executionNodeName(node: MergedNode): string {
  // 优先显示学生命名；老记录仅存类型时，复用画布上的中文类型名。
  const base = node.title?.trim() || getNodeTypeLabel(node.nodeType || '') || '节点'
  if (node.loop_index !== undefined) return `${base} · 第 ${node.loop_index + 1} 轮`
  return base
}

export function isExecutionNodeDone(node: MergedNode): boolean {
  return node.event === 'node_finished'
}

export function isExecutionNodeFailed(node: MergedNode): boolean {
  const status = (node.status || '').toUpperCase()
  return status === 'FAILED' || status === 'ERROR' || status === 'STOPPED'
}
