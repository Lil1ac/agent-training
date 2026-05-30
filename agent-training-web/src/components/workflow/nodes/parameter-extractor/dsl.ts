import { toDifyValueType } from '../shared/valueTypes'

const PARAMETER_TYPES = new Set([
  'string',
  'number',
  'boolean',
  'array[string]',
  'array[number]',
  'array[object]',
  'array[boolean]'
])

function normalizeParameter(raw: any): Record<string, any> {
  const type = toDifyValueType(raw?.type)
  const parameter: Record<string, any> = {
    name: String(raw?.name ?? '').trim(),
    type: PARAMETER_TYPES.has(type) ? type : 'string',
    description: String(raw?.description ?? ''),
    required: Boolean(raw?.required)
  }
  if (Array.isArray(raw?.options) && raw.options.length > 0) {
    parameter.options = raw.options.map((item: any) => String(item ?? '').trim()).filter(Boolean)
  }
  return parameter
}

export function normalizeDifyData(data: Record<string, any>): Record<string, any> {
  const normalized = { ...data }
  normalized.query = Array.isArray(normalized.query) ? normalized.query : []
  normalized.vision = normalized.vision && typeof normalized.vision === 'object'
    ? normalized.vision
    : { enabled: false }
  normalized.parameters = Array.isArray(normalized.parameters)
    ? normalized.parameters.map(normalizeParameter).filter((item: any) => item.name)
    : []
  normalized.reasoning_mode = normalized.reasoning_mode || 'function_call'
  if (normalized.instruction == null) normalized.instruction = ''
  return normalized
}
