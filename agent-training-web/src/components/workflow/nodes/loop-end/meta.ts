import type { Component } from 'vue'
import { RefreshRight } from '@element-plus/icons-vue'

/**
 * 退出循环节点（Dify：Exit Loop Node，执行到此节点时立即结束循环）
 * 需放在循环内，通过 data.loop_id 归属到对应 loop。
 */
export const type = 'loop-end'
export const label = '退出循环'
export const icon: Component = RefreshRight
export const defaultData = () => ({
  type: 'loop-end' as const,
  title: '退出循环'
})

/** 退出循环节点无输出 */
export function outputVariables(): { name: string; type: string }[] {
  return []
}
