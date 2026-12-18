import type { Component } from 'vue'
import { Search } from '@element-plus/icons-vue'

export const type = 'knowledge-retrieval'
export const label = '知识检索'
export const icon: Component = Search
export const defaultData = () => ({ type, title: label })

const OUTPUT_VARS = [{ name: 'result', type: 'Array[Object]' }]
export function outputVariables(): { name: string; type: string }[] {
  return OUTPUT_VARS
}
