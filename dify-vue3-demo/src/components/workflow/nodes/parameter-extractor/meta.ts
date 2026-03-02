import type { Component } from 'vue'
import { Document } from '@element-plus/icons-vue'
import { getDefaultLlmModel } from '@/config/defaultModel'

export const type = 'parameter-extractor'
export const label = '参数提取'
export const icon: Component = Document
export const defaultData = () => ({
  title: '参数提取',
  type: 'parameter-extractor',
  model: getDefaultLlmModel(),
  query: [],
  parameters: [],
  instruction: '',
  reasoning_mode: 'function_call'
})

const OUTPUT_VARS = [{ name: 'result', type: 'Object' }]

/** 与 Dify 一致：参数提取器可暴露 result，以及 parameters[].name 作为独立输出（供迭代器 selector 等使用） */
export function outputVariables(nodeData?: Record<string, any>): { name: string; type: string }[] {
  const params = nodeData?.parameters
  if (Array.isArray(params) && params.length > 0) {
    return [
      ...params.map((p: { name?: string; type?: string }) => ({
        name: String(p?.name ?? ''),
        type: String(p?.type ?? 'String').replace(/^string$/i, 'String').replace(/^number$/i, 'Number').replace(/^object$/i, 'Object').replace(/^boolean$/i, 'Boolean') || 'String'
      })).filter((v: { name: string }) => v.name),
      { name: 'result', type: 'Object' }
    ]
  }
  return OUTPUT_VARS
}
