<template>
  <div class="workflow-canvas-wrap" :class="{ 'is-external-graph': isExternalGraph, 'is-running': hasRunningExecution }">
    <div v-if="isExternalGraph && (props.warnings?.length ?? 0) > 0" class="warnings-bar">
      <el-icon class="warn-icon"><WarningFilled /></el-icon>
      <span v-for="(w, i) in (props.warnings || [])" :key="i" class="warn-text">{{ w }}</span>
    </div>
    <div
      ref="canvasEl"
      class="workflow-canvas"
      style="height: 100%; width: 100%;"
      tabindex="0"
      @click="focusCanvas"
      @keydown="onKeyDown"
      @drop="onDrop"
      @dragover="onDragOver"
    >
      <VueFlow
        v-model:nodes="nodes"
        v-model:edges="edges"
        :nodes-draggable="canMoveNodes"
        :nodes-connectable="canConnectNodes"
        :elements-selectable="true"
        :default-zoom="1"
        :min-zoom="0.2"
        :max-zoom="4"
        :default-edge-options="{ 
          type: 'default', 
          class: 'edge-data-packet',
          style: { strokeWidth: 1.5, stroke: '#a0aec0' }, 
          markerEnd: 'arrowclosed' 
        }"
        fit-view-on-init
        @node-click="onNodeClick"
        @node-drag-stop="onNodeDragStop"
        @connect="onConnect"
        @nodes-change="onNodesChange"
      >
        <template #zoom-pane>
          <LoopGroupLayer />
        </template>
        <Background pattern-color="#aaa" :gap="16" :size="1" />
        <Controls />
        <template #node-custom="nodeProps">
          <CustomNode v-bind="nodeProps" :step-policy="effectiveStepPolicy" :breakpoint-node-ids="props.breakpointNodeIds || []" />
        </template>
      </VueFlow>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch, nextTick } from 'vue'
import { VueFlow, useVueFlow } from '@vue-flow/core'
import { Background } from '@vue-flow/background'
import { Controls } from '@vue-flow/controls'
import { WarningFilled } from '@element-plus/icons-vue'
import CustomNode from './CustomNode.vue'
import LoopGroupLayer from './LoopGroupLayer.vue'
import { useTaskStore } from '@/stores/taskStore'
import { useWorkflowPermission } from '@/composables/useWorkflowPermission'
import { difyToVueFlow } from '@/utils/workflowTransformer'
import { getDefaultDataForType } from './nodes'
import { ElMessage } from 'element-plus'
import '@vue-flow/core/dist/style.css'
import '@vue-flow/controls/dist/style.css'

const emit = defineEmits<{
  (e: 'node-select', node: any): void
  (e: 'node-click', node: any): void
}>()
const props = withDefaults(defineProps<{
  readOnly?: boolean
  stepPolicy?: any
  /** STANDARD 当前步骤（用于按 ID 的 targetNodeId、连线校验） */
  currentStep?: any
  /** 外部图数据（答案图/实时进度等），传入后不连 Store，仅展示并可选高亮/警告 */
  graph?: { nodes: any[]; edges: any[] }
  highlightNodeIds?: string[]
  highlightEdgeIds?: string[]
  warnings?: string[]
  /** 外部图模式下节点是否可拖动（如实时进度图） */
  draggable?: boolean
  /** 当前运行/选中 trace 的节点执行数据 node_id -> step，用于节点内展示 */
  nodeExecutionByNodeId?: Record<string, any>
  /** 聚焦到指定节点（从日志条点击传入），自动居中+高亮 */
  focusNodeId?: string | null
  /** 断点节点 ID 列表，用于调试运行时在节点上显示红点 */
  breakpointNodeIds?: string[]
  /** Dify 应用模式（如 advanced-chat），据此判断是否为聊天工作流 */
  difyAppMode?: string
}>(), {
  readOnly: false,
  stepPolicy: undefined,
  currentStep: undefined,
  difyAppMode: undefined,
  graph: undefined,
  highlightNodeIds: () => [],
  highlightEdgeIds: () => [],
  warnings: () => [],
  draggable: false,
  nodeExecutionByNodeId: () => ({}),
  focusNodeId: null,
  breakpointNodeIds: () => []
})

