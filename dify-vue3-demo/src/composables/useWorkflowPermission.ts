import { useTaskStore } from '@/stores/taskStore'

export function useWorkflowPermission() {
  const taskStore = useTaskStore()

  const canEditField = (nodeId: string, path: string, nodeType?: string): boolean => {
    if (taskStore.stepPolicy) {
      const allowIds = taskStore.stepAllowEditNodeIds
      const byNode = taskStore.stepEditableFieldsByNodeId
      if (allowIds?.length && !allowIds.includes(nodeId)) return false
      const fields = byNode?.[nodeId]
      if (Array.isArray(fields) && fields.length) {
        const normalized = path.startsWith('data.') ? path.slice(5) : path
        return fields.some(p => {
          const normP = (p && String(p).startsWith('data.')) ? String(p).slice(5) : (p || '')
          return normalized === normP || normalized.startsWith(normP + '.')
        })
      }
      if (allowIds?.includes(nodeId)) return true
      return false
    }
    if (!taskStore.graphConfig) return true
    const config = taskStore.graphConfig
    const nodeConfig = config.nodes?.[nodeId]
    if (nodeConfig) {
      if (nodeConfig.editableFields == null) return true
      if (Array.isArray(nodeConfig.editableFields) && nodeConfig.editableFields.includes(path)) return true
      return false
    }
    if (nodeType && config.defaultRules?.[nodeType]) {
      const typeConfig = config.defaultRules[nodeType]
      if (typeConfig.editableFields == null) return true
      if (Array.isArray(typeConfig.editableFields) && typeConfig.editableFields.includes(path)) return true
      return false
    }
    return true
  }

  const canAddNode = (nodeType: string): boolean => {
    if (taskStore.stepPolicy) {
      const allowed = taskStore.stepAllowedAddNodeTypes
      if (allowed.length > 0) return allowed.includes(nodeType)
      return false
    }
    if (!taskStore.graphConfig) return true
    if (taskStore.allowedNodes.length > 0 && !taskStore.allowedNodes.includes(nodeType)) return false
    return taskStore.graphConfig.global?.allowAddNode !== false
  }

  const canDeleteNode = (nodeId: string): boolean => {
    if (taskStore.stepPolicy) {
      if (!taskStore.stepPolicy.allowDeleteNode) return false
      // 标准模式：只允许删除「本步刚添加」的节点（在 addedNodes 中），之前步骤的节点（含锁🔒）不可删
      const isJustAdded = taskStore.addedNodes.some((n: any) => n.id === nodeId)
      return isJustAdded
    }
    if (!taskStore.graphConfig) return true
    if (taskStore.graphConfig.nodes?.[nodeId]?.allowDelete === false) return false
    return taskStore.graphConfig.global?.allowDeleteNode !== false
  }

  return {
    canEditField,
    canAddNode,
    canDeleteNode
  }
}
