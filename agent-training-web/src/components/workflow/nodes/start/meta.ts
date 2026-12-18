import type { Component } from 'vue'
import { User } from '@element-plus/icons-vue'

export const type = 'start'
export const label = '开始'
export const icon: Component = User

export const defaultData = () => ({
  type: 'start',
  title: '用户输入',
  desc: '',
  variables: [
    {
      variable: 'text',
      label: 'text',
      type: 'text-input',
      max_length: 256,
      required: true,
    }
  ]
})
