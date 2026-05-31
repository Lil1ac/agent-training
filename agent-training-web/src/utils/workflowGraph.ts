/** Deep clone via JSON round-trip. Also strips Vue reactive proxies. */
export function deepClone<T>(value: T): T {
  return JSON.parse(JSON.stringify(value))
}

export function stableStringify(input: any): string {
  const seen = new WeakSet<object>()
  const normalize = (value: any): any => {
    if (value === null || typeof value !== 'object') return value
    if (seen.has(value)) return null
    seen.add(value)
    if (Array.isArray(value)) return value.map(normalize)
    const output: Record<string, any> = {}
    for (const key of Object.keys(value).sort()) {
      output[key] = normalize(value[key])
    }
    return output
  }
  return JSON.stringify(normalize(input))
}

export function setByPath(target: Record<string, any>, path: string, value: any) {
  const keys = path.split('.').filter(Boolean)
  if (keys.length === 0) return
  let current: any = target
  for (let i = 0; i < keys.length - 1; i++) {
    const key = keys[i]
    if (current[key] == null || typeof current[key] !== 'object') current[key] = {}
    current = current[key]
  }
  current[keys[keys.length - 1]] = value
}

export function applyChangedData(target: Record<string, any>, changedData: Record<string, any>, prefix = 'data.') {
  for (const [path, value] of Object.entries(changedData || {})) {
    if (prefix && !path.startsWith(prefix)) continue
    setByPath(target, prefix ? path.slice(prefix.length) : path, value)
  }
}

export function getActiveWorkflowNodes(
  originalNodes: any[] = [],
  addedNodes: any[] = [],
  deletedNodeIds: string[] = []
): any[] {
  const deleted = new Set((deletedNodeIds || []).map(String))
  return [...(originalNodes || []), ...(addedNodes || [])].filter((node: any) => node?.id != null && !deleted.has(String(node.id)))
}

export function getPredecessorNodeIds(currentId: string, edges: any[] = []): Set<string> {
  const predecessors = new Set<string>()
  let frontier = new Set<string>([String(currentId)])
  const visited = new Set<string>()
  const edgeList = edges || []
  while (frontier.size > 0) {
    const next = new Set<string>()
    frontier.forEach(id => {
      visited.add(id)
      edgeList.forEach((edge: any) => {
        const target = String(edge.target ?? '')
        const source = String(edge.source ?? '')
        if (target === id && source && !visited.has(source)) {
          predecessors.add(source)
          next.add(source)
        }
      })
    })
    frontier = next
  }
  return predecessors
}