const taskStore = useTaskStore()
const { canAddNode } = useWorkflowPermission()
const { project, fitView } = useVueFlow()

const nodes = ref<any[]>([])
const edges = ref<any[]>([])
const canvasEl = ref<HTMLElement | null>(null)
/** 用于删除时判断被删节点类型（Vue Flow 删除后 nodes 已更新，需用上一帧的节点列表） */
const prevNodesRef = ref<any[]>([])
watch(nodes, (cur, prev) => {
  prevNodesRef.value = prev ?? cur
}, { flush: 'pre' })

const isExternalGraph = computed(() => !!props.graph && Array.isArray(props.graph.nodes))

const hasRunningExecution = computed(() => {
  const map = props.nodeExecutionByNodeId || {}
  return Object.values(map).some((step: any) => String(step?.event || '') === 'node_started')
})

const effectiveStepPolicy = computed(() => {
  if (isExternalGraph.value) {
    return { allowDeleteNode: false, allowMoveNode: props.draggable }
  }
  return props.stepPolicy
})

const canMoveNodes = computed(() => {
  if (isExternalGraph.value) return props.draggable
  if (props.readOnly) return false
  if (props.stepPolicy && props.stepPolicy.allowMoveNode !== undefined) {
    return Boolean(props.stepPolicy.allowMoveNode)
  }
  return true
})

const canDeleteNodes = computed(() => {
  if (props.readOnly) return false
  if (props.stepPolicy && props.stepPolicy.allowDeleteNode !== undefined) {
    return Boolean(props.stepPolicy.allowDeleteNode)
  }
  return true
})

const canConnectNodes = computed(() => {
  if (isExternalGraph.value) return false
  if (props.readOnly) return false
  if (taskStore.stepPolicy) {
    return taskStore.stepAllowedConnect.length > 0
  }
  const global = taskStore.graphConfig?.global
  if (global && global.allowChangeEdge === false) return false
  return true
})

// 监听边变化并同步到 Store（仅编辑模式）
watch(edges, (newEdges) => {
  if (isExternalGraph.value) return
  taskStore.syncEdges(newEdges)
}, { deep: true })

// 外部图模式：从 graph 同步 nodes/edges 并应用高亮
const isNodeHighlighted = (id: string) =>
  (props.highlightNodeIds || []).some((hid) => String(hid) === String(id))
watch(
  () => [props.graph, props.highlightNodeIds, props.highlightEdgeIds],
  () => {
    if (!isExternalGraph.value) return
    const g = props.graph!
    if (!g?.nodes?.length && !g?.edges?.length) {
      nodes.value = []
      edges.value = []
      return
    }
    const { nodes: n, edges: e } = difyToVueFlow(g)
    nodes.value = n.map((node: any) => ({
      ...node,
      class: isNodeHighlighted(node.id) ? 'node-highlight' : ''
    }))
    const highlightSet = new Set((props.highlightEdgeIds || []).map(String))
    edges.value = e.map((edge: any) => ({
      ...edge,
      class: highlightSet.has(String(edge.id)) ? 'edge-highlight' : ''
    }))
  },
  { immediate: true, deep: true }
)

