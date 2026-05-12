<template>
  <div class="column-canvas">
    <div class="canvas-tabs-header">
      <div class="canvas-tab-buttons">
        <button
          type="button"
          class="canvas-tab-btn"
          :class="{ active: graphTab === 'preview' }"
          @click="$emit('update:graphTab', 'preview')"
        >
          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/></svg>
          <span>实时进度</span>
          <span v-if="previewState.warnings.length" class="tab-badge tab-badge--warn">{{ previewState.warnings.length }}</span>
        </button>
        <button
          type="button"
          class="canvas-tab-btn"
          :class="{ active: graphTab === 'answer' }"
          @click="$emit('update:graphTab', 'answer')"
        >
          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polyline points="22 12 18 12 15 21 9 3 6 12 2 12"/></svg>
          <span>答案图</span>
          <span v-if="pickMode" class="tab-badge tab-badge--pick">点选</span>
        </button>
      </div>
      <div v-if="graphTab === 'answer' && pickMode" class="pick-mode-banner">
        <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="12" r="10"/><path d="M12 16v-4M12 8h.01"/></svg>
        <span>点击答案图中的节点可填入「节点 ID」</span>
      </div>
      <div v-if="graphTab === 'preview' && previewState.warnings.length" class="pick-mode-banner pick-mode-banner--warn">
        <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>
        <span>进度预览检测到 {{ previewState.warnings.length }} 处顺序警告</span>
      </div>
    </div>

    <div v-if="graphTab === 'preview'" class="canvas-body" key="preview">
      <div class="canvas-main" :class="{ 'has-sidebar': previewSelectedNode }">
        <div class="canvas-stage">
          <WorkflowCanvas
            :graph="{ nodes: previewState.nodes, edges: previewState.edges }"
            :highlight-node-ids="previewState.highlightNodeIds"
            :highlight-edge-ids="previewState.highlightEdgeIds"
            :warnings="previewState.warnings"
            :draggable="true"
            @node-click="$emit('previewNodeClick', $event)"
          />
        </div>
        <transition name="drawer-slide">
          <aside v-if="previewSelectedNode" class="canvas-drawer">
            <div class="drawer-head">
              <div class="drawer-head-left">
                <span class="drawer-head-dot" />
                <span class="drawer-head-title">{{ previewSelectedNode?.data?.title || previewSelectedNode?.id || '节点属性' }}</span>
              </div>
              <button type="button" class="drawer-close" @click="$emit('update:previewSelectedNode', null)" aria-label="关闭">
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
              </button>
            </div>
            <div class="drawer-body">
              <PropertyPanel :node="previewSelectedNode" :readonly="true" />
            </div>
          </aside>
        </transition>
      </div>
    </div>

    <div v-else-if="graphTab === 'answer'" class="canvas-body" key="answer">
      <div class="canvas-main" :class="{ 'has-sidebar': answerSelectedNode, 'pick-active': pickMode }">
        <div class="canvas-stage">
          <WorkflowCanvas
            :graph="answerGraphForCanvas"
            :draggable="false"
            @node-click="$emit('answerNodeClick', $event)"
          />
        </div>
        <transition name="drawer-slide">
          <aside v-if="answerSelectedNode" class="canvas-drawer">
            <div class="drawer-head">
              <div class="drawer-head-left">
                <span class="drawer-head-dot" />
                <span class="drawer-head-title">{{ answerSelectedNode?.data?.title || answerSelectedNode?.id || '节点属性' }}</span>
              </div>
              <button type="button" class="drawer-close" @click="$emit('update:answerSelectedNode', null)" aria-label="关闭">
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
              </button>
            </div>
            <div class="drawer-body">
              <PropertyPanel :node="answerSelectedNode" :readonly="true" />
            </div>
          </aside>
        </transition>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import WorkflowCanvas from '@/components/workflow/WorkflowCanvas.vue'
import PropertyPanel from '@/components/workflow/PropertyPanel.vue'

