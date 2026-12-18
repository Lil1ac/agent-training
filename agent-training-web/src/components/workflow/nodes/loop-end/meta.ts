import type { Component } from 'vue'
import { RefreshRight } from '@element-plus/icons-vue'

/**
 * 退出循环节点（Exit Loop Node，执行到此节点时立即结束循环）
 * 需放在循环内，通过 parentId 指定所属循环。
 */
export const type = 'loop-end'
export const label = '退出循环'
export const icon: Component = RefreshRight
export const defaultData = () => ({
  type: 'loop-end' as const,
  title: '退出循环'
})
