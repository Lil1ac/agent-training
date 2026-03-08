import type { Component } from 'vue'
import { Document } from '@element-plus/icons-vue'

export const type = 'document-extractor'
export const label = '文档提取器'
export const icon: Component = Document
export const defaultData = () => ({
  title: '文档提取器',
  type: 'document-extractor',
  variable_selector: ['', ''] as [string, string],
  is_array_file: false,
  extract_mode: 'text',
  preview_mode: 'auto'
})

/** 与 Dify 一致：文档提取器输出 text（提取的文本）及 result */
const OUTPUT_VARS = [
  { name: 'text', type: 'String' },
  { name: 'result', type: 'Any' }
]
export function outputVariables(): { name: string; type: string }[] {
  return OUTPUT_VARS
}
