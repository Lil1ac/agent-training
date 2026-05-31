import type { Component } from 'vue'
import { List } from '@element-plus/icons-vue'

export const type = 'list-operator'
export const label = '列表操作'
export const icon: Component = List
export const defaultData = () => ({
  title: '列表操作',
  type: 'list-operator',
  variable: [],
  filter_by: { enabled: false, conditions: [] },
  extract_by: { enabled: false, serial: '1' },
  order_by: { enabled: false, key: '', value: 'asc' },
  limit: { enabled: false, size: 10 }
})

export function outputVariables(data?: Record<string, any>): { name: string; type: string }[] {
  return [
    { name: 'result', type: data?.var_type || 'Array' },
    { name: 'first_record', type: data?.item_var_type || 'Any' },
    { name: 'last_record', type: data?.item_var_type || 'Any' }
  ]
}
