<template>
  <div
    class="loop-container-node group-container-node" style="--group-ink: var(--node-type-loop)"
    @mouseleave="showMenu = false"
    :class="{
      'is-selected': selected,
      'has-execution': !!data.executionStep,
      'execution-running': isRunning,
      'execution-success': isSuccess,
      'execution-failed': isFailed
    }"
  >
    <Handle id="target" type="target" :position="Position.Left" class="loop-handle loop-target-handle group-handle group-target-handle" />
    <div class="loop-header group-header">
      <div class="loop-header-left group-header-left">
        <span class="loop-icon group-icon">∞</span>
        <span class="loop-title group-title">{{ data.title || '循环' }}</span>
      </div>
      <div class="loop-header-right group-header-right">
        <template v-if="data.executionStep">
          <span class="exec-badge" :class="execBadgeClass">
            <el-icon v-if="!isRunning && isFailed" class="exec-badge-icon"><CircleClose /></el-icon>
            <el-icon v-else-if="isSuccess" class="exec-badge-icon"><CircleCheck /></el-icon>
            <span class="exec-badge-text">{{ execLabel }}</span>
          </span>
        </template>
        <span v-if="isBreakpoint" class="loop-breakpoint-dot group-breakpoint-dot" title="断点" />
        <div v-if="canDelete" class="loop-actions group-actions">
          <button type="button" class="group-more-btn nodrag" aria-label="节点操作" :aria-expanded="showMenu" @click.stop="toggleMenu"><el-icon><MoreFilled /></el-icon></button>
          <div v-if="showMenu" class="loop-action-menu group-action-menu" @click.stop>
            <button type="button" class="menu-item delete nodrag" @click="onDelete">
              <el-icon><Delete /></el-icon>
              <span>删除整个循环</span>
            </button>
          </div>
        </div>
      </div>
    </div>
    <!-- body 区域留给 Vue Flow 渲染子节点 -->
    <Handle id="source" type="source" :position="Position.Right" class="loop-handle loop-source-handle group-handle group-source-handle">
      <el-icon class="plus-icon"><Plus /></el-icon>
    </Handle>
    <!-- 右下角拉伸手柄 -->
    <div
      v-if="canResize"
      class="loop-resize-handle group-resize-handle"
      title="拖拽调整大小"
      @mousedown.prevent="onResizeStart"
    />
  </div>
</template>

<script setup lang="ts">
import { traceStatusLabel } from '@/utils/executionTraceFormat'
import { computed, ref, onUnmounted } from 'vue'
import { Handle, Position, useVueFlow } from '@vue-flow/core'
import { Plus, MoreFilled, Delete, CircleCheck, CircleClose } from '@element-plus/icons-vue'
import { useTaskStore } from '@/stores/taskStore'
import { getChildNodeIdsForLoop, getEdgeIdsConnectedToNodes } from '@/components/workflow/nodes/shared/workflowLoop'

const MIN_WIDTH = 320
const MIN_HEIGHT = 200

const props = withDefaults(
  defineProps<{
    id: string
    data: any
    selected: boolean
    breakpointNodeIds?: string[]
    /** 是否允许删除（由画布根据步骤策略等传入） */
    canDelete?: boolean
    canResize?: boolean
  }>(),
  { breakpointNodeIds: () => [], canDelete: true, canResize: true }
)

const { getNodes, getEdges, removeNodes, removeEdges, updateNode } = useVueFlow()
const taskStore = useTaskStore()
const showMenu = ref(false)

let resizeStart = { x: 0, y: 0, w: 0, h: 0 }

function onResizeStart(e: MouseEvent) {
  e.stopPropagation()
  const node = getNodes.value.find((n: any) => n.id === props.id)
  if (!node) return
  const style = (node.style || {}) as Record<string, string>
  const w = typeof style.width === 'string' ? parseFloat(style.width) || 800 : 800
  const h = typeof style.height === 'string' ? parseFloat(style.height) || 300 : 300
  resizeStart = { x: e.clientX, y: e.clientY, w, h }
  document.addEventListener('mousemove', onResizeMove)
  document.addEventListener('mouseup', onResizeEnd)
}

function onResizeMove(e: MouseEvent) {
  const dx = e.clientX - resizeStart.x
  const dy = e.clientY - resizeStart.y
  const newW = Math.max(MIN_WIDTH, Math.round(resizeStart.w + dx))
  const newH = Math.max(MIN_HEIGHT, Math.round(resizeStart.h + dy))
  const node = getNodes.value.find((n: any) => n.id === props.id)
  const prevStyle = (node?.style || {}) as Record<string, string>
  updateNode(props.id, {
    style: {
      ...prevStyle,
      width: `${newW}px`,
      height: `${newH}px`
    }
  })
}

function onResizeEnd() {
  document.removeEventListener('mousemove', onResizeMove)
  document.removeEventListener('mouseup', onResizeEnd)
  taskStore.setSkipNextNodeSelect(true)
  // 将拉伸后的宽高写入 store，保存时才能持久化
  const node = getNodes.value.find((n: any) => n.id === props.id)
  if (node?.style && typeof node.style === 'object') {
    const style = node.style as Record<string, string | number>
    const w = typeof style.width === 'string' ? parseFloat(style.width) : style.width
    const h = typeof style.height === 'string' ? parseFloat(style.height) : style.height
    if (Number.isFinite(w)) taskStore.recordChange(props.id, 'width', Math.round(w))
    if (Number.isFinite(h)) taskStore.recordChange(props.id, 'height', Math.round(h))
  }
}

onUnmounted(() => {
  document.removeEventListener('mousemove', onResizeMove)
  document.removeEventListener('mouseup', onResizeEnd)
})

const toggleMenu = () => {
  showMenu.value = !showMenu.value
}

/** 删除整个循环：使用公共 loop 逻辑移除容器、子节点及相关边 */
const onDelete = () => {
  const loopId = props.id
  const childIds = getChildNodeIdsForLoop(loopId, getNodes.value)
  const idsToRemove = [loopId, ...childIds]
  const edgeIdsToRemove = getEdgeIdsConnectedToNodes(idsToRemove, getEdges.value)
  removeNodes(idsToRemove)
  removeEdges(edgeIdsToRemove)
  idsToRemove.forEach((id: string) => taskStore.removeNode(id))
  showMenu.value = false
}

const isBreakpoint = computed(() => (props.breakpointNodeIds || []).includes(props.id))
const step = computed(() => props.data?.executionStep)
const isRunning = computed(() => step.value?.event === 'node_started')
const isSuccess = computed(() => {
  const s = String(step.value?.status || '').toUpperCase()
  return s === 'SUCCEEDED' || s === 'SUCCESS' || s === 'COMPLETED'
})
const isFailed = computed(() => {
  const s = String(step.value?.status || '').toUpperCase()
  return s === 'FAILED' || s === 'ERROR'
})
const execBadgeClass = computed(() => {
  if (isRunning.value) return 'exec-badge--running'
  if (isFailed.value) return 'exec-badge--failed'
  return isSuccess.value ? 'exec-badge--success' : 'exec-badge--neutral'
})
const execLabel = computed(() => {
  if (isRunning.value) return '运行中...'
  if (isFailed.value) return '失败'
  return isSuccess.value ? '完成' : traceStatusLabel(step.value?.status || 'UNKNOWN')
})
</script>

<style scoped src="../shared/container-node.css"></style>