// 连线处理（STANDARD 仅允许 stepAllowedConnect，与 EDGE_EXISTS 验证策略对应）
const onConnect = (params: any) => {
  if (isExternalGraph.value || props.readOnly) return
  if (taskStore.stepPolicy) {
    const src = String(params.source ?? '')
    const tgt = String(params.target ?? '')
    console.log(`[WorkflowCanvas] 连线 source=${src}, target=${tgt}`)
    const allowed = taskStore.stepAllowedConnect.some(
      r => String(r?.sourceNodeId ?? '') === src && String(r?.targetNodeId ?? '') === tgt
    )
    if (!allowed) {
      ElMessage.warning('本步骤不允许该连线')
      return
    }
  } else if (taskStore.graphConfig?.global?.allowChangeEdge === false) {
    ElMessage.warning('当前任务不允许修改连线')
    return
  }
  // 边 id 使用数字（与历史格式一致），便于阅读与兼容
  const sourceHandleId = params.sourceHandle ?? 'source'
  const targetHandleId = params.targetHandle ?? 'target'
  const edgeId = params.id ?? `${Date.now()}-${Math.random().toString(36).slice(2, 9)}`
  const sourceNode = nodes.value.find((n: any) => n.id === params.source)
  const targetNode = nodes.value.find((n: any) => n.id === params.target)
  const sourceType = sourceNode?.data?.originalType || sourceNode?.data?.type || 'custom'
  const targetType = targetNode?.data?.originalType || targetNode?.data?.type || 'custom'
  const edgeData = {
    sourceType,
    targetType,
    isInIteration: false,
    isInLoop: false
  }
  edges.value.push({
    ...params,
    id: edgeId,
    type: 'default',
    class: 'edge-data-packet',
    data: edgeData
  })
}

// 节点拖拽结束处理 (更可靠的位置更新方式)
const onNodeDragStop = (event: any) => {
  if (isExternalGraph.value || props.readOnly) return
  // event 结构通常包含 node (被拖拽的节点) 或 nodes (如果是多选拖拽)
  // 这里优先处理单节点，兼容多节点
  const targetNodes = event.nodes || [event.node]
  
  targetNodes.forEach((node: any) => {
    if (node && node.id && node.position) {
      const lockedByStep = taskStore.stepAllowEditNodeIds?.length && !taskStore.stepAllowEditNodeIds.includes(node.id)
      if (lockedByStep || taskStore.graphConfig?.nodes?.[node.id]?.lockPosition === true) {
        ElMessage.warning('该节点位置已锁定')
        return
      }
      console.log(`[WorkflowCanvas] 节点拖拽结束 id=${node.id}, x=${node.position.x}, y=${node.position.y}`)
      taskStore.recordChange(node.id, 'position', { x: node.position.x, y: node.position.y })
    }
  })
}

// 删除处理
const onNodesChange = (changes: any[]) => {
  if (isExternalGraph.value || props.readOnly) return
  changes.forEach((change) => {
    if (change.type === 'remove') {
      if (!canDeleteNodes.value) {
        ElMessage.warning('本步骤不允许删除节点')
        return
      }
      const removedNode = prevNodesRef.value.find((n: any) => n.id === change.id)
      const nodeType = removedNode?.data?.type || removedNode?.data?.originalType || ''

      // 禁止删除循环开始节点（循环内自带，不可单独删）
      if (nodeType === 'loop-start') {
        ElMessage.warning('循环开始节点不可删除')
        const loopId = (change.id as string).replace(/start$/, '')
        const loopNode = nodes.value.find((n: any) => n.id === loopId)
        if (loopNode) {
          const loopPos = loopNode.position ?? { x: 0, y: 0 }
          const reAdd = {
            id: change.id,
            type: 'custom',
            position: { x: loopPos.x + 24, y: loopPos.y + 68 },
            data: {
              type: 'loop-start',
              originalType: 'loop-start',
              title: '',
              isInLoop: true,
              loop_id: loopId
            }
          }
          nodes.value.push(reAdd)
        }
        return
      }

      const node = nodes.value.find((n: any) => n.id === change.id)
      if (node && props.stepPolicy && isProtectedNode(node)) {
        ElMessage.warning('模板节点不允许删除')
        return
      }

      // 删除循环节点时级联删除所有 data.loop_id 为该循环的节点及相关边
      if (nodeType === 'loop') {
        const loopId = change.id
        const childIds = (nodes.value || [])
          .filter((n: any) => n.data?.loop_id === loopId)
          .map((n: any) => n.id)
        childIds.forEach((id: string) => {
          nodes.value = nodes.value.filter((n: any) => n.id !== id)
          taskStore.removeNode(id)
        })
        edges.value = edges.value.filter(
          (e: any) => e.source !== loopId && e.target !== loopId && !childIds.includes(e.source) && !childIds.includes(e.target)
        )
      }

      taskStore.removeNode(change.id)
    }
  })
}

