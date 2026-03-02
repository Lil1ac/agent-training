import type { Component } from 'vue'
import { User } from '@element-plus/icons-vue'

export const type = 'start'
export const label = '开始'
export const icon: Component = User
/** 聊天工作流 Start 节点内置变量，引用为 {{#sys.query#}}、{{#sys.files#}}（不可删） */
export const CHAT_START_BUILTIN_VARS = ['query', 'files'] as const

export const defaultData = () => ({
  type: 'start',
  title: '用户输入',
  variables: [
    {
      variable: 'text',
      label: 'text',
      type: 'text-input',
      max_length: 4096,
      required: true,
      options: [],
      placeholder: '',
      default: '',
      hint: ''
    }
  ]
})

/** 供 getOutputVariables 传入的选项（仅 Start 节点使用） */
export interface StartOutputOptions {
  difyAppMode?: string
}

/** 输出变量（仅供参考）：仅根据节点实际的 variables 返回。
 *  聊天工作流下 query、files 已归入系统变量（sys），此处不再作为 Start 输出展示，插入变量里只在「系统变量」中出现。 */
export function outputVariables(
  data: Record<string, any>,
  _options?: StartOutputOptions
): { name: string; type: string }[] {
  const fromVars = (data?.variables && Array.isArray(data.variables))
    ? data.variables
        .map((v: any) => ({ name: (v.variable || v.label || '—').trim() || '—', type: (v.type === 'file' || v.type === 'file-list' || v.type === 'file[]') ? 'Array[File]' : 'String' }))
        .filter((x: { name: string }) => x.name !== '')
    : []
  const chatOnly = new Set(['query', 'files'])
  const filtered = fromVars.filter((x: { name: string }) => !chatOnly.has(x.name))
  const seen = new Set<string>()
  return filtered.filter((x: { name: string }) => !seen.has(x.name) && (seen.add(x.name), true))
}
