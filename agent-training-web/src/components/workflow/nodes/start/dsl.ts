import { normalizeStartNodeDataForDify } from './startVariables'

export function normalizeDifyData(data: Record<string, any>): Record<string, any> {
  return normalizeStartNodeDataForDify(data)
}