// ID 生成器
const generateId = () => {
  // 生成 Dify 风格的 13 位时间戳 ID (例如 1770012992453)
  // 为了防止快速操作时的冲突，检查是否重复
  let id = Date.now().toString()
  while (nodes.value.some(n => n.id === id)) {
    id = (parseInt(id) + 1).toString()
  }
  return id
}

// 拖拽处理
const onDragOver = (event: DragEvent) => {
  if (isExternalGraph.value || props.readOnly) return
  event.preventDefault()
  if (event.dataTransfer) {
    event.dataTransfer.dropEffect = 'move'
  }
}

// 本步 STANDARD 时：从 NODE_EXISTS 中取与 type 匹配且画布上尚未存在的 nodeId，用于与答案图对齐
function resolveNodeIdForStep(nodeType: string): string | null {
  const step = props.currentStep
  if (!step?.validators?.length) return null
  const existingIds = new Set((nodes.value || []).map((n: any) => n.id))
  for (const v of step.validators) {
    if (v.type === 'NODE_EXISTS' && v.nodeType === nodeType && v.nodeId && !existingIds.has(v.nodeId)) {
      return v.nodeId
    }
  }
  return null
}

/** 扁平画布：按 data.loop_id 判断所属循环（或自身是 loop 节点） */
function getLoopContainerForNode(node: any): any | null {
  if (!node) return null
  const t = node.data?.type || node.data?.originalType || ''
  if (t === 'loop') return node
  const loopId = node.data?.loop_id
  if (!loopId) return null
  const loop = nodes.value.find((n: any) => n.id === loopId)
  return loop && (loop.data?.type === 'loop' || loop.data?.originalType === 'loop') ? loop : null
}

