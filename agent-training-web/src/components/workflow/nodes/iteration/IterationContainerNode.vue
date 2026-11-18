<template>
  <div
    class="iteration-container-node"
    @mouseleave="showMenu = false"
    :class="{
      'is-selected': selected,
      'has-execution': !!data.executionStep,
      'execution-running': isRunning,
      'execution-success': isSuccess,
      'execution-failed': isFailed
    }"
  >
    <Handle id="target" type="target" :position="Position.Left" class="iteration-handle iteration-target-handle" />
    <div class="iteration-header">
      <div class="iteration-header-left">
        <span class="iteration-icon">⟳</span>
        <span class="iteration-title">{{ data.title || '迭代' }}</span>
      </div>
      <div class="iteration-header-right">
        <template v-if="data.executionStep">
          <span class="exec-badge" :class="execBadgeClass">
            <el-icon v-if="!isRunning && isFailed" class="exec-badge-icon"><CircleClose /></el-icon>
            <el-icon v-else-if="!isRunning" class="exec-badge-icon"><CircleCheck /></el-icon>
            <span class="exec-badge-text">{{ execLabel }}</span>
          </span>
        </template>
        <span v-if="isBreakpoint" class="iteration-breakpoint-dot" title="断点" />
        <div v-if="canDelete" class="iteration-actions">
          <el-icon class="iteration-more-btn" @click.stop="toggleMenu"><MoreFilled /></el-icon>
          <div v-if="showMenu" class="iteration-action-menu" @click.stop>
            <div class="menu-item delete" @click="onDelete">
              <el-icon><Delete /></el-icon>
              <span>删除整个迭代</span>
            </div>
          </div>
        </div>
      </div>
    </div>
    <Handle id="source" type="source" :position="Position.Right" class="iteration-handle iteration-source-handle">
      <el-icon class="plus-icon"><Plus /></el-icon>
    </Handle>
    <div
      v-if="canResize"
      class="iteration-resize-handle"
      title="拖拽调整大小"
      @mousedown.prevent="onResizeStart"
    />
  </div>
</template>

<script setup lang="ts">
import { computed, ref, onUnmounted } from 'vue'
import { Handle, Position, useVueFlow } from '@vue-flow/core'
import { Plus, MoreFilled, Delete, CircleCheck, CircleClose } from '@element-plus/icons-vue'
import { useTaskStore } from '@/stores/taskStore'
import { getChildNodeIdsForIteration, getEdgeIdsConnectedToNodes } from '@/components/workflow/nodes/shared/workflowLoop'

const MIN_WIDTH = 280
const MIN_HEIGHT = 160

const props = withDefaults(
  defineProps<{
    id: string
    data: any
    selected: boolean
    breakpointNodeIds?: string[]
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
  const w = typeof style.width === 'string' ? parseFloat(style.width) || 386 : 386
  const h = typeof style.height === 'string' ? parseFloat(style.height) || 175 : 175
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
  if (node?.style) {
    const style = (node.style || {}) as Record<string, string | number>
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

const onDelete = () => {
  const iterationId = props.id
  const childIds = getChildNodeIdsForIteration(iterationId, getNodes.value)
  const idsToRemove = [iterationId, ...childIds]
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
  return s === 'FAILED' || s === 'ERROR' || s === 'STOPPED'
})
const execBadgeClass = computed(() => {
  if (isRunning.value) return 'exec-badge--running'
  if (isFailed.value) return 'exec-badge--failed'
  return 'exec-badge--success'
})
const execLabel = computed(() => {
  if (isRunning.value) return '运行中...'
  if (isFailed.value) return '失败'
  return '完成'
})
</script>

<style scoped>
/* 与 CustomNode 统一：毛玻璃容器 + 类型色左侧条 + 浅色渐变头部 */
.iteration-container-node {
  width: 100%;
  height: 100%;
  border: 1px solid var(--card-border);
  border-radius: 14px;
  background: color-mix(in srgb, var(--card-bg) 72%, transparent);
  backdrop-filter: blur(12px);
  -webkit-backdrop-filter: blur(12px);
  box-sizing: border-box;
  box-shadow: var(--card-shadow);
  overflow: visible;
  position: relative;
  transition: all 0.25s cubic-bezier(0.4, 0, 0.2, 1);
}

.iteration-container-node:hover {
  box-shadow: var(--card-shadow-hover);
}

.iteration-container-node.is-selected {
  border-color: color-mix(in srgb, var(--node-type-iteration) 50%, var(--card-border));
  box-shadow:
    0 8px 16px -2px rgba(0, 0, 0, 0.08),
    0 0 0 2px color-mix(in srgb, var(--node-type-iteration) 25%, transparent),
    0 0 20px -4px color-mix(in srgb, var(--node-type-iteration) 20%, transparent);
}

.iteration-container-node.has-execution {
  border-bottom-width: 3px;
}
.iteration-container-node.execution-running {
  border-bottom-color: #3b82f6;
  box-shadow: 0 0 0 1px rgba(59, 130, 246, 0.35), 0 4px 6px -1px rgba(0, 0, 0, 0.1);
}
.iteration-container-node.execution-success {
  border-bottom-color: #22c55e;
  box-shadow: 0 0 0 1px rgba(34, 197, 94, 0.25), 0 4px 6px -1px rgba(0, 0, 0, 0.1);
}
.iteration-container-node.execution-failed {
  border-bottom-color: #ef4444;
  box-shadow: 0 0 0 1px rgba(239, 68, 68, 0.25), 0 4px 6px -1px rgba(0, 0, 0, 0.1);
}

.iteration-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 38px;
  padding: 10px 14px;
  background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-iteration) 10%, var(--card-bg)), color-mix(in srgb, var(--node-type-iteration) 6%, var(--card-bg)));
  border-left: 3px solid var(--node-type-iteration);
  border-bottom: 1px solid var(--card-border);
  border-radius: 14px 14px 0 0;
  box-shadow: 0 0 12px -2px color-mix(in srgb, var(--node-type-iteration) 35%, transparent);
}

