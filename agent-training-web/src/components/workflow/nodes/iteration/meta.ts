import type { Component } from 'vue'
import { Sort } from '@element-plus/icons-vue'
import { getIterationStartNodeId } from './iterationTypes'
import { toDisplayValueType } from '../shared/valueTypes'

export const type = 'iteration'
export const label = '迭代'
export const icon: Component = Sort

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

/** 从 iterator_input_type（如 array[string]）推导当前项类型，用于「当前迭代」的 item */
function elementTypeFromIteratorInputType(iteratorInputType: string): string {
  const t = (iteratorInputType || 'array[string]').trim().toLowerCase()
  const m = /^array\[(.+)\]$/.exec(t)
  if (m) {
    const inner = m[1].trim()
    if (inner === 'string') return 'String'
    if (inner === 'number') return 'Number'
    if (inner === 'object') return 'Object'
    if (inner === 'boolean') return 'Boolean'
    return 'String'
  }
  return 'String'
}

/**
 * 迭代节点作为变量来源时的输出：
 * - 当作为「当前迭代」上下文（编辑的是迭代内子节点）：暴露 item（当前元素）、index（当前下标），与 Dify 当前迭代一致。
 * - 否则：暴露 output（迭代汇总结果）。
 */
export function outputVariables(
  data: Record<string, any>,
  options?: { iterationContextNodeId?: string; currentSourceNodeId?: string }
): { name: string; type: string }[] {
  const isContextForIteration =
    options?.iterationContextNodeId != null &&
    options?.currentSourceNodeId != null &&
    options.iterationContextNodeId === options.currentSourceNodeId

  if (isContextForIteration) {
    const iteratorInputType = (data?.iterator_input_type || 'array[string]') as string
    const itemType = elementTypeFromIteratorInputType(iteratorInputType)
    return [
      { name: 'item', type: itemType },
      { name: 'index', type: 'Number' }
    ]
  }

  const outType = (data?.output_type || 'array[string]') as string
  return [{ name: 'output', type: toDisplayValueType(outType, 'Array[String]') }]
}
