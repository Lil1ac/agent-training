import type { Component } from 'vue'
import { RefreshLeft } from '@element-plus/icons-vue'

/**
 * 循环开始节点（Dify：循环内首个执行节点，由 loop 的 start_node_id 指向）
 * 画布上与 loop 同时创建，id = loopId + 'start'，无需用户配置。
 */
export const type = 'loop-start'
export const label = '循环开始'
export const icon: Component = RefreshLeft
export const defaultData = () => ({
  type: 'loop-start' as const,
  title: ''
})

/** 循环开始节点无独立输出，透传由 loop 的 loop_variables 提供 */
export function outputVariables(): { name: string; type: string }[] {
  return []
}
