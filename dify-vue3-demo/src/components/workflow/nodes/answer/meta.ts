import type { Component } from 'vue'
import { VideoPlay } from '@element-plus/icons-vue'

export const type = 'answer'
export const label = '直接回复'
export const icon: Component = VideoPlay
export const defaultData = () => ({
  type: 'answer',
  title: '直接回复',
  variables: [],
  answer: ''
})
