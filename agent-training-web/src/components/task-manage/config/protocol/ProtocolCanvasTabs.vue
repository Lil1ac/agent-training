<!--
  左侧画布区：实时进度（当前图）/ 答案图 两个 Tab，内嵌 WorkflowCanvas 与右侧属性抽屉（PropertyPanel）。默认显示实时进度。
-->
<template>
  <div class="column-canvas">
    <el-tabs :model-value="graphTab" class="canvas-tabs" @update:model-value="$emit('update:graphTab', $event)">
      <el-tab-pane name="preview">
        <template #label>
          <span>实时进度</span>
          <el-tag v-if="previewState.warnings.length" size="small" type="warning">顺序警告</el-tag>
        </template>
        <div class="answer-tab-wrap">
          <div class="canvas-inner">
            <WorkflowCanvas
              :graph="{ nodes: previewState.nodes, edges: previewState.edges }"
              :highlight-node-ids="previewState.highlightNodeIds"
              :highlight-edge-ids="previewState.highlightEdgeIds"
              :warnings="previewState.warnings"
              :draggable="true"
              @node-click="$emit('previewNodeClick', $event)"
            />
          </div>
          <aside v-if="previewSelectedNode" class="canvas-params-drawer">
            <div class="canvas-params-drawer-header">
              <span>属性配置</span>
              <el-icon class="close-btn" @click="$emit('update:previewSelectedNode', null)"><Close /></el-icon>
            </div>
            <div class="canvas-params-drawer-body">
              <PropertyPanel :node="previewSelectedNode" :readonly="true" />
            </div>
          </aside>
        </div>
      </el-tab-pane>
      <el-tab-pane name="answer">
        <template #label>
          <span>答案图</span>
          <el-badge v-if="pickMode" value="点选" class="pick-badge" />
        </template>
        <div class="answer-tab-wrap">
          <div class="canvas-inner" :class="{ 'is-pick-mode': pickMode }">
            <WorkflowCanvas
              :graph="answerGraphForCanvas"
              :draggable="false"
              @node-click="$emit('answerNodeClick', $event)"
            />
            <div v-if="pickMode" class="pick-mode-hint">点击图中节点可填入「节点 ID」，或从下方下拉选择</div>
          </div>
          <aside v-if="answerSelectedNode" class="canvas-params-drawer">
            <div class="canvas-params-drawer-header">
              <span>属性配置</span>
              <el-icon class="close-btn" @click="$emit('update:answerSelectedNode', null)"><Close /></el-icon>
            </div>
            <div class="canvas-params-drawer-body">
              <PropertyPanel :node="answerSelectedNode" :readonly="true" />
            </div>
          </aside>
        </div>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup lang="ts">
import { Close } from '@element-plus/icons-vue'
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
}
.column-canvas .canvas-tabs {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-height: 0;
}
.column-canvas .canvas-tabs :deep(.el-tabs__header) {
  margin-bottom: 0;
  padding: 0 12px;
}
.column-canvas .canvas-tabs :deep(.el-tabs__content) {
  flex: 1;
  overflow: hidden;
  min-height: 0;
}
.column-canvas .canvas-tabs :deep(.el-tab-pane) {
  height: 100%;
}
.canvas-inner {
  height: 100%;
  min-height: 280px;
  position: relative;
}
.canvas-inner.is-pick-mode {
  outline: 2px solid var(--el-color-primary);
  outline-offset: -2px;
}
.pick-mode-hint {
  position: absolute;
  bottom: 12px;
  left: 50%;
  transform: translateX(-50%);
  padding: 8px 16px;
  background: var(--el-color-primary);
  color: #fff;
  font-size: 12px;
  border-radius: 6px;
  white-space: nowrap;
}
.pick-badge :deep(.el-badge__content) {
  font-size: 10px;
}
.answer-tab-wrap {
  display: flex;
  height: 100%;
  min-height: 280px;
  gap: 12px;
}
.answer-tab-wrap .canvas-inner {
  flex: 1;
  min-width: 0;
}
.canvas-params-drawer {
  width: 300px;
  flex-shrink: 0;
  border: 1px solid var(--el-border-color);
  border-radius: 8px;
  background: var(--el-fill-color-blank);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.canvas-params-drawer-header {
  padding: 10px 12px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-weight: 600;
  font-size: 13px;
}
.canvas-params-drawer-header .close-btn {
  cursor: pointer;
}
.canvas-params-drawer-body {
  flex: 1;
  overflow-y: auto;
  min-height: 0;
}
.canvas-params-drawer-body :deep(.property-panel) {
  padding: 12px;
}
</style>
