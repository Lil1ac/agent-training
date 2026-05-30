import { toDifyValueType } from '../shared/valueTypes'

export function normalizeDifyData(data: Record<string, any>): Record<string, any> {
  const normalized = { ...data }
  normalized.outputs = Array.isArray(normalized.outputs)
    ? normalized.outputs
        .map((output: any) => ({
          variable: String(output?.variable ?? output?.value_variable ?? '').trim(),
          value_selector: Array.isArray(output?.value_selector) ? output.value_selector : [],
          value_type: toDifyValueType(output?.value_type ?? output?.type ?? 'string')
        }))
        .filter((output: any) => output.variable && output.value_selector.length > 0)
    : []
  return normalized
}
