import type { Component } from 'vue'
import { Document } from '@element-plus/icons-vue'

export const type = 'template-transform'
export const label = '模板转换'
export const icon: Component = Document
export const defaultData = () => ({
  title: '模板转换',
  type: 'template-transform',
  template: '',
  variables: []
})

const OUTPUT_VARS = [{ name: 'output', type: 'String' }]
export function outputVariables(): { name: string; type: string }[] {
  return OUTPUT_VARS
}
