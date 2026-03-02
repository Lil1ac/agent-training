import type { Component } from 'vue'
import { Setting } from '@element-plus/icons-vue'

export const type = 'iteration'
export const label = '迭代'
export const icon: Component = Setting
export const defaultData = () => ({
  type: 'iteration',
  title: '迭代',
  iterator_selector: ['', ''],
  output_selector: ['', '']
})
