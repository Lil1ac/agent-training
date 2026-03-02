import { useTaskStore } from '@/stores/taskStore'

export const generateDiff = () => {
  const taskStore = useTaskStore()
  const changes = taskStore.changedData
  const originalNodes = taskStore.originalGraph?.nodes || []
  const addedNodes = taskStore.addedNodes || []
  const deletedNodes = taskStore.deletedNodes || []
  const currentEdges = taskStore.currentEdges || []

  let plainEdges: any[] = []
  try {
    plainEdges = JSON.parse(JSON.stringify(currentEdges))
  } catch (e) {
    console.error('[workflowSerializer] Failed to serialize edges:', e)
    plainEdges = []
  }

  const resultNodes: any[] = []

  /** Only remove UI-only fields so Dify-required node data is preserved. */
  const cleanData = (data: any, keepLoopId = false) => {
    const cleaned = { ...data }
    delete cleaned.selected
    delete cleaned.dragging
    delete cleaned.resizing
    delete cleaned.handleBounds
    delete cleaned.hovered
    if (cleaned.originalType) {
      cleaned.type = cleaned.originalType
      delete cleaned.originalType
    }
    if (!cleaned.title && cleaned.label) {
      cleaned.title = cleaned.label
    }
    delete cleaned.label
    if (!keepLoopId) delete cleaned.loop_id
    const isLlm = (cleaned.type || '').toString().toLowerCase() === 'llm'
    if (isLlm && cleaned.memory != null && !cleaned.memory?.window?.enabled) {
      delete cleaned.memory
    }
    return cleaned
  }

  const ensurePositionAbsolute = (payload: any) => {
    if (!payload.positionAbsolute && payload.position) {
      payload.positionAbsolute = { ...payload.position }
    }
  }

  for (const node of originalNodes) {
    if (deletedNodes.includes(node.id)) continue
    let nodePayload = JSON.parse(JSON.stringify(node))
    if (changes[node.id]) {
      const changedFields = changes[node.id]
      for (const [path, value] of Object.entries(changedFields)) {
        if (path.startsWith('data.')) {
          const key = path.substring(5)
          deepSet(nodePayload.data, key, value)
        } else {
          deepSet(nodePayload, path, value)
        }
      }
    }
    nodePayload.data = cleanData(nodePayload.data, true)
    nodePayload.type = 'custom'
    ensurePositionAbsolute(nodePayload)
    if (nodePayload.width == null && (nodePayload.data?.type === 'loop' || nodePayload.data?.originalType === 'loop')) {
      nodePayload.width = 800
      nodePayload.height = 400
    }
    resultNodes.push(nodePayload)
  }

  for (const node of addedNodes) {
    const nodePayload: any = {
      id: node.id,
      type: 'custom',
      position: { ...(node.position || { x: 0, y: 0 }) },
      data: JSON.parse(JSON.stringify(node.data)),
      width: node.width ?? (node.data?.type === 'loop' || node.data?.originalType === 'loop' ? 800 : 244),
      height: node.height ?? (node.data?.type === 'loop' || node.data?.originalType === 'loop' ? 400 : 97),
      positionAbsolute: node.positionAbsolute ?? node.position,
      targetPosition: node.targetPosition ?? 'left',
      sourcePosition: node.sourcePosition ?? 'right'
    }
    if (changes[node.id]) {
      const changedFields = changes[node.id]
      for (const [path, value] of Object.entries(changedFields)) {
        if (path.startsWith('data.')) {
          const key = path.substring(5)
          deepSet(nodePayload.data, key, value)
        } else {
          deepSet(nodePayload, path, value)
        }
      }
    }
    nodePayload.data = cleanData(nodePayload.data, true)
    ensurePositionAbsolute(nodePayload)
    resultNodes.push(nodePayload)
  }

  // 扁平画布逻辑：仅对带 data.loop_id 的节点写回 parentId 与相对位置（来自 Dify 的已有 parentId 的节点不动）
  const loopIdToPosition = new Map<string, { x: number; y: number }>()
  for (const n of resultNodes) {
    const t = n.data?.type || n.data?.originalType || 'custom'
    if (t === 'loop') {
      const pos = n.positionAbsolute ?? n.position ?? { x: 0, y: 0 }
      loopIdToPosition.set(String(n.id), pos)
    }
  }
  for (const n of resultNodes) {
    const loopId = n.data?.loop_id
    if (loopId && loopIdToPosition.has(String(loopId))) {
      const loopPos = loopIdToPosition.get(String(loopId))!
      n.parentId = loopId
      n.position = {
        x: (n.position?.x ?? 0) - loopPos.x,
        y: (n.position?.y ?? 0) - loopPos.y
      }
      if (n.positionAbsolute) n.positionAbsolute = { ...n.position }
    }
    n.data = cleanData(n.data, false)
  }

  const nodeTypeById = new Map<string, string>()
  const nodeParentById = new Map<string, string>()
  for (const n of resultNodes) {
    const t = n.data?.type || n.data?.originalType || 'custom'
    nodeTypeById.set(String(n.id), t)
    if (n.parentId) nodeParentById.set(String(n.id), n.parentId)
  }

  const getLoopIdForNode = (nodeId: string): string | null => {
    const parentId = nodeParentById.get(String(nodeId))
    if (!parentId) return null
    const parentType = nodeTypeById.get(parentId)
    if (parentType === 'loop') return parentId
    return getLoopIdForNode(parentId)
  }

  return {
    nodes: resultNodes,
    edges: plainEdges.map((edge) => {
      const sourceHandle = edge.sourceHandle || 'source'
      const targetHandle = edge.targetHandle || 'target'
      const id = edge.id != null && String(edge.id).trim() !== '' ? edge.id : `${edge.source}-${sourceHandle}-${edge.target}-${targetHandle}`
      const sourceType = nodeTypeById.get(String(edge.source)) ?? edge.data?.sourceType ?? 'custom'
      const targetType = nodeTypeById.get(String(edge.target)) ?? edge.data?.targetType ?? 'custom'
      const sourceLoopId = getLoopIdForNode(String(edge.source))
      const targetLoopId = getLoopIdForNode(String(edge.target))
      const loopId = sourceLoopId && sourceLoopId === targetLoopId ? sourceLoopId : null
      return {
        id,
        source: edge.source,
        target: edge.target,
        sourceHandle,
        targetHandle,
        type: 'custom',
        data: {
          sourceType,
          targetType,
          isInIteration: edge.data?.isInIteration ?? false,
          isInLoop: loopId != null || (edge.data?.isInLoop ?? false),
          ...(loopId ? { loop_id: loopId } : {})
        },
        zIndex: edge.zIndex || 0
      }
    })
  }
}

function deepSet(obj: any, path: string, value: any) {
  const keys = path.split('.')
  let current = obj
  for (let i = 0; i < keys.length - 1; i++) {
    const key = keys[i]
    if (current[key] === undefined) current[key] = {}
    current = current[key]
  }
  current[keys[keys.length - 1]] = value
}
