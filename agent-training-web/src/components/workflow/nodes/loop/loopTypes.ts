/** 循环变量项（与 工作流图 一致） */
export interface LoopVariable {
  id: string
  label: string
  value: string | number | boolean | [string, string]
  value_type: 'constant' | 'variable'
  var_type: 'string' | 'number' | 'boolean'
}

/** 终止条件项（与 工作流图 一致，variable_selector: [节点 id, 变量 key]） */
export interface LoopBreakCondition {
  id: string
  comparison_operator: string
  value: string | number | boolean
  varType?: string
  variable_selector: [string, string]
}

/** 循环内「开始」节点 ID 后缀，loop 节点 id + SUFFIX = loop-start 节点 id */
export const LOOP_START_NODE_ID_SUFFIX = 'start'

export function getLoopStartNodeId(loopNodeId: string): string {
  return `${loopNodeId}${LOOP_START_NODE_ID_SUFFIX}`
}

export function isLoopStartNodeId(loopNodeId: string, nodeId: string): boolean {
  return nodeId === getLoopStartNodeId(loopNodeId)
}

export function createDefaultLoopVariable(overrides?: Partial<LoopVariable>): LoopVariable {
  return {
    id: `var-${Date.now()}-${Math.random().toString(36).slice(2, 9)}`,
    label: 'var',
    value: '',
    value_type: 'constant',
    var_type: 'string',
    ...overrides
  }
}

export function createDefaultBreakCondition(loopNodeId: string, variableLabel?: string, type: LoopVariable['var_type'] = 'string'): LoopBreakCondition {
  return {
    id: `cond-${Date.now()}-${Math.random().toString(36).slice(2, 9)}`,
    comparison_operator: '=',
    value: type === 'boolean' ? 'true' : type === 'number' ? '0' : '',
    varType: type,
    variable_selector: [loopNodeId, variableLabel ?? '']
  }
}
