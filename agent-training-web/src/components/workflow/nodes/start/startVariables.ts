export type StartVariableType =
  | 'text-input'
  | 'paragraph'
  | 'select'
  | 'number'
  | 'checkbox'
  | 'file'
  | 'file-list'
  | 'json_object'

export interface StartVariable {
  variable: string
  label: string
  type: StartVariableType
  required: boolean
  default: any
  hint: string
  description: string
  placeholder: string
  max_length: number
  options: string[]
  unit: string
  json_schema: string
  allowed_file_types: string[]
  allowed_file_extensions: string[]
  allowed_file_upload_methods: string[]
  hide: boolean
}

export type DifyStartVariable = Partial<Pick<StartVariable,
  | 'default'
  | 'max_length'
  | 'options'
  | 'allowed_file_types'
  | 'allowed_file_extensions'
  | 'allowed_file_upload_methods'
  | 'json_schema'
  | 'hide'
>> & {
  variable: string
  label: string
  description: string
  type: StartVariableType
  required: boolean
}

export const START_VARIABLE_TYPE_VALUES: StartVariableType[] = [
  'text-input',
  'paragraph',
  'select',
  'number',
  'checkbox',
  'file',
  'file-list',
  'json_object'
]

export const DEFAULT_FILE_UPLOAD_METHODS = ['local_file', 'remote_url']

const START_VARIABLE_TYPES = new Set<StartVariableType>(START_VARIABLE_TYPE_VALUES)

export function normalizeStartVariableType(raw: unknown): StartVariableType {
  const type = String(raw ?? 'text-input').toLowerCase()
  if (type === 'file[]' || type === 'files') return 'file-list'
  if (type === 'json' || type === 'object') return 'json_object'
  return START_VARIABLE_TYPES.has(type as StartVariableType) ? (type as StartVariableType) : 'text-input'
}

export function isStartTextLike(type: string): boolean {
  return type === 'text-input' || type === 'paragraph'
}

export function isStartFileLike(type: string): boolean {
  return type === 'file' || type === 'file-list'
}

export function normalizeStringList(raw: unknown): string[] {
  if (!Array.isArray(raw)) return []
  return raw.map((item) => String(item ?? '').trim()).filter(Boolean)
}

export function normalizeFileExtensions(raw: unknown): string[] {
  return normalizeStringList(raw).map((item) => item.startsWith('.') ? item : `.${item}`)
}

export function normalizeStartOptions(raw: unknown): string[] {
  const seen = new Set<string>()
  const options: string[] = []
  if (!Array.isArray(raw)) return options
  for (const item of raw) {
    const value = typeof item === 'object' && item != null
      ? String((item as any).label ?? (item as any).value ?? '').trim()
      : String(item ?? '').trim()
    if (!value || seen.has(value)) continue
    seen.add(value)
    options.push(value)
  }
  return options
}

export function defaultStartVariableValue(type: StartVariableType): any {
  if (type === 'checkbox') return false
  if (type === 'number' || type === 'select' || type === 'file' || type === 'file-list') return undefined
  return ''
}

export function normalizeStartVariable(raw: any): StartVariable {
  const type = normalizeStartVariableType(raw?.type)
  const variable = String(raw?.variable ?? raw?.label ?? '').trim()
  const label = String(raw?.label ?? variable).trim()
  const base: StartVariable = {
    variable,
    label: label || variable,
    type,
    required: raw?.required !== false,
    default: raw?.default ?? defaultStartVariableValue(type),
    hint: String(raw?.hint ?? raw?.description ?? ''),
    description: String(raw?.description ?? raw?.hint ?? ''),
    placeholder: String(raw?.placeholder ?? ''),
    max_length: Number(raw?.max_length ?? (type === 'file-list' ? 5 : type === 'text-input' ? 256 : 4096)),
    options: type === 'select' ? normalizeStartOptions(raw?.options) : [],
    unit: String(raw?.unit ?? ''),
    json_schema: String(raw?.json_schema ?? ''),
    allowed_file_types: [],
    allowed_file_extensions: [],
    allowed_file_upload_methods: [],
    hide: raw?.hide === true
  }
  if (isStartTextLike(type)) base.max_length = Number(raw?.max_length ?? (type === 'text-input' ? 256 : 4096))
  if (isStartFileLike(type)) {
    base.max_length = type === 'file-list' ? Number(raw?.max_length ?? 5) : 1
    base.allowed_file_types = normalizeStringList(raw?.allowed_file_types)
    if (base.allowed_file_types.length === 0) base.allowed_file_types = ['document']
    base.allowed_file_extensions = normalizeFileExtensions(raw?.allowed_file_extensions)
    base.allowed_file_upload_methods = normalizeStringList(raw?.allowed_file_upload_methods)
    if (base.allowed_file_upload_methods.length === 0) base.allowed_file_upload_methods = [...DEFAULT_FILE_UPLOAD_METHODS]
    base.default = raw?.default
  }
  return base
}

