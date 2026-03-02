import type { Component } from 'vue'
import { Document } from '@element-plus/icons-vue'

export const type = 'document-extractor'
export const label = '文档提取'
export const icon: Component = Document
export const defaultData = () => ({
  title: '文档提取',
  type: 'document-extractor',
  extract_mode: 'text',
  preview_mode: 'auto'
})

const OUTPUT_VARS = [{ name: 'result', type: 'Any' }]
export function outputVariables(): { name: string; type: string }[] {
  return OUTPUT_VARS
}
