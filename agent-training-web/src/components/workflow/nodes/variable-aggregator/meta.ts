import type { Component } from 'vue'
import { DataAnalysis } from '@element-plus/icons-vue'

export const type = 'variable-aggregator'
export const label = '变量聚合器'
export const icon: Component = DataAnalysis
export const defaultData = () => ({
  title: '变量聚合器',
  type: 'variable-aggregator',
  output_type: 'string',
  variables: [],
})
