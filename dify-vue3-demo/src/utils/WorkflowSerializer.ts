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

  const cleanData = (data: any) => {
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
    return cleaned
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
    nodePayload.data = cleanData(nodePayload.data)
    nodePayload.type = 'custom'
    if (!nodePayload.positionAbsolute && nodePayload.position) {
      nodePayload.positionAbsolute = { ...nodePayload.position }
    }
    resultNodes.push(nodePayload)
  }

  for (const node of addedNodes) {
    const nodePayload = {
      id: node.id,
      type: 'custom',
      position: node.position,
      data: JSON.parse(JSON.stringify(node.data)),
      width: node.width || 244,
      height: node.height || 97,
      positionAbsolute: node.positionAbsolute || node.position,
      targetPosition: node.targetPosition || 'left',
      sourcePosition: node.sourcePosition || 'right'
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
    nodePayload.data = cleanData(nodePayload.data)
    resultNodes.push(nodePayload)
  }

  return {
    nodes: resultNodes,
    edges: plainEdges.map((edge) => ({
      id: edge.id,
      source: edge.source,
      target: edge.target,
      sourceHandle: edge.sourceHandle || 'source',
      targetHandle: edge.targetHandle || 'target',
      type: 'custom',
      data: edge.data || {
        sourceType: 'custom',
        targetType: 'custom',
        isInIteration: false,
        isInLoop: false
      },
      zIndex: edge.zIndex || 0
    }))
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