defineProps<{
  graphTab: string
  pickMode: boolean
  answerGraphForCanvas: { nodes: any[]; edges: any[] }
  previewState: { nodes: any[]; edges: any[]; highlightNodeIds: string[]; highlightEdgeIds: string[]; warnings: any[] }
  answerSelectedNode: any
  previewSelectedNode: any
}>()

defineEmits<{
  (e: 'update:graphTab', v: string): void
  (e: 'update:answerSelectedNode', v: any): void
  (e: 'update:previewSelectedNode', v: any): void
  (e: 'answerNodeClick', node: any): void
  (e: 'previewNodeClick', node: any): void
}>()
</script>

<style scoped>
.column-canvas {
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border-right: 1px solid var(--card-border);
  background: var(--panel-bg);
}

/* Tab header */
.canvas-tabs-header {
  flex-shrink: 0;
  padding: 10px 14px;
  background: var(--card-bg);
  border-bottom: 1px solid var(--card-border);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.canvas-tab-buttons {
  display: flex;
  gap: 4px;
  background: var(--panel-bg);
  border-radius: 8px;
  padding: 3px;
  width: fit-content;
}

.canvas-tab-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 14px;
  font-size: 12px;
  font-weight: 500;
  color: var(--text-color-secondary);
  background: transparent;
  border: none;
  border-radius: 6px;
  cursor: pointer;
  transition: all 0.15s ease;
}

.canvas-tab-btn:hover {
  color: var(--text-color);
  background: var(--card-bg);
}

.canvas-tab-btn.active {
  color: var(--text-color);
  background: var(--card-bg);
  font-weight: 600;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
}

.tab-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 16px;
  height: 16px;
  padding: 0 5px;
  font-size: 10px;
  font-weight: 600;
  border-radius: 8px;
}

.tab-badge--warn {
  color: #fff;
  background: var(--el-color-warning);
}

.tab-badge--pick {
  color: #fff;
  background: var(--el-color-primary);
  font-size: 10px;
}

/* Banner */
.pick-mode-banner {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 10px;
  font-size: 11px;
  color: #fff;
  background: var(--el-color-primary);
  border-radius: 6px;
}

.pick-mode-banner svg {
  flex-shrink: 0;
}

.pick-mode-banner--warn {
  background: var(--el-color-warning);
  color: #fff;
}

/* Canvas body */
.canvas-body {
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

.canvas-main {
  height: 100%;
  display: flex;
  min-height: 280px;
}

.canvas-stage {
  flex: 1;
  min-width: 0;
  height: 100%;
}

.canvas-main.pick-active .canvas-stage {
  outline: 2px solid var(--el-color-primary);
  outline-offset: -2px;
  border-radius: 2px;
}

/* Drawer sidebar */
.canvas-drawer {
  width: 300px;
  flex-shrink: 0;
  background: var(--card-bg);
  border-left: 1px solid var(--card-border);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.drawer-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 14px;
  border-bottom: 1px solid var(--card-border);
  flex-shrink: 0;
}

.drawer-head-left {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.drawer-head-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--el-color-primary);
  flex-shrink: 0;
}

.drawer-head-title {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-color);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.drawer-close {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border: none;
  background: transparent;
  color: var(--text-color-secondary);
  border-radius: 4px;
  cursor: pointer;
  transition: background 0.15s ease, color 0.15s ease;
  flex-shrink: 0;
}

.drawer-close:hover {
  background: var(--panel-bg);
  color: var(--text-color);
}

.drawer-body {
  flex: 1;
  overflow-y: auto;
  min-height: 0;
  padding: 12px;
}

/* Drawer slide transition */
.drawer-slide-enter-active,
.drawer-slide-leave-active {
  transition: width 0.25s ease, opacity 0.2s ease;
  overflow: hidden;
}

.drawer-slide-enter-from,
.drawer-slide-leave-to {
  width: 0;
  opacity: 0;
}
</style>
