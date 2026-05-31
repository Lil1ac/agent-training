import * as meta from './meta'
import Config from './Config.vue'
import { defineNode, ensureArrayField, ensureObjectField } from '../shared/defineNode'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    const variable = Array.isArray(data.variable) ? data.variable.filter(Boolean).join('.') : ''
    const actions = [
      data.filter_by?.enabled ? '过滤' : '',
      data.extract_by?.enabled ? `提取第 ${data.extract_by.serial || 1} 段` : '',
      data.order_by?.enabled ? `排序 ${data.order_by.value || 'asc'}` : '',
      data.limit?.enabled ? `限制 ${data.limit.size ?? 10}` : ''
    ].filter(Boolean)
    return [
      variable ? `列表: ${variable}` : '未选择列表变量',
      actions.length ? actions.join(' · ') : '输出 result / first_record / last_record'
    ]
  },
  normalizeFormData(data) {
    // 兼容旧版本地字段 list/operation/index，统一升级为 Dify 的列表操作 DSL。
    if (!Array.isArray(data.variable) || data.variable.length === 0) {
      const oldList = Array.isArray(data.list) ? data.list : data.list_variable_selector
      data.variable = Array.isArray(oldList) ? oldList.filter(Boolean) : []
    }
    ensureArrayField(data, 'variable')
    ensureObjectField(data, 'filter_by', { enabled: false, conditions: [] })
    ensureObjectField(data, 'extract_by', { enabled: false, serial: '1' })
    ensureObjectField(data, 'order_by', { enabled: false, key: '', value: 'asc' })
    ensureObjectField(data, 'limit', { enabled: false, size: 10 })
    if (!Array.isArray(data.filter_by.conditions)) data.filter_by.conditions = []
    if (!data.order_by.value) data.order_by.value = 'asc'
    if (data.limit.size == null) data.limit.size = 10
    return data
  },
  sidebar: { category: 'data', draggable: true }
})

