import type { Component } from 'vue'
import { User } from '@element-plus/icons-vue'

export const type = 'start'
export const label = '开始'
export const icon: Component = User

export const CHAT_START_BUILTIN_VARS = ['query', 'files'] as const

export type StartVariableType =
  | 'text-input'
  | 'paragraph'
  | 'select'
  | 'number'
  | 'checkbox'
  | 'file'
  | 'file-list'
  | 'json_object'

export const defaultData = () => ({
  type: 'start',
  title: '用户输入',
  desc: '',
  variables: [
    {
      variable: 'text',
      label: 'text',
      type: 'text-input',
      max_length: 256,
      required: true,
      options: [],
      placeholder: '',
      default: '',
      hint: ''
    }
  ]
})

export interface StartOutputOptions {
  difyAppMode?: string
}

function isChatAppMode(appMode: string | undefined): boolean {
  return appMode === 'advanced-chat'
}

function outputTypeForStartVariable(type: string | undefined): string {
  const t = String(type ?? 'text-input').toLowerCase()
  if (t === 'number') return 'Number'
  if (t === 'checkbox') return 'Boolean'
  if (t === 'file') return 'File'
  if (t === 'file-list' || t === 'file[]' || t === 'files') return 'Array[File]'
  if (t === 'json_object' || t === 'json' || t === 'object') return 'Object'
  return 'String'
}

export function outputVariables(
  data: Record<string, any>,
  options?: StartOutputOptions
): { name: string; type: string }[] {
  const fromVars = Array.isArray(data?.variables)
    ? data.variables
        .map((v: any) => ({
          name: String(v?.variable ?? v?.label ?? '').trim(),
          type: outputTypeForStartVariable(v?.type)
        }))
        .filter((x: { name: string }) => x.name !== '')
    : []

  const filtered = isChatAppMode(options?.difyAppMode)
    ? fromVars.filter((x: { name: string }) => !CHAT_START_BUILTIN_VARS.includes(x.name as any))
    : fromVars

  const seen = new Set<string>()
  return filtered.filter((x: { name: string }) => !seen.has(x.name) && (seen.add(x.name), true))
}