export function toDifyStartVariable(raw: any): StartVariable {
  const normalized = normalizeStartVariable(raw)
  const variable = normalized.variable.trim()
  const label = normalized.label.trim() || variable
  const payload: StartVariable = {
    variable,
    label,
    type: normalized.type,
    required: normalized.required,
    default: normalized.default ?? defaultStartVariableValue(normalized.type),
    hint: normalized.hint ?? '',
    description: normalized.description || normalized.hint || '',
    placeholder: normalized.placeholder ?? '',
    max_length: normalized.max_length ?? 0,
    options: [],
    unit: normalized.unit ?? '',
    json_schema: normalized.json_schema ?? '',
    allowed_file_types: [],
    allowed_file_extensions: [],
    allowed_file_upload_methods: [],
    hide: normalized.hide === true
  }

  if (isStartTextLike(normalized.type)) {
    payload.max_length = normalized.max_length ?? (normalized.type === 'text-input' ? 256 : 4096)
  }
  if (normalized.type === 'select') {
    payload.options = normalizeStartOptions(normalized.options)
    if (payload.default && !payload.options.includes(String(payload.default))) payload.default = undefined
  }
  if (normalized.type === 'number') payload.unit = normalized.unit ?? ''
  if (normalized.type === 'checkbox') payload.default = Boolean(normalized.default)
  if (normalized.type === 'json_object') payload.json_schema = normalized.json_schema ?? ''
  if (isStartFileLike(normalized.type)) {
    payload.max_length = normalized.type === 'file-list' ? (normalized.max_length ?? 5) : 1
    payload.allowed_file_types = normalized.allowed_file_types?.length ? normalized.allowed_file_types : ['document']
    payload.allowed_file_extensions = normalizeFileExtensions(normalized.allowed_file_extensions)
    payload.allowed_file_upload_methods = normalized.allowed_file_upload_methods?.length
      ? normalized.allowed_file_upload_methods
      : [...DEFAULT_FILE_UPLOAD_METHODS]
  }
  return payload
}

export function normalizeStartNodeDataForDify(data: any) {
  if (!data || data.type !== 'start') return data
  const normalized = { ...data }
  const variables = Array.isArray(normalized.variables) ? normalized.variables : []
  normalized.variables = variables
    .map((raw: any) => {
      const variable = toDifyStartVariable(raw)
      const payload: Record<string, any> = {
        variable: variable.variable,
        label: variable.label,
        description: variable.description || variable.hint || '',
        type: variable.type,
        required: variable.required
      } satisfies DifyStartVariable
      if (!payload.variable) return null

      if (variable.default !== undefined && !isStartFileLike(variable.type)) {
        payload.default = variable.default
      }
      if (variable.hide === true) payload.hide = true
      if (isStartTextLike(variable.type)) {
        payload.max_length = variable.max_length
      }
      if (payload.type === 'json_object') {
        const jsonSchema = String(variable.json_schema ?? '').trim()
        if (jsonSchema) {
          try {
            JSON.parse(jsonSchema)
            payload.json_schema = jsonSchema
          } catch {
            payload.json_schema = ''
          }
        } else {
          payload.json_schema = ''
        }
      }

      if (payload.type === 'select') {
        payload.options = normalizeStartOptions(variable.options)
        if (payload.default && !payload.options.includes(String(payload.default))) delete payload.default
      }
      if (isStartFileLike(payload.type)) {
        payload.max_length = variable.max_length
        payload.allowed_file_types = variable.allowed_file_types?.length ? variable.allowed_file_types : ['document']
        payload.allowed_file_extensions = normalizeFileExtensions(variable.allowed_file_extensions)
        payload.allowed_file_upload_methods = variable.allowed_file_upload_methods?.length
          ? variable.allowed_file_upload_methods
          : [...DEFAULT_FILE_UPLOAD_METHODS]
      }
      if (payload.type === 'checkbox') payload.default = Boolean(variable.default)
      if (payload.type === 'number' && variable.default !== undefined && variable.default !== '') {
        payload.default = Number(variable.default)
      }
      return payload
    })
    .filter(Boolean)
  return normalized
}
