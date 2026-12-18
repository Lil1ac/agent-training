/**
 * 工作流循环节点公共逻辑（标准/自由等模式共用）
 * 从 nodes/loop 抽取，供画布、循环容器节点、协议配置等使用
 */
import {
  getLoopStartNodeId,
  isLoopStartNodeId,
  LOOP_START_NODE_ID_SUFFIX,
  type LoopVariable,
  type LoopBreakCondition
} from '@/components/workflow/nodes/loop/loopTypes'
import { getStartNodeIdForNewLoop } from '@/components/workflow/nodes/loop/meta'
import { getIterationStartNodeId } from '@/components/workflow/nodes/iteration/iterationTypes'
import { getStartNodeIdForNewIteration } from '@/components/workflow/nodes/iteration/meta'

export {
  getLoopStartNodeId,
  getStartNodeIdForNewLoop,
  isLoopStartNodeId,
  LOOP_START_NODE_ID_SUFFIX,
  type LoopVariable,
  type LoopBreakCondition
}

export { getStartNodeIdForNewIteration, getIterationStartNodeId }

/** 容器内的入口与普通子节点具有相同的父节点关系。 */
export function getChildNodeIds(parent: string, nodes: Array<{ id: string; parentNode?: string }>): string[] {
  return nodes.filter(node => node.parentNode === parent).map(node => node.id)
}

/** 获取与给定节点 id 集合相连的边 id 列表 */
export function getEdgeIdsConnectedToNodes(
  nodeIds: string[],
  edges: Array<{ id: string; source: string; target: string }>
): string[] {
  const set = new Set(nodeIds)
  return edges
    .filter((e) => set.has(e.source) || set.has(e.target))
    .map((e) => e.id)
}
