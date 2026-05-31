import type { Component } from 'vue'
import { Document } from '@element-plus/icons-vue'

export const type = 'document-extractor'
export const label = '文档提取器'
export const icon: Component = Document
export const defaultData = () => ({
  title: '文档提取器',
  type: 'document-extractor',
  variable_selector: ['', ''] as [string, string],
  is_array_file: false
})

/** 与 Dify 一致：文档提取器输出 text；文件列表输入时为字符串数组。 */
export function outputVariables(data?: Record<string, any>): { name: string; type: string }[] {
  return [{ name: 'text', type: data?.is_array_file ? 'Array[String]' : 'String' }]
}