const onDrop = (event: DragEvent) => {
  if (isExternalGraph.value || props.readOnly) return
  event.preventDefault()
  if (!event.dataTransfer) return

  const typeStr = event.dataTransfer.getData('application/vueflow')
  if (!typeStr) return

  const nodeTypeInfo = JSON.parse(typeStr)
  if (!canAddNode(nodeTypeInfo.type)) {
    ElMessage.warning('本步骤不允许添加该节点')
    return
  }

  const { left, top } = (event.currentTarget as HTMLElement).getBoundingClientRect()
  const position = project({ x: event.clientX - left, y: event.clientY - top })

  // 拖入「循环」：扁平画布，循环节点 + 循环开始节点都同一层级，用 data.loop_id 关联
  if (nodeTypeInfo.type === 'loop') {
    const loopId = resolveNodeIdForStep('loop') ?? generateId()
    const loopStartId = `${loopId}start`
    const loopData = getDefaultDataForType('loop') as Record<string, any>
    loopData.start_node_id = loopStartId
    const loopNode = {
      id: loopId,
      type: 'custom',
      position,
      data: {
        ...loopData,
        originalType: 'loop',
        title: '循环',
        isNew: true
      }
    }
    const loopStartNode = {
      id: loopStartId,
      type: 'custom',
      position: { x: position.x + 24, y: position.y + 68 },
      data: {
        type: 'loop-start',
        originalType: 'loop-start',
        title: '',
        isInLoop: true,
        loop_id: loopId,
        isNew: true
      }
    }
    nodes.value.push(loopNode, loopStartNode)
    taskStore.addNode(loopNode)
    taskStore.addNode(loopStartNode)
    return
  }

  // 拖入「退出循环」：选中节点为循环或循环内节点时，新节点带 data.loop_id，扁平放置
  if (nodeTypeInfo.type === 'loop-end') {
    const selectedNodes = (nodes.value || []).filter((n: any) => n.selected)
    if (selectedNodes.length !== 1) {
      ElMessage.warning('请先选中一个循环节点或循环内的节点，再添加退出循环')
      return
    }
    const loopContainer = getLoopContainerForNode(selectedNodes[0])
    if (!loopContainer) {
      ElMessage.warning('请先选中一个循环节点或循环内的节点，再添加退出循环')
      return
    }
    const loopEndId = generateId()
    const loopEndNode = {
      id: loopEndId,
      type: 'custom',
      position,
      data: {
        ...(nodeTypeInfo.defaultData || {}),
        originalType: 'loop-end',
        type: 'loop-end',
        isInLoop: true,
        loop_id: loopContainer.id,
        isNew: true
      }
    }
    nodes.value.push(loopEndNode)
    taskStore.addNode(loopEndNode)
    return
  }

  // 其他节点：若选中了循环或循环内节点，则新节点挂在同一循环（data.loop_id），便于导出 Dify DSL
  const selectedNodes = (nodes.value || []).filter((n: any) => n.selected)
  const loopContainer = selectedNodes.length === 1 ? getLoopContainerForNode(selectedNodes[0]) : null
  const loopIdForNew = loopContainer?.id

  // 其他节点：扁平放置；若当前选中在循环内则带 loop_id 以便导出 Dify
  const preferredId = resolveNodeIdForStep(nodeTypeInfo.type)
  const data: Record<string, any> = {
    ...nodeTypeInfo.defaultData,
    originalType: nodeTypeInfo.type,
    isNew: true
  }
  if (loopIdForNew) {
    data.loop_id = loopIdForNew
    data.isInLoop = true
  }
  const newNode = {
    id: preferredId ?? generateId(),
    type: 'custom',
    position,
    data
  }
  nodes.value.push(newNode)
  taskStore.addNode(newNode)
}

// 从 Store 同步（仅编辑模式），并合并节点执行数据用于节点内展示
function mergeExecutionIntoNodes(nodeList: any[], execMap?: Record<string, any>): any[] {
  const map = execMap ?? props.nodeExecutionByNodeId ?? {}
  return nodeList.map((n: any) => ({
    ...n,
    data: {
      ...n.data,
      executionStep: map[String(n.id)] ?? null
    }
  }))
}

// 同步图结构（从 Store），并合并当前执行数据
watch(
  () => taskStore.originalGraph,
  () => {
    if (isExternalGraph.value) return
    const newGraph = taskStore.originalGraph
    if (newGraph) {
      const { nodes: newNodes, edges: newEdges } = difyToVueFlow(newGraph)
      nodes.value = mergeExecutionIntoNodes(newNodes, props.nodeExecutionByNodeId)
      edges.value = newEdges
    } else {
      nodes.value = []
      edges.value = []
    }
  },
  { immediate: true, deep: true }
)

// 仅监听执行数据变化：运行中实时把 nodeExecutionByNodeId 合并进当前节点，保证画布实时更新
watch(
  () => props.nodeExecutionByNodeId,
  (newExecMap) => {
    if (isExternalGraph.value) return
    if (!nodes.value.length) return
    const map = newExecMap || {}
    nodes.value = nodes.value.map((n: any) => ({
      ...n,
      data: {
        ...n.data,
        executionStep: map[String(n.id)] ?? null
      }
    }))
  },
  { deep: true }
)

watch(
  [() => taskStore.graphConfig, () => taskStore.stepPolicy, () => canMoveNodes.value],
  () => {
    if (isExternalGraph.value) return
    const cfgNodes = taskStore.graphConfig?.nodes || {}
    const allowEditIds = taskStore.stepAllowEditNodeIds
    nodes.value = nodes.value.map(n => {
      const lockedByStep = allowEditIds?.length && !allowEditIds.includes(n.id)
      const lockedByConfig = cfgNodes?.[n.id]?.lockPosition === true
      const draggable = canMoveNodes.value && !lockedByStep && !lockedByConfig
      if (n.draggable === draggable) return n
      return { ...n, draggable }
    })
  },
  { deep: true, immediate: true }
)

