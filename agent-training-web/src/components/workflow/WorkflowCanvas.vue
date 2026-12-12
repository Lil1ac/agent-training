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
        :delete-key-code="props.readOnly ? null : 'Backspace'"
        :default-zoom="1"
        :min-zoom="0.2"
        :max-zoom="4"
        :default-edge-options="{ 
          type: 'default', 
          class: 'edge-data-packet',
          style: { strokeWidth: 1.5, stroke: workbenchView ? 'var(--workbench-connector)' : 'var(--workflow-edge)' },
          markerEnd: 'arrowclosed',
          selectable: true
        }"
        :fit-view-on-init="!workbenchView"
        @nodes-initialized="fitWorkbenchOnOpen"
        @node-click="onNodeClick"
        @node-drag-stop="onNodeDragStop"
        @connect="onConnect"
        @nodes-change="onNodesChange"
        @move-end="syncViewportToStore"
        @zoom-end="syncViewportToStore"
      >
        <Background :variant="workbenchView ? 'dots' : 'lines'" :gap="20" :size="workbenchView ? 1.5 : 1"
          :pattern-color="workbenchView ? 'var(--workbench-grid-dot)' : gridColor" />
        <Controls :show-interactive="!props.readOnly" />
        <template #node-custom="nodeProps">
          <CustomNode v-bind="nodeProps" :read-only="props.readOnly" :step-policy="effectiveStepPolicy" :breakpoint-node-ids="props.breakpointNodeIds || []" />
        </template>
        <template #node-custom-loop="nodeProps">
          <LoopContainerNode v-bind="nodeProps" :breakpoint-node-ids="props.breakpointNodeIds || []" :can-delete="canDeleteNodes" :can-resize="!props.readOnly" />
        </template>
        <template #node-custom-loop-start="nodeProps">
          <LoopStartNode v-bind="nodeProps" />
        </template>
        <template #node-custom-iteration="nodeProps">
          <IterationContainerNode v-bind="nodeProps" :breakpoint-node-ids="props.breakpointNodeIds || []" :can-delete="canDeleteNodes" :can-resize="!props.readOnly" />
        </template>
        <template #node-custom-iteration-start="nodeProps">
          <IterationStartNode v-bind="nodeProps" />
        </template>
      </VueFlow>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch, nextTick, onMounted } from 'vue'
import { VueFlow, useVueFlow } from '@vue-flow/core'
import { Background } from '@vue-flow/background'
import { Controls } from '@vue-flow/controls'
import { WarningFilled } from '@element-plus/icons-vue'
import CustomNode from './CustomNode.vue'
import LoopContainerNode from './nodes/loop/LoopContainerNode.vue'
import LoopStartNode from './nodes/loop-start/LoopStartNode.vue'
import IterationContainerNode from './nodes/iteration/IterationContainerNode.vue'
import IterationStartNode from './nodes/iteration-start/IterationStartNode.vue'
import { useAppStore } from '@/stores/appStore'
import { useTaskStore } from '@/stores/taskStore'
import { useWorkflowPermission } from '@/components/workflow/composables/useWorkflowPermission'
import { difyToVueFlow } from '@/utils/workflowTransformer'
import { getDefaultDataForType } from './nodes'
import { getStartNodeIdForNewLoop, getStartNodeIdForNewIteration, getChildNodeIdsForLoop, getChildNodeIdsForIteration } from '@/components/workflow/nodes/shared/workflowLoop'
import { ElMessage } from 'element-plus'
import '@vue-flow/core/dist/style.css'
import '@vue-flow/controls/dist/style.css'

const emit = defineEmits<{
  (e: 'node-select', node: any): void
  (e: 'node-click', node: any): void
  (e: 'inspector-anchor', rect: { left: number; top: number; width: number; height: number } | null): void
  (e: 'canvas-click'): void
}>()
const props = withDefaults(defineProps<{
  readOnly?: boolean
  workbenchView?: boolean
  stepPolicy?: any
  currentStep?: any
  graph?: { nodes: any[]; edges: any[] }
  highlightNodeIds?: string[]
  highlightEdgeIds?: string[]
  warnings?: string[]
  draggable?: boolean
  nodeExecutionByNodeId?: Record<string, any>
  focusNodeId?: string | null
  breakpointNodeIds?: string[]
  difyAppMode?: string
  /** 当前选中的节点，用于 zoom/pan 后重算悬浮检查器锚点 */
  selectedNode?: any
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
  breakpointNodeIds: () => [],
  selectedNode: undefined
})

