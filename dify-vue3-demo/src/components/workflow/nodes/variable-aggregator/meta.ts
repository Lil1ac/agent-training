import type { Component } from 'vue'
import { Connection } from '@element-plus/icons-vue'

export const type = 'variable-aggregator'
export const label = '变量聚合器'
export const icon: Component = Connection
export const defaultData = () => ({
  title: '变量聚合器',
  type: 'variable-aggregator',
  output_type: 'string',
  variables: [],
  advanced_settings: { group_enabled: false, groups: [] }
})

const TYPE_LABEL_MAP: Record<string, string> = {
  string: 'String',
  number: 'Number',
  boolean: 'Boolean',
  object: 'Object',
  array: 'Array',
  'array[object]': 'Array[Object]',
  any: 'Any'
}

export function outputVariables(data: Record<string, any>): { name: string; type: string }[] {
  const t = data?.output_type || 'string'
  return [{ name: 'result', type: TYPE_LABEL_MAP[t] || 'Any' }]
}
