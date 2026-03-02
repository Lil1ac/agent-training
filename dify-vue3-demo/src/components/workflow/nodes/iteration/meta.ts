import type { Component } from 'vue'
import { Setting } from '@element-plus/icons-vue'
import { getIterationStartNodeId } from './iterationTypes'

export const type = 'iteration'
export const label = '迭代'
export const icon: Component = Setting

/** 与 Dify 迭代节点 DSL 对齐的默认 data */
export const defaultData = () => ({
  type: 'iteration' as const,
  title: '迭代',
  /** 迭代入口节点 id，通常为 iterationId + 'start' */
  start_node_id: '' as string,
  /** [节点id, 输出变量] 从该节点取数组作为迭代项 */
  iterator_selector: ['', ''] as [string, string],
  /** [节点id, 输出变量] 收集迭代内该节点的输出 */
  output_selector: ['', ''] as [string, string],
  is_parallel: false,
  parallel_nums: 10,
  error_handle_mode: 'terminated' as const,
  flatten_output: true,
  iterator_input_type: 'array[string]' as string,
  output_type: 'array[string]' as string
})

/** 创建新迭代时，用迭代节点 id 生成 start_node_id（供画布 onDrop 使用） */
export function getStartNodeIdForNewIteration(iterationNodeId: string): string {
  return getIterationStartNodeId(iterationNodeId)
}

/** 迭代节点输出由 output_selector 决定，通常为数组（与 Dify 一致） */
export function outputVariables(data: Record<string, any>): { name: string; type: string }[] {
  const outType = (data?.output_type || 'array[string]') as string
  const typeLabel = outType.includes('array') ? 'Array' : 'Any'
  return [{ name: 'result', type: typeLabel }]
}