const appStore = useAppStore()
const taskStore = useTaskStore()
const { canAddNode } = useWorkflowPermission()
const { project, fitView, getViewport, removeEdges } = useVueFlow()

function syncViewportToStore() {
  try {
    const vp = getViewport?.()
    if (!isExternalGraph.value && vp && typeof vp.x === 'number' && typeof vp.y === 'number' && typeof vp.zoom === 'number') {
      taskStore.setViewport({ x: vp.x, y: vp.y, zoom: vp.zoom })
    }
    updateInspectorAnchor()
  } catch (_) {}
}

/** 将节点 flow 坐标转为视口像素坐标（含 Zoom），用于悬浮检查器定位；width/height 为屏幕像素，随 zoom 变化以保持面板紧贴节点 */
function computeNodeScreenRect(node: any): { left: number; top: number; width: number; height: number } | null {
  if (!node?.position || !canvasEl.value) return null
  try {
    const vp = getViewport?.()
    if (!vp || typeof vp.x !== 'number' || typeof vp.y !== 'number' || typeof vp.zoom !== 'number') return null
    const rect = canvasEl.value.getBoundingClientRect()
    const zoom = vp.zoom
    const left = rect.left + node.position.x * zoom + vp.x
    const top = rect.top + node.position.y * zoom + vp.y
    const flowWidth = typeof node.measured?.width === 'number' ? node.measured.width : (node.style?.width ? parseFloat(String(node.style.width)) : 260)
    const flowHeight = typeof node.measured?.height === 'number' ? node.measured.height : (node.style?.height ? parseFloat(String(node.style.height)) : 90)
    const w = typeof flowWidth === 'number' && !Number.isNaN(flowWidth) ? flowWidth : 260
    const h = typeof flowHeight === 'number' && !Number.isNaN(flowHeight) ? flowHeight : 90
    return {
      left,
      top,
      width: w * zoom,
      height: h * zoom
    }
  } catch {
    return null
  }
}

function updateInspectorAnchor() {
  const node = props.selectedNode
  if (!node) {
    emit('inspector-anchor', null)
    return
  }
  const rect = computeNodeScreenRect(node)
  if (rect) emit('inspector-anchor', rect)
}

onMounted(() => nextTick(syncViewportToStore))

const nodes = ref<any[]>([])
const edges = ref<any[]>([])
const canvasEl = ref<HTMLElement | null>(null)
let initialViewFitted = false

function fitWorkbenchOnOpen() {
  if (!props.workbenchView || initialViewFitted || !nodes.value.length) return
  initialViewFitted = true
  // 只在首次测量后定位。窄画布先读起点，之后增删节点和手动缩放都保留学员视角。
  requestAnimationFrame(() => {
    if (!canvasEl.value?.isConnected) return
    if (canvasEl.value.clientWidth <= 480) {
      const first = nodes.value.find(node => (node.data?.originalType || node.data?.type) === 'start') ?? nodes.value[0]
      if (first) void fitView({ nodes: [first.id], padding: 0.2, maxZoom: 1 })
    } else {
      void fitView({ padding: 0.1, maxZoom: 1.2 })
    }
  })
}
const prevNodesRef = ref<any[]>([])
watch(nodes, (cur, prev) => {
  prevNodesRef.value = prev ?? cur
}, { flush: 'pre' })

watch(() => props.selectedNode, () => {
  nextTick(updateInspectorAnchor)
}, { flush: 'post' })

const isExternalGraph = computed(() => !!props.graph && Array.isArray(props.graph.nodes))

const gridColor = computed(() => {
  const isDark = appStore.theme === 'dark' || (appStore.theme === 'system' && window.matchMedia('(prefers-color-scheme: dark)').matches)
  return isDark ? '#30363d' : '#e2e8f0'
})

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
  if (props.readOnly) return false
  if (isExternalGraph.value) return props.draggable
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

