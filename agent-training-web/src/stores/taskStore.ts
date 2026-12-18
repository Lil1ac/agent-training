import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import type { GraphConfig } from '@/api/types'
import type { StandardStepPolicy } from '@/types'

export const useTaskStore = defineStore('task', () => {
  // 状态
  const originalGraph = ref<any>(null) // 工作流图 原始数据
  const graphConfig = ref<GraphConfig | null>(null)
  const allowedNodes = ref<string[]>([])
  /** STANDARD 模式：当前步骤的 policy（按 ID），用于前端按 ID 锁定交互 */
  const stepPolicy = ref<StandardStepPolicy | null>(null)
  /** STANDARD 模式：本步允许添加的节点类型（来自 NODE_EXISTS），与验证策略对应 */
  const stepAllowedAddNodeTypes = ref<string[]>([])
  /** STANDARD 模式：本步允许的连线 (sourceNodeId,targetNodeId)，来自 EDGE_EXISTS，与验证策略对应 */
  const stepAllowedConnect = ref<Array<{ sourceNodeId: string; targetNodeId: string; sourceHandle?: string }>>([])
  /** STANDARD 模式：本步可编辑的节点 ID，来自 FIELD_EQUALS，与验证策略对应 */
  const stepAllowEditNodeIds = ref<string[]>([])
  /** STANDARD 模式：本步按节点可编辑字段 nodeId -> fieldPath[]，来自 FIELD_EQUALS */
  const stepEditableFieldsByNodeId = ref<Record<string, string[]>>({})

  // 变更数据: Record<nodeId, Record<FieldPath, Value>>
  const changedData = ref<Record<string, Record<string, any>>>({})
  const addedNodes = ref<any[]>([])
  const deletedNodes = ref<string[]>([]) // 存储被删除的节点 ID
  const currentEdges = ref<any[]>([]) // 实时边数据
  const baselineEdges = ref('[]')
  // 仅比较持久化的连接关系，选中、高亮等 Vue Flow 展示状态不算编辑。
  function edgeSnapshot(edges: any[]) {
    return JSON.stringify(edges.map(edge => ({
      id: edge.id ?? '',
      source: edge.source,
      target: edge.target,
      sourceHandle: edge.sourceHandle || edge.port || 'source',
      targetHandle: edge.targetHandle || 'target'
    })).sort((a, b) => JSON.stringify(a).localeCompare(JSON.stringify(b))))
  }
  const hasGraphChanges = computed(() => Object.keys(changedData.value).length > 0
    || addedNodes.value.length > 0 || deletedNodes.value.length > 0
    || edgeSnapshot(currentEdges.value) !== baselineEdges.value)
  /** 画布视口（用于保存为 工作流图 时写入 graph.viewport），由 WorkflowCanvas 同步 */
  const viewport = ref<{ x: number; y: number; zoom: number } | null>(null)
  /** 为 true 时忽略下一次节点点击（用于拉伸循环/迭代框后不弹出属性配置） */
  const skipNextNodeSelect = ref(false)

  /** 当前模式：standard 或 experiment，用于画布状态隔离 */
  const currentMode = ref<'standard' | 'experiment' | null>(null)

  // 动作
  function setSkipNextNodeSelect(v: boolean) {
    skipNextNodeSelect.value = v
  }

  /** 设置当前模式；切换时清除画布变更以实现状态隔离 */
  function setMode(mode: 'standard' | 'experiment') {
    if (currentMode.value !== mode) {
      clearChanges()
    }
    currentMode.value = mode
  }

  function setViewport(v: { x: number; y: number; zoom: number } | null) {
    viewport.value = v
  }

  function setTaskData(graph: any, config?: GraphConfig, allowed?: string[]) {
    originalGraph.value = graph
    graphConfig.value = config || null
    allowedNodes.value = allowed || []
    changedData.value = {}
    addedNodes.value = []
    deletedNodes.value = []
    currentEdges.value = [...(graph?.edges || [])]
    // 保存独立快照，不能与可变的画布边数组共用基线引用。
    baselineEdges.value = edgeSnapshot(currentEdges.value)
  }

  /** 设置本步策略；derived 从 validators 推导，使「只能操作这些」与「验证策略」一致 */
  function setStepPolicy(
    policy: StandardStepPolicy | null,
    derived?: {
      allowedAddNodeTypes?: string[]
      allowedConnect?: Array<{ sourceNodeId: string; targetNodeId: string; sourceHandle?: string }>
      allowEditNodeIds?: string[]
      editableFieldsByNodeId?: Record<string, string[]>
    }
  ) {
    stepPolicy.value = policy
    if (!policy) {
      stepAllowedAddNodeTypes.value = []
      stepAllowedConnect.value = []
      stepAllowEditNodeIds.value = []
      stepEditableFieldsByNodeId.value = {}
      return
    }
    stepAllowedAddNodeTypes.value = Array.isArray(derived?.allowedAddNodeTypes) ? derived.allowedAddNodeTypes : []
    stepAllowedConnect.value = Array.isArray(derived?.allowedConnect) ? derived.allowedConnect : []
    stepAllowEditNodeIds.value = Array.isArray(derived?.allowEditNodeIds) ? derived.allowEditNodeIds : []
    stepEditableFieldsByNodeId.value =
      derived?.editableFieldsByNodeId && typeof derived.editableFieldsByNodeId === 'object'
        ? derived.editableFieldsByNodeId
        : {}
  }

  function recordChange(nodeId: string, key: string, value: any) {
    if (!changedData.value[nodeId]) {
      changedData.value[nodeId] = {}
    }
    changedData.value[nodeId][key] = value
  }

  function addNode(node: any) {
    addedNodes.value.push(node)
  }

  function removeNode(nodeId: string) {
    // 1. 如果在 addedNodes 中，直接移除
    const addedIndex = addedNodes.value.findIndex(n => n.id === nodeId)
    if (addedIndex !== -1) {
      addedNodes.value.splice(addedIndex, 1)
      return
    }
    
    // 2. 如果是原有节点，记录到 deletedNodes
    if (!deletedNodes.value.includes(nodeId)) {
      deletedNodes.value.push(nodeId)
    }
    
    // 3. 清理该节点的变更记录
    if (changedData.value[nodeId]) {
      delete changedData.value[nodeId]
    }
  }

  function syncEdges(edges: any[]) {
    currentEdges.value = edges
  }

  function removeBranchEdges(source: string, port: string) {
    // syncEdges 与编辑画布共用当前边列表。原地移除已删除出口，保留同一对节点间其他分支。
    for (let i = currentEdges.value.length - 1; i >= 0; i--) {
      const edge = currentEdges.value[i]
      if (edge.source === source && (edge.sourceHandle || edge.port) === port) {
        currentEdges.value.splice(i, 1)
      }
    }
  }

  function clearChanges() {
    changedData.value = {}
    addedNodes.value = []
    deletedNodes.value = []
    currentEdges.value = []
    baselineEdges.value = '[]'
  }

  return {
    originalGraph,
    graphConfig,
    allowedNodes,
    viewport,
    skipNextNodeSelect,
    currentMode,
    setViewport,
    setSkipNextNodeSelect,
    setMode,
    stepPolicy,
    stepAllowedAddNodeTypes,
    stepAllowedConnect,
    stepAllowEditNodeIds,
    stepEditableFieldsByNodeId,
    changedData,
    addedNodes,
    deletedNodes,
    currentEdges,
    hasGraphChanges,
    setTaskData,
    setStepPolicy,
    recordChange,
    addNode,
    removeNode,
    syncEdges,
    removeBranchEdges,
    clearChanges
  }
})