.iteration-header-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.iteration-icon {
  font-size: 16px;
  line-height: 1;
  padding: 4px;
  border-radius: 6px;
  background: color-mix(in srgb, var(--card-bg) 60%, transparent);
  color: var(--node-type-iteration);
}

.iteration-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-color);
  flex: 1;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.iteration-header-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

.iteration-actions {
  position: relative;
  display: flex;
  align-items: center;
}

.iteration-more-btn {
  padding: 4px;
  border-radius: 6px;
  color: var(--text-color-secondary);
  cursor: pointer;
  transition: all 0.2s;
  opacity: 0;
}

.iteration-container-node:hover .iteration-more-btn,
.iteration-container-node.is-selected .iteration-more-btn {
  opacity: 1;
}

.iteration-more-btn:hover {
  background: color-mix(in srgb, var(--node-type-iteration) 12%, transparent);
  color: var(--node-type-iteration);
}

.iteration-action-menu {
  position: absolute;
  top: 100%;
  right: 0;
  margin-top: 4px;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  box-shadow: 0 4px 12px -2px rgba(0, 0, 0, 0.12);
  border-radius: 8px;
  padding: 4px;
  min-width: 140px;
  z-index: 20;
}

.iteration-action-menu .menu-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  font-size: 12px;
  color: var(--text-color-secondary);
  cursor: pointer;
  border-radius: 6px;
}

.iteration-action-menu .menu-item:hover {
  background: var(--el-fill-color-light);
}

.iteration-action-menu .menu-item.delete:hover {
  color: #dc2626;
  background: color-mix(in srgb, #ef4444 12%, transparent);
}

.exec-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  font-weight: 600;
  padding: 3px 8px;
  border-radius: 6px;
  color: #fff;
}
.exec-badge-icon {
  font-size: 12px;
  flex-shrink: 0;
}
.exec-badge-text {
  letter-spacing: 0.02em;
}
.exec-badge--running { background: rgba(59, 130, 246, 0.75); }
.exec-badge--success { background: rgba(34, 197, 94, 0.85); }
.exec-badge--failed  { background: rgba(239, 68, 68, 0.85); }

.iteration-breakpoint-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #dc2626;
  flex-shrink: 0;
}

.iteration-handle {
  opacity: 0;
  transition: opacity 0.2s;
}
.iteration-container-node:hover .iteration-handle,
.iteration-container-node.is-selected .iteration-handle {
  opacity: 1;
}

.iteration-target-handle {
  width: 10px;
  height: 10px;
  background: color-mix(in srgb, var(--node-type-iteration) 40%, var(--el-border-color));
  left: -5px;
  border: 2px solid var(--card-bg);
  border-radius: 2px;
}

.iteration-source-handle {
  width: 14px;
  height: 14px;
  background: var(--node-type-iteration);
  border: 2px solid var(--card-bg);
  border-radius: 50%;
  right: -7px;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 2px 6px color-mix(in srgb, var(--node-type-iteration) 35%, transparent);
  z-index: 10;
}

.plus-icon {
  color: var(--card-bg);
  font-size: 10px;
}

.iteration-resize-handle {
  position: absolute;
  right: 0;
  bottom: 0;
  width: 18px;
  height: 18px;
  cursor: nwse-resize;
  z-index: 5;
}
.iteration-resize-handle::after {
  content: '';
  position: absolute;
  right: 5px;
  bottom: 5px;
  width: 6px;
  height: 6px;
  border-right: 2px solid var(--el-border-color-darker);
  border-bottom: 2px solid var(--el-border-color-darker);
  border-radius: 0 0 2px 0;
  opacity: 0.6;
}
.iteration-container-node:hover .iteration-resize-handle::after,
.iteration-container-node.is-selected .iteration-resize-handle::after {
  opacity: 1;
  border-color: var(--text-color-secondary);
}
</style>