/** 是否允许删除连线（与允许改连线的条件一致：非只读、非外部图、任务允许改边） */
const canDeleteEdges = computed(() => {
  if (isExternalGraph.value) return false
  if (props.readOnly) return false
  const global = taskStore.graphConfig?.global
  if (global && global.allowChangeEdge === false) return false
  return true
})

watch(edges, (newEdges) => {
  if (isExternalGraph.value) return
  taskStore.syncEdges(newEdges)
}, { deep: true })

/** 非外部图时：根据 highlightEdgeIds 为边添加 edge-highlight 样式（配置气泡打开时高亮相连边） */
watch(
  () => [props.highlightEdgeIds, edges.value],
  () => {
    if (isExternalGraph.value || !edges.value?.length) return
    const set = new Set((props.highlightEdgeIds || []).map(String))
    const baseClass = 'edge-data-packet'
    const next = edges.value.map((e: any) => {
      const c = (e.class || baseClass).replace(/\s*edge-highlight\s*/g, '').trim()
      const withHighlight = set.has(String(e.id)) ? `${c} edge-highlight` : c
      return { ...e, class: withHighlight.trim() }
    })
    const same = next.length === edges.value.length && next.every((e: any, i: number) => (e.class || '') === (edges.value[i]?.class || ''))
    if (!same) edges.value = next
  },
  { deep: true, immediate: true }
)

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
    const highlightIds = props.highlightNodeIds || []
    nodes.value = n.map((node: any) => ({
      ...node,
      class: isNodeHighlighted(node.id) ? 'node-highlight' : (highlightIds.length ? 'node-dimmed' : '')
    }))
    const highlightSet = new Set((props.highlightEdgeIds || []).map(String))
    edges.value = e.map((edge: any) => ({
      ...edge,
      class: highlightSet.has(String(edge.id)) ? 'edge-highlight' : ''
    }))
  },
  { immediate: true, deep: true }
)

