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
      v-if="canResize"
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
.loop-container-node {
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

.loop-container-node:hover {
  box-shadow: var(--card-shadow-hover);
}

.loop-container-node.is-selected {
  border-color: color-mix(in srgb, var(--node-type-loop) 50%, var(--card-border));
  box-shadow:
    0 8px 16px -2px rgba(0, 0, 0, 0.08),
    0 0 0 2px color-mix(in srgb, var(--node-type-loop) 25%, transparent),
    0 0 20px -4px color-mix(in srgb, var(--node-type-loop) 20%, transparent);
}

.loop-container-node.has-execution {
  border-bottom-width: 3px;
}
.loop-container-node.execution-running {
  border-bottom-color: #3b82f6;
  box-shadow: 0 0 0 1px rgba(59, 130, 246, 0.35), 0 4px 6px -1px rgba(0, 0, 0, 0.1);
}
.loop-container-node.execution-success {
  border-bottom-color: #22c55e;
  box-shadow: 0 0 0 1px rgba(34, 197, 94, 0.25), 0 4px 6px -1px rgba(0, 0, 0, 0.1);
}
.loop-container-node.execution-failed {
  border-bottom-color: #ef4444;
  box-shadow: 0 0 0 1px rgba(239, 68, 68, 0.25), 0 4px 6px -1px rgba(0, 0, 0, 0.1);
}

.loop-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 38px;
  padding: 10px 14px;
  background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-loop) 10%, var(--card-bg)), color-mix(in srgb, var(--node-type-loop) 6%, var(--card-bg)));
  border-left: 3px solid var(--node-type-loop);
  border-bottom: 1px solid var(--card-border);
  border-radius: 14px 14px 0 0;
  box-shadow: 0 0 12px -2px color-mix(in srgb, var(--node-type-loop) 35%, transparent);
}

.loop-header-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.loop-icon {
  font-size: 16px;
  line-height: 1;
  font-weight: 400;
  padding: 4px;
  border-radius: 6px;
  background: color-mix(in srgb, var(--card-bg) 60%, transparent);
  color: var(--node-type-loop);
}

.loop-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-color);
  flex: 1;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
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
  border-radius: 6px;
  color: var(--text-color-secondary);
  cursor: pointer;
  transition: all 0.2s;
  opacity: 0;
}

.loop-container-node:hover .loop-more-btn,
.loop-container-node.is-selected .loop-more-btn {
  opacity: 1;
}

.loop-more-btn:hover {
  background: color-mix(in srgb, var(--node-type-loop) 12%, transparent);
  color: var(--node-type-loop);
}

.loop-action-menu {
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

.loop-action-menu .menu-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  font-size: 12px;
  color: var(--text-color-secondary);
  cursor: pointer;
  border-radius: 6px;
}

.loop-action-menu .menu-item:hover {
  background: var(--el-fill-color-light);
}

.loop-action-menu .menu-item.delete:hover {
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

.loop-breakpoint-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #dc2626;
  flex-shrink: 0;
}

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
  background: color-mix(in srgb, var(--node-type-loop) 40%, var(--el-border-color));
  left: -5px;
  border: 2px solid var(--card-bg);
  border-radius: 2px;
}

.loop-source-handle {
  width: 14px;
  height: 14px;
  background: var(--node-type-loop);
  border: 2px solid var(--card-bg);
  border-radius: 50%;
  right: -7px;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 2px 6px color-mix(in srgb, var(--node-type-loop) 35%, transparent);
  z-index: 10;
}

.plus-icon {
  color: var(--card-bg);
  font-size: 10px;
}

.loop-resize-handle {
  position: absolute;
  right: 0;
  bottom: 0;
  width: 18px;
  height: 18px;
  cursor: nwse-resize;
  z-index: 5;
}
.loop-resize-handle::after {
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
.loop-container-node:hover .loop-resize-handle::after,
.loop-container-node.is-selected .loop-resize-handle::after {
  opacity: 1;
  border-color: var(--text-color-secondary);
}
</style>
