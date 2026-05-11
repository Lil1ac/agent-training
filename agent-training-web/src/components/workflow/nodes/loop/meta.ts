import type { Component } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import {
  createDefaultLoopVariable,
  createDefaultBreakCondition,
  getLoopStartNodeId,
  type DifyLoopVariable,
  type DifyLoopBreakCondition
} from './loopTypes'

export type { DifyLoopVariable, DifyLoopBreakCondition }

const defaultLoopData = () => {
  const loopIdPlaceholder = ''
  return {
    type: 'loop' as const,
    title: '循环',
    loop_variables: [
      createDefaultLoopVariable({ label: 'num', value: '0', var_type: 'number' }),
      createDefaultLoopVariable({ label: 'context', value: '还没有完成', var_type: 'string' }),
      createDefaultLoopVariable({ label: 'result', value: '', var_type: 'string' })
    ] as DifyLoopVariable[],
    break_conditions: [] as DifyLoopBreakCondition[],
    logical_operator: 'and' as const,
    loop_count: 10,
    error_handle_mode: 'terminated' as const,
    /** Dify：循环内首个执行节点 id，通常为 loop-start 节点（id = loopId + 'start'） */
    start_node_id: loopIdPlaceholder
  }
}

export const type = 'loop'
export const label = '循环'
export const icon: Component = Refresh
export const defaultData = defaultLoopData

/** 循环节点在变量选择器中暴露 loop_variables 作为可选变量（与 Dify 一致） */
export function outputVariables(data: Record<string, any>): { name: string; type: string }[] {
  const vars = data?.loop_variables
  if (!Array.isArray(vars)) return []
  return vars.map((v: { label?: string; var_type?: string }) => ({
    name: String(v?.label ?? ''),
    type: String(v?.var_type ?? 'string').replace(/^string$/i, 'String').replace(/^number$/i, 'Number').replace(/^object$/i, 'Object').replace(/^boolean$/i, 'Boolean') || 'String'
  })).filter((v: { name: string }) => v.name)
}

/** 创建新循环时，用循环节点 id 生成 start_node_id（供画布 onDrop 使用） */
export function getStartNodeIdForNewLoop(loopNodeId: string): string {
  return getLoopStartNodeId(loopNodeId)
}
