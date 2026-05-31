import type { Component } from 'vue'
import { Collection } from '@element-plus/icons-vue'
import { getDefaultLlmModel } from '@/config/defaultModel'

export const type = 'question-classifier'
export const label = '问题分类'
export const icon: Component = Collection
export const defaultData = () => ({
  title: '问题分类',
  type: 'question-classifier',
  query_variable_selector: [],
  model: getDefaultLlmModel(),
  classes: [{ id: `qc-${Date.now()}`, name: '分类 A' }],
  instruction: ''
})

export function outputVariables(): { name: string; type: string }[] {
  return [
    { name: 'class_name', type: 'String' },
    { name: 'usage', type: 'Object' }
  ]
}
