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
  reasoning_mode: 'prompt'
})

const OUTPUT_VARS = [{ name: 'result', type: 'Object' }]

const TYPE_NORMALIZE: Record<string, string> = {
  string: 'String',
  number: 'Number',
  boolean: 'Boolean',
  object: 'Object',
  'array[string]': 'Array[String]',
  'array[number]': 'Array[Number]',
  'array[object]': 'Array[Object]',
  'array[boolean]': 'Array[Boolean]'
}

/** Dify DSL 小写类型（如 array[string]）转为界面显示的 PascalCase（如 Array[String]） */
export function normalizeParamType(t: string): string {
  const key = String(t ?? 'String').trim()
  const lower = key.toLowerCase()
  if (TYPE_NORMALIZE[lower]) return TYPE_NORMALIZE[lower]
  if (key.startsWith('Array[') && key.endsWith(']')) return key
  return (TYPE_NORMALIZE[key] ?? key) || 'String'
}

/** 与 Dify 一致：参数提取器可暴露 result，以及 parameters[].name 作为独立输出（供迭代器 selector 等使用） */
export function outputVariables(nodeData?: Record<string, any>): { name: string; type: string }[] {
  const params = nodeData?.parameters
  if (Array.isArray(params) && params.length > 0) {
    return [
      ...params.map((p: { name?: string; type?: string }) => ({
        name: String(p?.name ?? ''),
        type: normalizeParamType(p?.type ?? 'String')
      })).filter((v: { name: string }) => v.name),
      { name: 'result', type: 'Object' }
    ]
  }
  return OUTPUT_VARS
}
