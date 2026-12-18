/** 连线只规定先后。插入操作只改端点，不猜测也不改写下游的字段引用。 */
export interface PortConnection {
  source: string
  sourceHandle?: string | null
  target: string
  targetHandle?: string | null
}

export function splitConnection(edge: PortConnection, id: string): PortConnection[] {
  return [
    { source: edge.source, sourceHandle: edge.sourceHandle || 'source', target: id, targetHandle: 'target' },
    { source: id, sourceHandle: 'source', target: edge.target, targetHandle: edge.targetHandle || 'target' }
  ]
}

export function makesCycle(edges: PortConnection[], source: string, target: string) {
  const seen = new Set<string>()
  const pending = [target]
  while (pending.length) {
    const next = pending.pop()!
    if (next === source) return true
    if (seen.has(next)) continue
    seen.add(next)
    for (const edge of edges) if (edge.source === next) pending.push(edge.target)
  }
  return false
}

interface Box {
  id: string
  x: number
  y: number
  width: number
  height: number
  locked: boolean
}

export function insertionPosition(boxes: Box[], edge: PortConnection, width: number) {
  const source = boxes.find((box) => box.id === edge.source)
  const target = boxes.find((box) => box.id === edge.target)
  if (!source || !target) return
  const margin = 76
  const x = source.x + source.width + margin
  const y = (source.y + target.y) / 2
  const shift = Math.max(0, x + width + margin - target.x)
  const toMove = shift > 0 ? boxes.filter((box) => box.x >= target.x) : []
  const blocked = boxes.some(
    (box) =>
      box.id !== source.id &&
      !toMove.includes(box) &&
      box.x < x + width + 20 &&
      box.x + box.width + 20 > x &&
      box.y < y + 176 &&
      box.y + box.height + 20 > y
  )
  // 倒向连线和锁定布局不适合平移。新节点放在现有图下方，不改动容器内相对位置。
  if (blocked || target.x < x - margin || toMove.some((box) => box.locked)) {
    return {
      position: { x: (source.x + target.x) / 2, y: Math.max(...boxes.map((box) => box.y + box.height)) + margin },
      moves: []
    }
  }
  return {
    position: { x, y },
    moves: toMove.map((box) => ({ id: box.id, position: { x: box.x + shift, y: box.y } }))
  }
}
