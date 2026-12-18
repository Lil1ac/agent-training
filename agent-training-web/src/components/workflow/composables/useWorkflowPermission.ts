/**
 * 工作流画布权限组合逻辑：统一判断节点能否添加、编辑、删除。
 * 组件只调用这里的判断结果，避免权限策略散落在节点和画布组件中。
 */
import { useTaskStore } from '@/stores/taskStore'
import { supportsWorkflowNode as supportsNode } from '@/utils/workflowGraphSpec'

export function useWorkflowPermission() {
  const taskStore = useTaskStore()

  /** 模型相关字段始终可编辑，便于 debug */
  const isModelPath = (p: string) =>
    p === 'data.model' || p.startsWith('data.model.')

  /** 节点名称始终允许学生自由定义，不参与锁定 */
  const isNodeTitlePath = (p: string) => p === 'data.title' || p.startsWith('data.title.')

  const canEditField = (nodeId: string, path: string, nodeType?: string): boolean => {
    if (isNodeTitlePath(path)) return true
    if (isModelPath(path)) return true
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
    if (!supportsNode(nodeType)) return false
    if (taskStore.stepPolicy) {
      const allowed = taskStore.stepAllowedAddNodeTypes
      if (allowed.length > 0) return allowed.includes(nodeType)
      return false
    }
    if (!taskStore.graphConfig) return true
    if (taskStore.allowedNodes.length > 0 && !taskStore.allowedNodes.includes(nodeType)) return false
    return taskStore.graphConfig.global?.allowAddNode !== false
  }

  const canDeleteNode = (
    nodeId: string,
    options: { stepPolicy?: any; nodeType?: string } = {}
  ): boolean => {
    const policy = options.stepPolicy ?? taskStore.stepPolicy
    const nodeType = String(options.nodeType ?? '').toLowerCase().replace(/_/g, '-')
    if (policy) {
    if (nodeType === 'start' || nodeType === 'end' || nodeType === 'answer') return false
      // 标准模式：本步添加的节点可删——本次会话刚加的（addedNodes）或本步目标节点（targetNodeId，保存后已并入原图）
      const isJustAdded = taskStore.addedNodes.some((n: any) => n.id === nodeId)
      if (isJustAdded) return true
      if (policy.targetNodeId && String(policy.targetNodeId) === String(nodeId) && policy.allowDeleteNode !== false) return true
      return false
    }
    if (!taskStore.graphConfig) return true
    if (taskStore.graphConfig.nodes?.[nodeId]?.allowDelete === false) return false
    return taskStore.graphConfig.global?.allowDeleteNode !== false
  }

  return {
    supportsNode,
    canEditField,
    canAddNode,
    canDeleteNode
  }
}