const onConnect = (params: any) => {
  if (isExternalGraph.value || props.readOnly) return
  if (taskStore.stepPolicy) {
    const src = String(params.source ?? '')
    const tgt = String(params.target ?? '')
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
  const edgeId = params.id ?? `${Date.now()}-${Math.random().toString(36).slice(2, 9)}`
  const sourceNode = nodes.value.find((n: any) => n.id === params.source)
  const targetNode = nodes.value.find((n: any) => n.id === params.target)
  const sourceType = sourceNode?.data?.originalType || sourceNode?.data?.type || 'custom'
  const targetType = targetNode?.data?.originalType || targetNode?.data?.type || 'custom'

  const sourceLoopId = sourceNode?.parentNode || sourceNode?.data?.loop_id || ''
  const targetLoopId = targetNode?.parentNode || targetNode?.data?.loop_id || ''
  const isInLoop = !!(sourceLoopId && sourceLoopId === targetLoopId)
  const sourceParent = sourceNode?.parentNode ? nodes.value.find((n: any) => n.id === sourceNode.parentNode) : null
  const targetParent = targetNode?.parentNode ? nodes.value.find((n: any) => n.id === targetNode.parentNode) : null
  const sourceIterationId = (sourceParent?.data?.type === 'iteration' || sourceParent?.data?.originalType === 'iteration') ? sourceNode?.parentNode : (sourceNode?.data?.iteration_id || '')
  const targetIterationId = (targetParent?.data?.type === 'iteration' || targetParent?.data?.originalType === 'iteration') ? targetNode?.parentNode : (targetNode?.data?.iteration_id || '')
  const isInIteration = !!(sourceIterationId && sourceIterationId === targetIterationId)

  const edgeData: Record<string, unknown> = {
    sourceType,
    targetType,
    isInIteration,
    isInLoop,
    ...(isInLoop ? { loop_id: sourceLoopId } : {}),
    ...(isInIteration ? { iteration_id: sourceIterationId } : {})
  }
  edges.value.push({
    ...params,
    id: edgeId,
    type: 'default',
    class: 'edge-data-packet',
    data: edgeData,
    zIndex: isInLoop || isInIteration ? 1002 : 0,
    selectable: true
  })
}

const onNodeDragStop = (event: any) => {
  if (isExternalGraph.value || props.readOnly) return
  const targetNodes = event.nodes || [event.node]
  targetNodes.forEach((node: any) => {
    if (node && node.id && node.position) {
      const lockedByStep = taskStore.stepAllowEditNodeIds?.length && !taskStore.stepAllowEditNodeIds.includes(node.id)
      if (lockedByStep || taskStore.graphConfig?.nodes?.[node.id]?.lockPosition === true) {
        ElMessage.warning('该节点位置已锁定')
        return
      }
      taskStore.recordChange(node.id, 'position', { x: node.position.x, y: node.position.y })
    }
  })
}

const onNodesChange = (changes: any[]) => {
  if (isExternalGraph.value || props.readOnly) return
  changes.forEach((change) => {
    if (change.type === 'remove') {
      const isJustAdded = taskStore.addedNodes.some((n: any) => n.id === change.id)
      const isStepTargetNode = props.stepPolicy?.targetNodeId && String(props.stepPolicy.targetNodeId) === String(change.id)
      const mayDeleteInStep = isJustAdded || (isStepTargetNode && props.stepPolicy?.allowDeleteNode !== false)
      if (props.stepPolicy && !mayDeleteInStep && !canDeleteNodes.value) {
        ElMessage.warning('本步骤不允许删除节点')
        return
      }
      if (!props.stepPolicy && !canDeleteNodes.value) {
        ElMessage.warning('本步骤不允许删除节点')
        return
      }
      const removedNode = prevNodesRef.value.find((n: any) => n.id === change.id)
      const nodeType = removedNode?.data?.type || removedNode?.data?.originalType || ''

      // 单独删除 loop-start 时禁止；若父循环已被删（整体删循环），则允许
      if (nodeType === 'loop-start') {
        const loopId = removedNode?.parentNode || (removedNode?.id?.endsWith?.('start') ? removedNode.id.slice(0, -5) : '')
        const loopStillExists = (nodes.value || []).some((n: any) => n.id === loopId)
        if (loopStillExists) {
          ElMessage.warning('循环开始节点不可删除')
          return
        }
      }
      // 单独删除 iteration-start 时禁止
      if (nodeType === 'iteration-start') {
        const iterId = removedNode?.parentNode || removedNode?.parentId || (removedNode?.id?.endsWith?.('start') ? removedNode.id.slice(0, -5) : '')
        const iterStillExists = (nodes.value || []).some((n: any) => n.id === iterId)
        if (iterStillExists) {
          ElMessage.warning('迭代开始节点不可删除')
          return
        }
      }

      // 删除循环容器时级联删除所有子节点和相关边（使用公共 loop 逻辑）
      if (nodeType === 'loop') {
        const loopId = change.id
        const childIds = getChildNodeIdsForLoop(loopId, nodes.value || [])
        childIds.forEach((id: string) => {
          nodes.value = nodes.value.filter((n: any) => n.id !== id)
          taskStore.removeNode(id)
        })
        edges.value = edges.value.filter(
          (e: any) => e.source !== loopId && e.target !== loopId && !childIds.includes(e.source) && !childIds.includes(e.target)
        )
      }
      // 删除迭代容器时级联删除所有子节点和相关边
      if (nodeType === 'iteration') {
        const iterationId = change.id
        const childIds = getChildNodeIdsForIteration(iterationId, nodes.value || [])
        childIds.forEach((id: string) => {
          nodes.value = nodes.value.filter((n: any) => n.id !== id)
          taskStore.removeNode(id)
        })
        edges.value = edges.value.filter(
          (e: any) => e.source !== iterationId && e.target !== iterationId && !childIds.includes(e.source) && !childIds.includes(e.target)
        )
      }

      taskStore.removeNode(change.id)
    }
  })
}

const generateId = () => {
  let id = Date.now().toString()
  while (nodes.value.some(n => n.id === id)) {
    id = (parseInt(id) + 1).toString()
  }
  return id
}

const onDragOver = (event: DragEvent) => {
  if (isExternalGraph.value || props.readOnly) return
  event.preventDefault()
  if (event.dataTransfer) {
    event.dataTransfer.dropEffect = 'move'
  }
}

function resolveNodeIdForStep(nodeType: string): string | null {
  const step = props.currentStep
  if (!step?.validators?.length) return null
  const typeNorm = (nodeType || '').toLowerCase().trim()
  const existingIds = new Set((nodes.value || []).map((n: any) => n.id))
  for (const v of step.validators) {
    if (v.type !== 'NODE_EXISTS' || !v.nodeId) continue
    const vType = (v.nodeType ?? '').toLowerCase().trim()
    if (vType !== typeNorm) continue
    if (!existingIds.has(v.nodeId)) return v.nodeId
  }
  return null
}

/** 在画布坐标中查找包含该位置的循环容器节点 */
function findLoopContainerAtPosition(pos: { x: number; y: number }): any | null {
  const loopNodes = (nodes.value || []).filter((n: any) => n.type === 'custom-loop')
  for (const loop of loopNodes) {
    const lx = loop.position?.x ?? 0
    const ly = loop.position?.y ?? 0
    const lw = parseFloat(loop.style?.width) || loop.width || 800
    const lh = parseFloat(loop.style?.height) || loop.height || 300
    if (pos.x >= lx && pos.x <= lx + lw && pos.y >= ly && pos.y <= ly + lh) {
      return loop
    }
  }
  return null
}

/** 在画布坐标中查找包含该位置的迭代容器节点 */
function findIterationContainerAtPosition(pos: { x: number; y: number }): any | null {
  const iterNodes = (nodes.value || []).filter((n: any) => n.type === 'custom-iteration')
  for (const iter of iterNodes) {
    const lx = iter.position?.x ?? 0
    const ly = iter.position?.y ?? 0
    const lw = parseFloat(iter.style?.width) || iter.width || 386
    const lh = parseFloat(iter.style?.height) || iter.height || 175
    if (pos.x >= lx && pos.x <= lx + lw && pos.y >= ly && pos.y <= ly + lh) {
      return iter
    }
  }
  return null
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

  // 拖入循环节点：创建循环容器 + loop-start 子节点
  if (nodeTypeInfo.type === 'loop') {
    const loopId = resolveNodeIdForStep('loop') ?? generateId()
    const loopStartId = getStartNodeIdForNewLoop(loopId)
    const loopData = getDefaultDataForType('loop') as Record<string, any>
    loopData.start_node_id = loopStartId

    const loopNode = {
      id: loopId,
      type: 'custom-loop',
      position,
      data: {
        ...loopData,
        originalType: 'loop',
        title: '循环',
        isNew: true
      },
      style: { width: '800px', height: '300px' },
      zIndex: 1
    }
    const loopStartNode = {
      id: loopStartId,
      type: 'custom-loop-start',
      position: { x: 24, y: 68 },
      parentNode: loopId,
      data: {
        type: 'loop-start',
        originalType: 'loop-start',
        title: '',
        isInLoop: true,
        loop_id: loopId,
        isNew: true
      },
      draggable: false,
      selectable: false,
      zIndex: 1002
    }
    nodes.value.push(loopNode, loopStartNode)
    taskStore.addNode(loopNode)
    taskStore.addNode(loopStartNode)
    return
  }

  // 拖入迭代节点：创建迭代容器 + iteration-start 子节点
  if (nodeTypeInfo.type === 'iteration') {
    const iterationId = resolveNodeIdForStep('iteration') ?? generateId()
    const iterStartId = getStartNodeIdForNewIteration(iterationId)
    const iterData = getDefaultDataForType('iteration') as Record<string, any>
    iterData.start_node_id = iterStartId

    const iterNode = {
      id: iterationId,
      type: 'custom-iteration',
      position,
      data: {
        ...iterData,
        originalType: 'iteration',
        title: '迭代',
        isNew: true
      },
      style: { width: '386px', height: '175px' },
      zIndex: 1
    }
    const iterStartNode = {
      id: iterStartId,
      type: 'custom-iteration-start',
      position: { x: 24, y: 68 },
      parentNode: iterationId,
      data: {
        type: 'iteration-start',
        originalType: 'iteration-start',
        title: '',
        isInIteration: true,
        iteration_id: iterationId,
        isNew: true
      },
      draggable: false,
      selectable: false,
      zIndex: 1002
    }
    nodes.value.push(iterNode, iterStartNode)
    taskStore.addNode(iterNode)
    taskStore.addNode(iterStartNode)
    return
  }

  // 其他节点：检测是否落入循环或迭代容器内
  const loopContainer = findLoopContainerAtPosition(position)
  const iterationContainer = findIterationContainerAtPosition(position)

  const preferredId = resolveNodeIdForStep(nodeTypeInfo.type)
  const data: Record<string, any> = {
    ...getDefaultDataForType(nodeTypeInfo.type),
    originalType: nodeTypeInfo.type,
    isNew: true
  }

  const newNode: Record<string, any> = {
    id: preferredId ?? generateId(),
    type: 'custom',
    data
  }

  if (iterationContainer) {
    // 落入迭代容器：设为子节点，位置相对于迭代容器
    const iterPos = iterationContainer.position || { x: 0, y: 0 }
    newNode.position = { x: position.x - iterPos.x, y: position.y - iterPos.y }
    newNode.parentNode = iterationContainer.id
    newNode.zIndex = 1002
    data.isInIteration = true
    data.iteration_id = iterationContainer.id
  } else if (loopContainer) {
    // 落入循环容器：设为子节点，位置相对于循环容器
    const loopPos = loopContainer.position || { x: 0, y: 0 }
    newNode.position = { x: position.x - loopPos.x, y: position.y - loopPos.y }
    newNode.parentNode = loopContainer.id
    newNode.zIndex = 1002
    data.isInLoop = true
    data.loop_id = loopContainer.id
  } else {
    newNode.position = position
  }

  nodes.value.push(newNode)
  taskStore.addNode(newNode)
}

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

watch(
  () => taskStore.originalGraph,
  () => {
    if (isExternalGraph.value) return
    const newGraph = taskStore.originalGraph
    if (newGraph) {
      const { nodes: newNodes, edges: newEdges } = difyToVueFlow(newGraph)
      const existingIds = new Set(newNodes.map((n: any) => n.id))
      const added = (taskStore.addedNodes || []).filter((n: any) => n?.id && !existingIds.has(n.id))
      const mergedNodes = [...newNodes, ...added]
      nodes.value = mergeExecutionIntoNodes(mergedNodes, props.nodeExecutionByNodeId)
      edges.value = newEdges
    } else {
      nodes.value = []
      edges.value = []
    }
  },
  { immediate: true, deep: true }
)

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
      fitView({ nodes: [nodeId], duration: 500, padding: 0.85, maxZoom: 1.2 })
    })
  }
)

