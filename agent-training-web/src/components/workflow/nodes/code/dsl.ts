import { toDifyValueType } from '../shared/valueTypes'

const CODE_OUTPUT_TYPES = new Set([
  'string',
  'number',
  'object',
  'boolean',
  'array[string]',
  'array[number]',
  'array[object]',
  'array[boolean]'
])

function normalizeOutput(raw: any): { type: string; children: any } {
  const type = toDifyValueType(raw?.type)
  return {
    type: CODE_OUTPUT_TYPES.has(type) ? type : 'string',
    children: raw?.children && typeof raw.children === 'object' ? raw.children : null
  }
}

export function normalizeDifyData(data: Record<string, any>): Record<string, any> {
  const normalized = { ...data }
  const outputs = normalized.outputs && typeof normalized.outputs === 'object' && !Array.isArray(normalized.outputs)
    ? normalized.outputs
    : {}
  normalized.outputs = Object.fromEntries(
    Object.entries(outputs)
      .filter(([name]) => String(name).trim())
      .map(([name, value]) => [name, normalizeOutput(value)])
  )
  normalized.variables = Array.isArray(normalized.variables) ? normalized.variables : []
  return normalized
}
