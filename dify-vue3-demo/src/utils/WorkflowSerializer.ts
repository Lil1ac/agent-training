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
    // 使用 JSON 序列化深层解包 Proxy，确保获取纯净数据
    plainEdges = JSON.parse(JSON.stringify(currentEdges))
  } catch (e) {
    console.error('[WorkflowSerializer] Failed to serialize edges:', e)
    plainEdges = []
  }

  const resultNodes: any[] = []

  // 数据清理辅助函数：剥离 VueFlow UI 状态，保留 Dify 业务数据
  const cleanData = (data: any) => {
    const cleaned = { ...data }
    
    // 移除 VueFlow 临时 UI 状态字段
    delete cleaned.selected
    delete cleaned.dragging
    delete cleaned.resizing
    delete cleaned.handleBounds
    delete cleaned.hovered
    
    // 确保 type 字段正确映射 (originalType -> type)
    if (cleaned.originalType) {
        cleaned.type = cleaned.originalType
        delete cleaned.originalType
    }
    
    // 确保 title 存在 (优先使用 title，否则使用 label)
    if (!cleaned.title && cleaned.label) {
        cleaned.title = cleaned.label
    }
    // 移除 label (Dify 使用 title)
    delete cleaned.label
    
    return cleaned
  }

  // 1. 处理原始节点 (应用修改或保留原样)
  for (const node of originalNodes) {
    // 如果节点已被删除，则跳过
    if (deletedNodes.includes(node.id)) {
      continue
    }

    // 克隆节点以避免修改原始数据
    let nodePayload = JSON.parse(JSON.stringify(node))
    
    // 应用修改 (Apply Changes)
    if (changes[node.id]) {
      const changedFields = changes[node.id]
      for (const [path, value] of Object.entries(changedFields)) {
         if (path.startsWith('data.')) {
           const key = path.substring(5) // 移除 "data."
           deepSet(nodePayload.data, key, value)
         } else {
           deepSet(nodePayload, path, value)
         }
      }
    }
    
    // 清理数据
    nodePayload.data = cleanData(nodePayload.data)
    
    // 强制根节点 type 为 custom (VueFlow/Dify 约定)
    nodePayload.type = 'custom'
    
    // 确保坐标存在
    if (!nodePayload.positionAbsolute && nodePayload.position) {
        nodePayload.positionAbsolute = { ...nodePayload.position }
    }

    resultNodes.push(nodePayload)
  }

  // 2. 处理新增节点
  for (const node of addedNodes) {
    // 转换 VueFlow 节点结构回 Dify DSL 结构
    const nodePayload = {
      id: node.id,
      type: 'custom',
      position: node.position,
      data: JSON.parse(JSON.stringify(node.data)),
      // 保留坐标和尺寸
      width: node.width || 244,
      height: node.height || 97,
      positionAbsolute: node.positionAbsolute || node.position,
      targetPosition: node.targetPosition || 'left',
      sourcePosition: node.sourcePosition || 'right'
    }

    // 应用修改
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
    
    // 清理数据
    nodePayload.data = cleanData(nodePayload.data)

    resultNodes.push(nodePayload)
  }

  return {
    nodes: resultNodes,
    edges: plainEdges.map(edge => ({
      id: edge.id,
      source: edge.source,
      target: edge.target,
      // 强制规范化 Handle
      sourceHandle: edge.sourceHandle || 'source',
      targetHandle: edge.targetHandle || 'target',
      type: 'custom', // 强制使用 custom 类型以匹配 Dify 协议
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
