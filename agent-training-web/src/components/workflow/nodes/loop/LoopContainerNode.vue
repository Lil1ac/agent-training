<template>
  <div
    class="loop-container-node"
    @mouseleave="showMenu = false"
    :class="{
      'is-selected': selected,
      'has-execution': !!data.executionStep,
      'execution-running': isRunning,
      'execution-success': isSuccess,
      'execution-failed': isFailed
    }"
  >
    <Handle id="target" type="target" :position="Position.Left" class="loop-handle loop-target-handle" />
    <div class="loop-header">
      <div class="loop-header-left">
        <span class="loop-icon">∞</span>
        <span class="loop-title">{{ data.title || '循环' }}</span>
      </div>
      <div class="loop-header-right">
        <template v-if="data.executionStep">
          <span class="exec-badge" :class="execBadgeClass">
            <el-icon v-if="!isRunning && isFailed" class="exec-badge-icon"><CircleClose /></el-icon>
            <el-icon v-else-if="!isRunning" class="exec-badge-icon"><CircleCheck /></el-icon>
            <span class="exec-badge-text">{{ execLabel }}</span>
          </span>
        </template>
        <span v-if="isBreakpoint" class="loop-breakpoint-dot" title="断点" />
        <div v-if="canDelete" class="loop-actions">
          <el-icon class="loop-more-btn" @click.stop="toggleMenu"><MoreFilled /></el-icon>
          <div v-if="showMenu" class="loop-action-menu" @click.stop>
            <div class="menu-item delete" @click="onDelete">
              <el-icon><Delete /></el-icon>
              <span>删除整个循环</span>
            </div>
          </div>
        </div>
      </div>
    </div>
    <!-- body 区域留给 Vue Flow 渲染子节点 -->
    <Handle id="source" type="source" :position="Position.Right" class="loop-handle loop-source-handle">
      <el-icon class="plus-icon"><Plus /></el-icon>
    </Handle>
    <!-- 右下角拉伸手柄 -->
    <div
      class="loop-resize-handle"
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
import { getChildNodeIdsForLoop, getEdgeIdsConnectedToNodes } from '@/composables/useWorkflowLoop'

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
  }>(),
  { breakpointNodeIds: () => [], canDelete: true }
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
  if (node?.style) {
    const w = typeof node.style.width === 'string' ? parseFloat(node.style.width) : node.style.width
    const h = typeof node.style.height === 'string' ? parseFloat(node.style.height) : node.style.height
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
.loop-container-node {
  width: 100%;
  height: 100%;
  border: 1.5px solid #e0e7ff;
  border-radius: 16px;
  background: #f4f6fb;
  box-sizing: border-box;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.05);
  overflow: visible;
  position: relative;
}

.loop-container-node.is-selected {
  border-color: #3b82f6;
  box-shadow: 0 0 0 2px rgba(59, 130, 246, 0.3);
}

.loop-container-node.execution-running {
  border-color: #93c5fd;
  box-shadow: 0 0 0 1.5px rgba(59, 130, 246, 0.3);
}
.loop-container-node.execution-success {
  border-color: #86efac;
}
.loop-container-node.execution-failed {
  border-color: #fca5a5;
}

.loop-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 40px;
  padding: 0 14px;
  background: linear-gradient(135deg, #2970FF 0%, #1C64F2 100%);
  border-radius: 14px 14px 0 0;
}

.loop-header-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.loop-icon {
  font-size: 18px;
  color: rgba(255, 255, 255, 0.95);
  line-height: 1;
  font-weight: 300;
}

.loop-title {
  font-size: 14px;
  font-weight: 600;
  color: #fff;
}

.loop-header-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

.loop-actions {
  position: relative;
  display: flex;
  align-items: center;
}

.loop-more-btn {
  padding: 4px;
  border-radius: 4px;
  color: rgba(255, 255, 255, 0.85);
  cursor: pointer;
  transition: all 0.2s;
  opacity: 0;
}

.loop-container-node:hover .loop-more-btn,
.loop-container-node.is-selected .loop-more-btn {
  opacity: 1;
}

.loop-more-btn:hover {
  background: rgba(255, 255, 255, 0.2);
  color: #fff;
}

.loop-action-menu {
  position: absolute;
  top: 100%;
  right: 0;
  margin-top: 4px;
  background: white;
  border: 1px solid #e2e8f0;
  box-shadow: 0 4px 6px -1px rgba(0, 0, 0, 0.1);
  border-radius: 6px;
  padding: 4px;
  min-width: 120px;
  z-index: 20;
}

.loop-action-menu .menu-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 8px;
  font-size: 12px;
  color: #475569;
  cursor: pointer;
  border-radius: 4px;
}

.loop-action-menu .menu-item:hover {
  background: #f1f5f9;
}

.loop-action-menu .menu-item.delete:hover {
  color: #dc2626;
  background: #fef2f2;
}

.exec-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 4px;
  color: #fff;
}
.exec-badge-icon {
  font-size: 12px;
  flex-shrink: 0;
}
.exec-badge-text {
  letter-spacing: 0.01em;
}
.exec-badge--running { background: rgba(255, 255, 255, 0.25); }
.exec-badge--success { background: rgba(34, 197, 94, 0.6); }
.exec-badge--failed  { background: rgba(239, 68, 68, 0.6); }

.loop-breakpoint-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #dc2626;
  flex-shrink: 0;
}

/* Handles */
.loop-handle {
  opacity: 0;
  transition: opacity 0.2s;
}
.loop-container-node:hover .loop-handle,
.loop-container-node.is-selected .loop-handle {
  opacity: 1;
}

.loop-target-handle {
  width: 10px;
  height: 10px;
  background: #cbd5e1;
  left: -5px;
  border: 2px solid white;
}

.loop-source-handle {
  width: 16px;
  height: 16px;
  background: #22c55e;
  border: 2px solid #ffffff;
  border-radius: 50%;
  right: -8px;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 2px 4px rgba(34, 197, 94, 0.3);
  z-index: 10;
}

.plus-icon {
  color: white;
  font-size: 10px;
}

.loop-resize-handle {
  position: absolute;
  right: 0;
  bottom: 0;
  width: 16px;
  height: 16px;
  cursor: nwse-resize;
  z-index: 5;
}
.loop-resize-handle::after {
  content: '';
  position: absolute;
  right: 4px;
  bottom: 4px;
  width: 8px;
  height: 8px;
  border-right: 2px solid #94a3b8;
  border-bottom: 2px solid #94a3b8;
  border-radius: 0 0 2px 0;
  opacity: 0.7;
}
.loop-container-node:hover .loop-resize-handle::after,
.loop-container-node.is-selected .loop-resize-handle::after {
  opacity: 1;
  border-color: #64748b;
}
</style>
