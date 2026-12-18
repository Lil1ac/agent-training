export type StartVariableType = 'text-input' | 'paragraph' | 'select' | 'number' | 'checkbox' | 'file'

export interface StartVariable {
  variable: string
  label: string
  type: StartVariableType
  required: boolean
  max_length: number
  options: string[]
  default?: string | boolean | number
}

export function isStartTextLike(type: string) {
  return type === 'text-input' || type === 'paragraph'
}

export function normalizeStartOptions(options: string[]) {
  return [...new Set(options.map(item => item.trim()).filter(Boolean))]
}

export function defaultStartVariableValue(type: StartVariableType) {
  if (type === 'checkbox') return false
  return isStartTextLike(type) ? '' : undefined
}

// 编辑之前复制选项，关闭弹窗不会改变已保存的输入声明。
export function normalizeStartVariable(field: Partial<StartVariable> & Pick<StartVariable, 'type' | 'variable'>): StartVariable {
  return {
    type: field.type, variable: field.variable.trim(), label: field.label?.trim() || field.variable,
    required: !!field.required, max_length: field.max_length ?? (field.type === 'paragraph' ? 4096 : 256),
    options: [...(field.options ?? [])], default: field.default ?? defaultStartVariableValue(field.type)
  }
}

// 每种控件只保留运行时能解释的字段。附件引用属于单次运行。
export function startField(field: StartVariable) {
  const { variable, label, type, required } = field
  return {
    variable, label, type, required,
    ...(isStartTextLike(type) ? { max_length: field.max_length } : {}),
    ...(type === 'select' ? { options: normalizeStartOptions(field.options) } : {}),
    ...(type !== 'file' && field.default !== undefined && field.default !== '' ? { default: field.default } : {})
  }
}
