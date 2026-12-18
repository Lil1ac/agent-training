/** 迭代内「开始」节点 ID 后缀，iteration 节点 id + SUFFIX = iteration-start 节点 id */
export const ITERATION_START_NODE_ID_SUFFIX = 'start'

export function getIterationStartNodeId(iterationNodeId: string): string {
  return `${iterationNodeId}${ITERATION_START_NODE_ID_SUFFIX}`
}

export function isIterationStartNodeId(iterationNodeId: string, nodeId: string): boolean {
  return nodeId === getIterationStartNodeId(iterationNodeId)
}
