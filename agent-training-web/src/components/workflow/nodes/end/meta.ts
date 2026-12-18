import type { Component } from 'vue'
import { Flag } from '@element-plus/icons-vue'

export const type = 'end'
export const label = '结束'
export const icon: Component = Flag
export const defaultData = () => ({
  type: 'end',
  title: '输出',
  outputs: []
})
