import type { Component } from 'vue'
import { Sort } from '@element-plus/icons-vue'
import { getIterationStartNodeId } from './iterationTypes'

export const type = 'iteration'
export const label = '迭代'
export const icon: Component = Sort

export const defaultData = () => ({
  type: 'iteration' as const,
  title: '迭代',
  /** 迭代入口节点 id，通常为 iterationId + 'start' */
  start_node_id: '' as string,
  /** [节点id, 输出变量] 从该节点取数组作为迭代项 */
  iterator_selector: ['', ''] as [string, string],
  /** [节点id, 输出变量] 收集迭代内该节点的输出 */
  output_selector: ['', ''] as [string, string],
  // 新建节点采用较小的实训用量，导入未声明的旧图按引擎缺省值显示。
  limit: 8,
  parallel_nums: 2,
  is_parallel: false,
  iterator_input_type: 'array[string]' as string,
  output_type: 'array[string]' as string
})

/** 创建新迭代时，用迭代节点 id 生成 start_node_id（供画布 onDrop 使用） */
export function getStartNodeIdForNewIteration(iterationNodeId: string): string {
  return getIterationStartNodeId(iterationNodeId)
}
