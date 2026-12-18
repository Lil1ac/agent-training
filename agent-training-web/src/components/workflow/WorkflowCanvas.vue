<template>
  <div
    class="workflow-canvas-wrap"
    :class="{
      'is-external-graph': isExternalGraph,
      'is-running': hasRunningExecution,
      'workbench-ports': workbenchView || (teachingTools && canConnectNodes)
    }"
  >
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
          :pattern-color="workbenchView ? 'var(--workbench-grid-dot)' : 'var(--student-border)'" />
        <Controls :show-interactive="!props.readOnly" />
        <template #edge-insertable="edge">
          <InsertEdge v-bind="edge" :editable="allowInsert" @choose="insertId = $event" />
        </template>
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
      <el-dialog :model-value="!!insertId" title="在连线上插入节点" width="min(530px,94vw)" append-to-body
        @close="insertId = ''">
        <p class="insert-description">插入后会保留原有变量。请检查下游需要使用哪一步的输出。分支和容器请先拖到空白处，再分别连线。</p>
        <div class="insert-options">
          <button v-for="kind in insertTypes" :key="kind" type="button" @click="chooseInsert(kind)">
            <b>{{ nodeGuide[kind]?.[0] }}</b><small>{{ nodeGuide[kind]?.[1] }}</small>
          </button>
        </div>
      </el-dialog>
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
import { practiceNodeWarning, usePracticeContext } from './composables/usePracticeContext'
import { toolLabel, toolMime, toolNames, nodeGuide } from './nodeGuide'
import { insertionPosition, makesCycle, splitConnection } from './insertion'
import InsertEdge from './InsertEdge.vue'
import LoopContainerNode from './nodes/loop/LoopContainerNode.vue'
import LoopStartNode from './nodes/loop-start/LoopStartNode.vue'
import IterationContainerNode from './nodes/iteration/IterationContainerNode.vue'
import IterationStartNode from './nodes/iteration-start/IterationStartNode.vue'
import { useTaskStore } from '@/stores/taskStore'
import { useWorkflowPermission } from '@/components/workflow/composables/useWorkflowPermission'
import { graphToVueFlow } from '@/utils/workflowTransformer'
import { getDefaultDataForType } from './nodes'
import { getDefaultLlmModel } from '@/config/defaultModel'
import { getStartNodeIdForNewLoop, getStartNodeIdForNewIteration, getChildNodeIds } from '@/components/workflow/nodes/shared/workflowLoop'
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
  /** 节点实验优先展示所选节点，首次测量后再定位，后续缩放交给学生。 */
  initialFocusNodeId?: string
  teachingTools?: boolean
  grading?: boolean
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
  /** 当前选中的节点，用于 zoom/pan 后重算悬浮检查器锚点 */
  selectedNode?: any
}>(), {
  readOnly: false,
  stepPolicy: undefined,
  currentStep: undefined,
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
    const focus = props.initialFocusNodeId
    if (focus && nodes.value.some(node => node.id === focus)) {
      focusNodeById(focus, true)
      return
    }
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
    const { nodes: n, edges: e } = graphToVueFlow(g)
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
        && (!r.sourceHandle || r.sourceHandle === (params.sourceHandle || 'source'))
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
  if (['end', 'answer', 'loop-end'].includes(sourceType) || ['start', 'loop-start', 'iteration-start'].includes(targetType)) {
    ElMessage.warning('开始节点不能接收入边，终点不能再连接下游')
    return
  }
  if (sourceNode?.parentNode !== targetNode?.parentNode) {
    ElMessage.warning('请在同一个容器内连线。容器的输入和输出请在参数面板选择')
    return
  }
  if (params.source === params.target || edges.value.some(e => e.source === params.source && e.target === params.target
    && (e.sourceHandle || 'source') === (params.sourceHandle || 'source'))) {
    ElMessage.warning('不能连接自身或重复连线')
    return
  }
  if (makesCycle(edges.value, params.source, params.target)) {
    ElMessage.warning('这条线会回到上游。需要重复执行时，请用循环节点设置每轮操作和退出条件。')
    return
  }
  // 连线只记录端点和出口，容器归属由两个节点共同确定。
  edges.value.push({
    ...params,
    id: edgeId,
    type: props.teachingTools && !sourceNode?.parentNode ? 'insertable' : 'default',
    class: 'edge-data-packet',
    zIndex: sourceNode?.parentNode ? 1002 : 0,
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

      // 容器入口只能随父节点一起删除。通过真实父节点关系处理任意合法节点 ID。
      if (nodeType === 'loop-start' || nodeType === 'iteration-start') {
        if (nodes.value.some(n => n.id === removedNode?.parentNode)) {
          ElMessage.warning('请删除整个容器，不能单独删除入口节点')
          return
        }
      }
      if (nodeType === 'loop' || nodeType === 'iteration') {
        const children = getChildNodeIds(change.id, nodes.value)
        const removed = new Set([change.id, ...children])
        children.forEach(id => taskStore.removeNode(id))
        nodes.value = nodes.value.filter(node => !removed.has(node.id))
        edges.value = edges.value.filter(edge => !removed.has(edge.source) && !removed.has(edge.target))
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

  // 同一工具拖到 Agent 是授予可选权限，拖到空白处则成为独立的固定调用节点。
  const tool = props.teachingTools ? event.dataTransfer.getData(toolMime) : ''
  if (tool && !Object.prototype.hasOwnProperty.call(toolNames, tool)) return
  const targetId = (event.target as Element)?.closest<HTMLElement>('.vue-flow__node')?.dataset.id
  const target = nodes.value.find(node => node.id === targetId)
  if (tool && target && !['loop','iteration'].includes(target.data?.type)) {
    attachTool(target.id, tool)
    return
  }
  const typeStr = tool ? '{"type":"tool"}' : event.dataTransfer.getData('application/vueflow')
  if (!typeStr) return

  let type: string
  try {
    type = JSON.parse(typeStr).type
  } catch { return }
  if (!type) return
  const wire = (event.target as Element)?.closest<HTMLElement>('[data-insert-edge]')?.dataset.insertEdge
  if (wire) {
    placeNode(type, { x: 0, y: 0 }, tool, wire)
    return
  }
  const { left, top } = (event.currentTarget as HTMLElement).getBoundingClientRect()
  placeNode(type, project({ x: event.clientX - left, y: event.clientY - top }), tool)
}

const practiceContext = usePracticeContext()
const insertId = ref('')
const insertTypes = computed(() => [
  'llm', 'agent', 'tool', 'template-transform', 'parameter-extractor', 'list-operator', 'variable-aggregator',
  'knowledge-retrieval', 'code', ...(!props.grading ? ['http-request','document-extractor'] : [])
].filter(type => canAddNode(type) && !practiceNodeWarning(type, practiceContext.value)))
const allowInsert = computed(() => !!(props.teachingTools && !taskStore.stepPolicy
  && canConnectNodes.value && canDeleteEdges.value && insertTypes.value.length))

function chooseInsert(type:string) {
  const wire = insertId.value
  insertId.value = ''
  if (wire) placeNode(type, { x: 0, y: 0 }, '', wire)
}

function placeNode(type:string, position:{x:number;y:number}, tool='', wire?:string) {
  if (isExternalGraph.value || props.readOnly) return
  const unavailable = practiceNodeWarning(type, practiceContext.value)
  if (!canAddNode(type) || unavailable) {
    ElMessage.warning(unavailable || '本步骤不允许添加该节点')
    return
  }

  if (type === 'start' && nodes.value.some(node => node.data?.type === 'start')) {
    ElMessage.warning('只需一个用户输入节点。要接收更多字段，请选中已有节点添加输入。')
    return
  }
  const extra = type === 'loop' || type === 'iteration' ? 2 : 1
  if (props.grading && nodes.value.length + extra > 10) {
    ElMessage.warning('自动判题最多支持 10 个节点，循环或迭代的内部起点也占一个位置。请先合并或删除不需要的步骤。')
    return
  }
  const edge = wire ? edges.value.find(e => e.id === wire) : undefined
  if (wire && (!edge || !allowInsert.value || !insertTypes.value.includes(type))) {
    ElMessage.warning('该节点需要单独连线。请先拖到空白处，再连接各个出口。')
    return
  }
  const loopContainer = edge ? null : findLoopContainerAtPosition(position)
  const iterationContainer = edge ? null : findIterationContainerAtPosition(position)
  // 单轮回答和结束输出都属于终点。容器内的节点结束本轮后，流程回到容器本身。
  if (['end', 'answer'].includes(type) && nodes.value.some(n => ['end', 'answer'].includes(n.data?.type))) {
    ElMessage.warning('结束和回答节点只能选一个，请先移除现有终点')
    return
  }
  if ((loopContainer || iterationContainer) && ['start', 'end', 'answer', 'loop', 'iteration'].includes(type)) {
    ElMessage.warning('开始、结束、回答、循环和迭代节点只能放在最外层')
    return
  }
  if ((!loopContainer || iterationContainer) && ['assigner', 'loop-end'].includes(type)) {
    ElMessage.warning('请将该节点拖入循环容器')
    return
  }

  // 拖入循环节点：创建循环容器 + loop-start 子节点
  if (type === 'loop') {
    const loopId = resolveNodeIdForStep('loop') ?? generateId()
    const loopStartId = getStartNodeIdForNewLoop(loopId)
    const loopData = getDefaultDataForType('loop')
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
  if (type === 'iteration') {
    const iterationId = resolveNodeIdForStep('iteration') ?? generateId()
    const iterStartId = getStartNodeIdForNewIteration(iterationId)
    const iterData = getDefaultDataForType('iteration')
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

  // 普通节点使用容器局部坐标。

  const preferredId = resolveNodeIdForStep(type)
  const data: Record<string, any> = {
    ...getDefaultDataForType(type),
    originalType: type,
    isNew: true
  }

  if (tool) {
    data.tool = tool
    data.title = toolLabel(tool)
    data.arguments = {}
  }
  if (['agent', 'parameter-extractor', 'question-classifier'].includes(type)) {
    data.model = { ...getDefaultLlmModel(), mode: 'chat', completion_params: { max_tokens: 1024 } }
  }

  const newNode: Record<string, any> = {
    id: preferredId ?? generateId(),
    type: 'custom',
    data
  }

  const parent = iterationContainer ?? loopContainer
  if (parent) {
    newNode.position = { x: position.x - parent.position.x, y: position.y - parent.position.y }
    newNode.parentNode = parent.id
    newNode.zIndex = 1002
  } else {
    newNode.position = position
  }

  if (edge) {
    const boxes = nodes.value.filter(n=>!n.parentNode).map(n=>({
      id:n.id, ...n.position,
      width:n.dimensions?.width || parseFloat(n.style?.width) || 240,
      height:n.dimensions?.height || parseFloat(n.style?.height) || 140,
      locked:!canMoveNodes.value || n.draggable === false || !!taskStore.graphConfig?.nodes?.[n.id]?.lockPosition
    }))
    const layout = insertionPosition(boxes, edge, 240)
    if (!layout) return
    newNode.position = layout.position
    // 同一帧内完成移位、增点和换线，便于整体撤销。分支出口只传给前一段连线。
    for (const move of layout.moves) {
      const node = nodes.value.find(n=>n.id === move.id)
      node.position = move.position
      taskStore.recordChange(move.id, 'position', move.position)
    }
    edges.value = edges.value.filter(e=>e.id !== wire)
  }
  nodes.value.push(newNode)
  taskStore.addNode(newNode)
  if (edge) {
    for (const link of splitConnection(edge, newNode.id)) onConnect(link)
    nextTick(() => {
      emit('node-select', newNode)
      void fitView({padding:0.1,maxZoom:1.2,duration:250})
    })
    ElMessage.success({ message: '已插入节点。原有变量引用保留，请检查下游输入。', grouping: true })
  }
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

// 只有加载新图时才从快照恢复连线。字段编辑（包括删除分类）不能把已删出口重新写回当前画布。
watch(
  () => taskStore.originalGraph,
  () => {
    if (isExternalGraph.value) return
    const newGraph = taskStore.originalGraph
    if (newGraph) {
      const { nodes: newNodes, edges: newEdges } = graphToVueFlow(newGraph)
      if (props.grading && nodes.value.length !== newNodes.length) initialViewFitted = false
      const existingIds = new Set(newNodes.map((n: any) => n.id))
      const added = (taskStore.addedNodes || []).filter((n: any) => n?.id && !existingIds.has(n.id))
      const mergedNodes = [...newNodes, ...added]
      nodes.value = mergeExecutionIntoNodes(mergedNodes, props.nodeExecutionByNodeId)
      edges.value = props.teachingTools ? newEdges.map(edge =>
        mergedNodes.find(n => n.id === edge.source)?.parentNode ? edge : { ...edge, type: 'insertable' }
      ) : newEdges
    } else {
      nodes.value = []
      edges.value = []
    }
  },
  { immediate: true }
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
function focusNodeById(nodeId: string, initial = false) {
  const node = nodes.value.find((n: any) => n.id === nodeId)
  if (!node) return
  const container = ['loop','iteration'].includes(node.data?.type)
  fitView({ nodes: [nodeId], duration: initial ? 0 : 400, padding: container ? 0.08 : initial ? 0.45 : 0.8, maxZoom: 1.2 })
  nextTick(() => {
    emit('node-select', node)
    const rect = computeNodeScreenRect(node)
    if (rect) emit('inspector-anchor', rect)
  })
}

function attachTool(id: string, tool: string) {
  if (!props.teachingTools || props.readOnly || isExternalGraph.value || !Object.prototype.hasOwnProperty.call(toolNames, tool)) return
  const agent = nodes.value.find(node => node.id === id && node.data?.type === 'agent')
  if (!agent) return ElMessage.info('请把工具拖到智能体节点上，或拖到空白区域单独调用')
  const current = taskStore.changedData[id]?.['data.tools'] ?? agent.data.tools ?? []
  if (current.includes(tool)) return ElMessage.info('该智能体已经可以使用这个工具')
  if (current.length >= 8) return ElMessage.warning('每个智能体最多可选 8 个工具')
  const tools = [...current, tool]
  taskStore.recordChange(id, 'data.tools', tools)
  agent.data.tools = tools
  emit('node-select', { ...agent, data: { ...agent.data, tools } })
  ElMessage.success('已允许智能体使用' + toolLabel(tool))
}
function fitToViewport() {
  return fitView({ padding: 0.1, maxZoom: 1.2, duration: 240 })
}
// 单击添加也走拖放的权限、容器和节点上限检查。先找一处不覆盖已有节点的位置。
function insertInView(type:string) {
  if (!canvasEl.value || props.readOnly || isExternalGraph.value) return
  const selected = props.selectedNode
  const id = selected?.parentNode || selected?.parentId || selected?.id
  const container = nodes.value.find(n => n.id === id && ['custom-loop','custom-iteration'].includes(n.type))
  const inBody = container && !['loop','iteration','start','end','answer'].includes(type)
  const width = ['loop','iteration'].includes(type)?800:245
  const height = width===800 ? 300 : 118
  const center = project({x:canvasEl.value.clientWidth/2,y:canvasEl.value.clientHeight/2})
  const anchor=nodes.value.find(n=>n.id===id&&!n.parentNode&&!n.parentId) || (nodes.value.length===1?nodes.value[0]:null)
  let point = anchor ? {x:anchor.position.x+(anchor.dimensions?.width||250)+85,y:anchor.position.y} :
    {x:center.x-width/2,y:center.y-height/2}
  if(inBody){
    const count=nodes.value.filter(n=>n.parentNode===id||n.parentId===id).length
    point={x:container.position.x+Math.min(150+Math.max(0,count-1)*260, (parseFloat(container.style?.width)||380)-70),
           y:container.position.y+85}
  } else {
    const boxes=nodes.value.filter(n=>!n.parentNode&&!n.parentId).map(n=>({
      x:n.position.x,y:n.position.y,w:n.dimensions?.width||parseFloat(n.style?.width)||n.width||250,
      h:n.dimensions?.height||parseFloat(n.style?.height)||n.height||110
    }))
    search: for(let radius=0;radius<=boxes.length+2;radius++){
      for(let x=-radius;x<=radius;x++)for(let y=-radius;y<=radius;y++){
        if(Math.max(Math.abs(x),Math.abs(y))!==radius)continue
        const at={x:point.x+x*(width+36),y:point.y+y*(height+45)}
        if(boxes.every(b=>at.x+width+22<b.x||b.x+b.w+22<at.x||at.y+height+22<b.y||b.y+b.h+22<at.y)){
          point=at
          break search
        }
      }
    }
  }
  const size=nodes.value.length
  placeNode(type,point)
  const inserted=nodes.value[size]
  if(inserted)nextTick(()=>focusNodeById(inserted.id))
}
defineExpose({ focusNodeById, attachTool, fitToViewport, insertInView })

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
  if (event.key.toLowerCase() === 'f' && !event.ctrlKey && !event.metaKey && !event.altKey
      && !(event.target as HTMLElement)?.closest('input,textarea,[contenteditable=true]')) {
    event.preventDefault()
    void fitToViewport()
    return
  }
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
/* 节点实验、实训工作台和教师题库共用端口样式。拖线时目标入口也要保持可见。 */
/* 端口中心贴在卡片边缘，额外命中面积由伪元素提供，不改变连线的锚点。 */
.workbench-ports :deep(.custom-node .vue-flow__handle) {
  opacity: 1;
  box-sizing: border-box;
  width: 9px;
  height: 9px;
  border: 2px solid var(--workbench-connector);
  border-radius: 50%;
  background: var(--student-surface);
  box-shadow: none;
}
.workbench-ports :deep(.custom-node .vue-flow__handle::before) {
  content: '';
  position: absolute;
  inset: -6px;
}
.workbench-ports :deep(.custom-node .custom-target-handle) { left: 0; }
.workbench-ports :deep(.custom-node .custom-source-handle) { right: 0; transform: translate(50%, -50%); }
.workbench-ports :deep(.custom-node .custom-source-handle .plus-icon) { display: none; }
.workbench-ports :deep(.custom-node:hover .vue-flow__handle),
.workbench-ports :deep(.custom-node.is-selected .vue-flow__handle) { border-color: var(--student-accent); }

.insert-description { color:var(--student-muted); font-size:13px; line-height:1.7; }
.insert-options { display:grid; grid-template-columns: repeat(auto-fit,minmax(190px,1fr)); gap:10px; margin-top:14px; }
.insert-options button { text-align:left; border:1px solid var(--student-border); border-radius:8px;
  background:var(--student-surface); color:var(--student-text); cursor:pointer; padding:12px; }
.insert-options button:hover { background:var(--practice-paper); border-color:var(--practice-accent); }
.insert-options small { display:block; margin-top:5px; color:var(--student-muted); }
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
