export function deepGet(obj: any, path: string): unknown {
  if (!obj || !path) return undefined
  return path.split('.').reduce((value, name) => value?.[name], obj)
}
