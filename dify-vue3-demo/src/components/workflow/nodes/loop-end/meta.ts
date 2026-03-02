import type { Component } from 'vue'
import { Setting } from '@element-plus/icons-vue'

export const type = 'loop-end'
export const label = '循环结束'
export const icon: Component = Setting
export const defaultData = () => ({
  type: 'loop-end',
  title: '循环结束'
})
