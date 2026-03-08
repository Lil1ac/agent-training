import type { Component } from 'vue'
import { VideoPlay } from '@element-plus/icons-vue'

export const type = 'end'
export const label = '结束'
export const icon: Component = VideoPlay
export const defaultData = () => ({
  type: 'end',
  title: '输出',
  outputs: []
})

/** 结束节点输出在 Config 里配置，此处不用于 ref 列表 */
export function outputVariables(_data: Record<string, any>): { name: string; type: string }[] {
  return []
}
