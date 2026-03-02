import type { Component } from 'vue'
import { Setting } from '@element-plus/icons-vue'

/** 循环变量项，与 Dify DSL 一致 */
export interface LoopVariableItem {
  id: string
  label: string
  value: string
  value_type: 'constant' | 'variable'
  var_type: 'string' | 'number' | 'object' | 'boolean' | 'array[string]' | 'array[number]' | 'array[object]' | 'array[boolean]'
}

/** 终止条件项，与 Dify DSL 一致 */
export interface LoopBreakCondition {
  id: string
  comparison_operator: string
  value: string
  varType: string
  variable_selector: [string, string]
}

const defaultLoopVariable = (overrides?: Partial<LoopVariableItem>): LoopVariableItem => ({
  id: `var-${Date.now()}-${Math.random().toString(36).slice(2, 9)}`,
  label: 'var',
  value: '',
  value_type: 'constant',
  var_type: 'string',
  ...overrides
})

const defaultBreakCondition = (): LoopBreakCondition => ({
  id: `cond-${Date.now()}-${Math.random().toString(36).slice(2, 9)}`,
  comparison_operator: '=',
  value: '',
  varType: 'number',
  variable_selector: ['', '']
})

export const type = 'loop'
export const label = '循环'
export const icon: Component = Setting
export const defaultData = () => ({
  type: 'loop',
  title: '循环',
  loop_variables: [
    defaultLoopVariable({ label: 'num', value: '0', var_type: 'number' }),
    defaultLoopVariable({ label: 'context', value: '还没有完成', var_type: 'string' }),
    defaultLoopVariable({ label: 'result', value: '', var_type: 'string' })
  ] as LoopVariableItem[],
  break_conditions: [] as LoopBreakCondition[],
  logical_operator: 'and' as const,
  loop_count: 10,
  error_handle_mode: 'terminated' as const,
  start_node_id: '' as string
})
