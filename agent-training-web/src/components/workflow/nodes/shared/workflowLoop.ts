/**
 * 工作流循环节点公共逻辑（标准/自由等模式共用）
 * 从 nodes/loop 抽取，供画布、循环容器节点、协议配置等使用
 */
import {
  getLoopStartNodeId,
  isLoopStartNodeId,
  LOOP_START_NODE_ID_SUFFIX,
  type DifyLoopVariable,
  type DifyLoopBreakCondition
} from '@/components/workflow/nodes/loop/loopTypes'
import { getStartNodeIdForNewLoop } from '@/components/workflow/nodes/loop/meta'
import { getIterationStartNodeId } from '@/components/workflow/nodes/iteration/iterationTypes'
import { getStartNodeIdForNewIteration } from '@/components/workflow/nodes/iteration/meta'

export {
  getLoopStartNodeId,
  getStartNodeIdForNewLoop,
  isLoopStartNodeId,
  LOOP_START_NODE_ID_SUFFIX,
  type DifyLoopVariable,
  type DifyLoopBreakCondition
}

export { getStartNodeIdForNewIteration, getIterationStartNodeId }

/** 获取属于某循环的所有子节点 id（含 loop-start、循环内节点） */
export function getChildNodeIdsForLoop(
  loopId: string,
  nodes: Array<{ id: string; parentNode?: string; data?: { loop_id?: string } }>
): string[] {
  return nodes
    .filter((n) => n.parentNode === loopId || n.data?.loop_id === loopId)
    .map((n) => n.id)
}

/** 获取属于某迭代容器的所有子节点 id（含 iteration-start、迭代内节点） */
export function getChildNodeIdsForIteration(
  iterationId: string,
  nodes: Array<{ id: string; parentNode?: string; parentId?: string; data?: { iteration_id?: string } }>
): string[] {
  return nodes
    .filter((n) => n.parentNode === iterationId || n.parentId === iterationId || n.data?.iteration_id === iterationId)
    .map((n) => n.id)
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
