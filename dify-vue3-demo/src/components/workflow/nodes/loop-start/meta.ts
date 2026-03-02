import type { Component } from 'vue'
import { Setting } from '@element-plus/icons-vue'

export const type = 'loop-start'
export const label = '循环开始'
export const icon: Component = Setting
export const defaultData = () => ({
  type: 'loop-start',
  title: '循环开始'
})
