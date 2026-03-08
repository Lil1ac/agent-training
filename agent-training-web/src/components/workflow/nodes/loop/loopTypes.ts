/**
 * 循环节点与 Dify DSL 对齐的类型与常量
 * 参考：Dify Loop 节点（循环变量、终止条件、start_node_id、parentId）
 */

/** 循环变量项（与 Dify DSL 一致） */
export interface DifyLoopVariable {
  id: string
  label: string
  value: string
  value_type: 'constant' | 'variable'
  var_type: 'string' | 'number' | 'object' | 'boolean' | 'array[string]' | 'array[number]' | 'array[object]' | 'array[boolean]'
}

/** 终止条件项（与 Dify DSL 一致，variable_selector: [节点 id, 变量 key]） */
export interface DifyLoopBreakCondition {
  id: string
  comparison_operator: string
  value: string
  varType: string
  variable_selector: [string, string]
}

/** 循环节点 data 中错误处理模式（Dify） */
export type DifyLoopErrorHandleMode = 'terminated' | 'continue'

/** 循环内「开始」节点 ID 后缀，与 Dify 约定一致：loop 节点 id + SUFFIX = loop-start 节点 id */
export const LOOP_START_NODE_ID_SUFFIX = 'start'

export function getLoopStartNodeId(loopNodeId: string): string {
  return `${loopNodeId}${LOOP_START_NODE_ID_SUFFIX}`
}

export function isLoopStartNodeId(loopNodeId: string, nodeId: string): boolean {
  return nodeId === getLoopStartNodeId(loopNodeId)
}

export function createDefaultLoopVariable(overrides?: Partial<DifyLoopVariable>): DifyLoopVariable {
  return {
    id: `var-${Date.now()}-${Math.random().toString(36).slice(2, 9)}`,
    label: 'var',
    value: '',
    value_type: 'constant',
    var_type: 'string',
    ...overrides
  }
}

export function createDefaultBreakCondition(loopNodeId: string, variableLabel?: string): DifyLoopBreakCondition {
  return {
    id: `cond-${Date.now()}-${Math.random().toString(36).slice(2, 9)}`,
    comparison_operator: '=',
    value: '',
    varType: 'number',
    variable_selector: [loopNodeId, variableLabel ?? '']
  }
}