/** 由步骤点击等调用：定位到节点并打开悬浮检查器 */
function focusNodeById(nodeId: string) {
  const node = nodes.value.find((n: any) => n.id === nodeId)
  if (!node) return
  fitView({ nodes: [nodeId], duration: 400, padding: 0.8, maxZoom: 1.2 })
  nextTick(() => {
    emit('node-select', node)
    const rect = computeNodeScreenRect(node)
    if (rect) emit('inspector-anchor', rect)
  })
}

defineExpose({ focusNodeById })

const onNodeClick = (event: any) => {
  if (!(isExternalGraph.value && props.readOnly) && taskStore.skipNextNodeSelect) {
    taskStore.setSkipNextNodeSelect(false)
    return
  }
  const node = event?.node
  emit('node-select', node)
  if (node?.id) emit('node-click', node)
  const rect = computeNodeScreenRect(node)
  if (rect) emit('inspector-anchor', rect)
}

const focusCanvas = (event: MouseEvent) => {
  canvasEl.value?.focus()
  const target = event?.target as HTMLElement
  if (target && !target.closest?.('.vue-flow__node')) {
    emit('canvas-click')
  }
}

const onKeyDown = (event: KeyboardEvent) => {
  if (isExternalGraph.value || props.readOnly) return
  if (event.key !== 'Backspace' && event.key !== 'Delete') return

  // 优先处理选中连线的删除
  const selectedEdgeIds = (edges.value || []).filter((e: any) => e?.selected).map((e: any) => e.id)
  if (selectedEdgeIds.length > 0) {
    if (!canDeleteEdges.value) {
      event.preventDefault()
      ElMessage.warning('当前不允许删除连线')
      return
    }
    removeEdges(selectedEdgeIds)
    event.preventDefault()
    return
  }

  if (props.stepPolicy) {
    const selected = nodes.value.filter(n => n?.selected)
    const anyNotJustAdded = selected.some(n => !(taskStore.addedNodes || []).some((a: any) => a.id === n.id))
    if (anyNotJustAdded && !canDeleteNodes.value) {
      event.preventDefault()
      ElMessage.warning('本步骤不允许删除节点')
      return
    }
  } else if (!canDeleteNodes.value) {
    event.preventDefault()
    ElMessage.warning('本步骤不允许删除节点')
    return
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
  background: var(--bg-color);
  height: 100%;
  width: 100%;
}

.workflow-canvas :deep(.vue-flow) {
  height: 100%;
  width: 100%;
}

/* 高亮框应用在内部实际节点根元素上，与节点视觉大小一致（避免 Vue Flow 包装器尺寸与内容不一致） */
.workflow-canvas-wrap :deep(.node-highlight .custom-node),
.workflow-canvas-wrap :deep(.node-highlight .loop-container-node),
.workflow-canvas-wrap :deep(.node-highlight .loop-start-node),
.workflow-canvas-wrap :deep(.node-highlight .iteration-container-node),
.workflow-canvas-wrap :deep(.node-highlight .iteration-start-node) {
  outline: 2px solid var(--el-color-primary);
  outline-offset: 2px;
  border-radius: 12px;
  transition: outline-color 0.2s ease;
}

/* 当前步骤高亮时，非高亮节点弱化 */
.workflow-canvas-wrap :deep(.node-dimmed .custom-node),
.workflow-canvas-wrap :deep(.node-dimmed .loop-container-node),
.workflow-canvas-wrap :deep(.node-dimmed .loop-start-node),
.workflow-canvas-wrap :deep(.node-dimmed .iteration-container-node),
.workflow-canvas-wrap :deep(.node-dimmed .iteration-start-node) {
  opacity: 0.6;
  transition: opacity 0.2s ease;
}

/* 配置气泡打开时：与选中节点相连的边高亮（加粗、主题色、轻微发光） */
.workflow-canvas-wrap :deep(.vue-flow__edge.edge-highlight path),
.workflow-canvas-wrap :deep(.edge-highlight path) {
  stroke: var(--el-color-primary) !important;
  stroke-width: 2.8 !important;
  filter: drop-shadow(0 0 4px rgba(0, 181, 120, 0.4));
  transition: stroke 0.2s ease, stroke-width 0.2s ease;
}

/* 选中连线时的样式，便于识别可删除（Vue Flow 边路径类名为 .vue-flow__edge-path） */
.workflow-canvas-wrap :deep(.vue-flow__edge.selected .vue-flow__edge-path),
.workflow-canvas-wrap :deep(.vue-flow__edge.selected path) {
  stroke: var(--el-color-primary) !important;
  stroke-width: 2.5 !important;
}
.workflow-canvas-wrap :deep(.vue-flow__edge.selected) {
  filter: drop-shadow(0 0 6px rgba(64, 158, 255, 0.55));
}

@keyframes pulse-edge {
  50% {
    opacity: 0.85;
  }
}

/* 运行中：数据流动效（光点沿管线流动） */
.workflow-canvas-wrap.is-running :deep(.edge-data-packet path) {
  stroke-dasharray: 12 8;
  stroke: #3b82f6;
  stroke-width: 2.5;
  animation: edge-dash-flow 0.6s linear infinite;
  filter: drop-shadow(0 0 4px rgba(59, 130, 246, 0.5));
}

@keyframes edge-dash-flow {
  from { stroke-dashoffset: 0; }
  to { stroke-dashoffset: -20; }
}

/* 焦点环应用在内部实际节点根元素上，与节点视觉大小一致（避免 Vue Flow 包装器尺寸与内容不一致） */
.workflow-canvas-wrap :deep(.node-focus .custom-node),
.workflow-canvas-wrap :deep(.node-focus .loop-container-node),
.workflow-canvas-wrap :deep(.node-focus .loop-start-node),
.workflow-canvas-wrap :deep(.node-focus .iteration-container-node),
.workflow-canvas-wrap :deep(.node-focus .iteration-start-node) {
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
