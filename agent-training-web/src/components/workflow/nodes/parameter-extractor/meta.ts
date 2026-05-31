import type { Component } from 'vue'
import { Tickets } from '@element-plus/icons-vue'
import { getDefaultLlmModel } from '@/config/defaultModel'
import { toDisplayValueType } from '../shared/valueTypes'

export const type = 'parameter-extractor'
export const label = '参数提取'
export const icon: Component = Tickets
export const defaultData = () => ({
  title: '参数提取',
  type: 'parameter-extractor',
  model: getDefaultLlmModel(),
  query: [],
  parameters: [],
  instruction: '',
  reasoning_mode: 'prompt'
})

/** Dify DSL 小写类型（如 array[string]）转为界面显示的 PascalCase（如 Array[String]） */
export function normalizeParamType(t: string): string {
  return toDisplayValueType(t)
}

const PARAMETER_EXTRACTOR_COMMON_OUTPUTS = [
  { name: '__is_success', type: 'Number' },
  { name: '__reason', type: 'String' },
  { name: '__usage', type: 'Object' }
]

/** 与 Dify 一致：参数提取器暴露 parameters[].name 以及公共执行状态输出。 */
export function outputVariables(nodeData?: Record<string, any>): { name: string; type: string }[] {
  const params = nodeData?.parameters
  if (Array.isArray(params) && params.length > 0) {
    return [
      ...params.map((p: { name?: string; type?: string }) => ({
        name: String(p?.name ?? ''),
        type: normalizeParamType(p?.type ?? 'String')
      })).filter((v: { name: string }) => v.name),
      ...PARAMETER_EXTRACTOR_COMMON_OUTPUTS
    ]
  }
  return PARAMETER_EXTRACTOR_COMMON_OUTPUTS
}
