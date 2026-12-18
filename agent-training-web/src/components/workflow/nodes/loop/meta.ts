import type { Component } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import {
  createDefaultLoopVariable,
  getLoopStartNodeId,
  type LoopVariable,
  type LoopBreakCondition
} from './loopTypes'

export type { LoopVariable, LoopBreakCondition }

const defaultLoopData = () => {
  const loopIdPlaceholder = ''
  return {
    type: 'loop' as const,
    title: '循环',
    loop_variables: [
      createDefaultLoopVariable({ label: 'num', value: '0', var_type: 'number' })
    ] as LoopVariable[],
    break_conditions: [] as LoopBreakCondition[],
    logical_operator: 'and' as const,
    loop_count: 10,
    start_node_id: loopIdPlaceholder
  }
}

export const type = 'loop'
export const label = '循环'
export const icon: Component = Refresh
export const defaultData = defaultLoopData

/** 创建新循环时，用循环节点 id 生成 start_node_id（供画布 onDrop 使用） */
export function getStartNodeIdForNewLoop(loopNodeId: string): string {
  return getLoopStartNodeId(loopNodeId)
}
