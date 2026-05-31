import type { Component } from 'vue'
import { Connection } from '@element-plus/icons-vue'

export const type = 'http-request'
export const label = 'HTTP 请求'
export const icon: Component = Connection
export const defaultData = () => ({
  title: 'HTTP 请求',
  type: 'http-request',
  method: 'get',
  url: '',
  authorization: { type: 'no-auth', config: null },
  headers: '',
  params: '',
  body: { type: 'none', data: [] }
})

const OUTPUT_VARS = [
  { name: 'body', type: 'String' },
  { name: 'status_code', type: 'Number' },
  { name: 'headers', type: 'Object' },
  { name: 'files', type: 'Array[File]' }
]
export function outputVariables(): { name: string; type: string }[] {
  return OUTPUT_VARS
}
