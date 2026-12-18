import type { Component } from 'vue'
import { EditPen } from '@element-plus/icons-vue'

export const type = 'template-transform'
export const label = '模板转换'
export const icon: Component = EditPen
export const defaultData = () => ({
  title: '模板转换',
  type: 'template-transform',
  template: '',
  variables: []
})
