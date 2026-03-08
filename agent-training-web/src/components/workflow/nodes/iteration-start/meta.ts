import type { Component } from 'vue'
import { Setting } from '@element-plus/icons-vue'

export const type = 'iteration-start'
export const label = '迭代开始'
export const icon: Component = Setting
export const defaultData = () => ({
  type: 'iteration-start',
  title: '迭代开始'
})

/** 迭代开始节点无独立输出 */
export function outputVariables(): { name: string; type: string }[] {
  return []
}
