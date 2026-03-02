/**
 * 迭代节点与 Dify DSL 对齐的类型与常量
 * 参考：Dify Iteration 节点（iterator_selector、output_selector、start_node_id、parentId）
 */

/** 迭代内「开始」节点 ID 后缀，与 Dify 约定一致：iteration 节点 id + SUFFIX = iteration-start 节点 id */
export const ITERATION_START_NODE_ID_SUFFIX = 'start'

export function getIterationStartNodeId(iterationNodeId: string): string {
  return `${iterationNodeId}${ITERATION_START_NODE_ID_SUFFIX}`
}

export function isIterationStartNodeId(iterationNodeId: string, nodeId: string): boolean {
  return nodeId === getIterationStartNodeId(iterationNodeId)
}
