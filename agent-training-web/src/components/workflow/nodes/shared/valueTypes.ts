export const DIFY_VALUE_TYPE_OPTIONS = [
  'string',
  'number',
  'boolean',
  'object',
  'array[string]',
  'array[number]',
  'array[object]',
  'array[boolean]',
  'array[file]'
] as const

const DISPLAY_TO_DIFY: Record<string, string> = {
  String: 'string',
  Number: 'number',
  Boolean: 'boolean',
  Object: 'object',
  'Array[String]': 'array[string]',
  'Array[Number]': 'array[number]',
  'Array[Object]': 'array[object]',
  'Array[Boolean]': 'array[boolean]',
  'Array[File]': 'array[file]'
}

const DIFY_TO_DISPLAY: Record<string, string> = {
  string: 'String',
  number: 'Number',
  boolean: 'Boolean',
  object: 'Object',
  'array[string]': 'Array[String]',
  'array[number]': 'Array[Number]',
  'array[object]': 'Array[Object]',
  'array[boolean]': 'Array[Boolean]',
  'array[file]': 'Array[File]'
}

export function toDifyValueType(raw: unknown, fallback = 'string'): string {
  if (raw == null || !String(raw).trim()) return fallback
  const key = String(raw).trim()
  if (DISPLAY_TO_DIFY[key]) return DISPLAY_TO_DIFY[key]
  const normalized = key.toLowerCase().replace(/\s/g, '')
  if (normalized.includes('array') && normalized.includes('file')) return 'array[file]'
  if (DIFY_VALUE_TYPE_OPTIONS.includes(normalized as any)) return normalized
  if (normalized.startsWith('array')) return 'array[string]'
  return DIFY_VALUE_TYPE_OPTIONS.includes(normalized as any) ? normalized : fallback
}

export function toDisplayValueType(raw: unknown, fallback = 'String'): string {
  if (raw == null || !String(raw).trim()) return fallback
  const key = String(raw).trim()
  if (DISPLAY_TO_DIFY[key]) return key
  const normalized = key.toLowerCase().replace(/\s/g, '')
  return DIFY_TO_DISPLAY[normalized] ?? fallback
}

export function isArrayValueType(raw: unknown): boolean {
  return toDifyValueType(raw).startsWith('array[')
}
