import type { Component } from 'vue'
import { Setting } from '@element-plus/icons-vue'

export const type = 'tool'
export const label = '工具'
export const icon: Component = Setting
export const defaultData = () => ({
  title: '工具',
  type: 'tool',
  provider_id: '',
  provider_type: 'api',
  provider_name: '',
  tool_name: '',
  tool_label: '',
  tool_configurations: {},
  tool_parameters: {},
  tool_node_version: '2',
  credential_id: null
})

const OUTPUT_VARS = [{ name: 'text', type: 'String' }]
export function outputVariables(): { name: string; type: string }[] {
  return OUTPUT_VARS
}