watch(
  () => props.focusNodeId,
  (nodeId, oldId) => {
    if (oldId) {
      nodes.value = nodes.value.map(n =>
        n.id === oldId ? { ...n, class: (n.class || '').replace('node-focus', '').trim() } : n
      )
    }
    if (!nodeId) return
    nodes.value = nodes.value.map(n => ({
      ...n,
      class: n.id === nodeId
        ? ((n.class || '') + ' node-focus').trim()
        : (n.class || '').replace('node-focus', '').trim()
    }))
    nextTick(() => {
      fitView({ nodes: [nodeId], duration: 500, padding: 0.85 })
    })
  }
)

const onNodeClick = (event: any) => {
  const node = event?.node
  emit('node-select', node)
  if (node?.id) emit('node-click', node)
}

const focusCanvas = () => {
  canvasEl.value?.focus()
}

const isProtectedNode = (node: any) => {
  const type = node?.data?.originalType || node?.data?.type
  return type === 'start' || type === 'end'
}

const onKeyDown = (event: KeyboardEvent) => {
  if (isExternalGraph.value || props.readOnly) return
  if (event.key !== 'Backspace' && event.key !== 'Delete') return

  // 1) 步骤策略禁止删除：直接拦截（避免出现“视觉删了但数据不同步”的问题）
  if (!canDeleteNodes.value) {
    event.preventDefault()
    ElMessage.warning('本步骤不允许删除节点')
    return
  }

  // 2) 仅在学生步骤策略下保护 Start/End；模板配置时允许删除
  if (props.stepPolicy) {
    const selected = nodes.value.filter(n => n?.selected)
    if (selected.some(isProtectedNode)) {
      event.preventDefault()
      ElMessage.warning('模板节点不允许删除')
    }
  }
}
</script>

<style scoped>
.workflow-canvas-wrap {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.workflow-canvas-wrap .workflow-canvas {
  flex: 1;
  min-height: 0;
}

.warnings-bar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 10px;
  background: #fef3c7;
  color: #92400e;
  font-size: 12px;
}

.warn-icon {
  flex-shrink: 0;
}

.warn-text {
  flex: 1;
}

.workflow-canvas {
  background: #f1f5f9;
  height: 100%;
  width: 100%;
}

.workflow-canvas :deep(.vue-flow) {
  height: 100%;
  width: 100%;
}

.workflow-canvas-wrap :deep(.node-highlight) {
  outline: 2px solid var(--el-color-primary);
  outline-offset: 2px;
  border-radius: 12px;
  transition: outline-color 0.2s ease;
}

.workflow-canvas-wrap :deep(.edge-highlight) {
  stroke: var(--el-color-primary);
  stroke-width: 3;
  animation: pulse-edge 1.2s ease-in-out infinite;
}

@keyframes pulse-edge {
  50% {
    opacity: 0.85;
  }
}

/* 运行中：连线变为醒目的流动虚线 */
.workflow-canvas-wrap.is-running :deep(.edge-data-packet path) {
  stroke-dasharray: 8 5;
  stroke: #3b82f6;
  stroke-width: 2.2;
  animation: edge-dash-flow 0.8s linear infinite;
}

@keyframes edge-dash-flow {
  from {
    stroke-dashoffset: 0;
  }
  to {
    stroke-dashoffset: -13;
  }
}

.workflow-canvas-wrap :deep(.node-focus) {
  outline: 2.5px solid #3b82f6;
  outline-offset: 4px;
  border-radius: 14px;
  animation: node-focus-ring 1.8s ease-out forwards;
}

@keyframes node-focus-ring {
  0% { outline-width: 4px; outline-color: rgba(59, 130, 246, 0.55); }
  100% { outline-width: 2px; outline-color: rgba(59, 130, 246, 0.25); }
}
</style>
