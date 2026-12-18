// 与运行计划的 Kind.wire 一一对应。检索片段以对象数组传递。
export const VALUE_TYPES = [
  'string', 'number', 'boolean', 'array[string]', 'array[number]', 'array[object]', 'array[boolean]'
] as const

export function toValueType(type: string): string {
  return type.toLowerCase()
}
