<template>
  <div class="workflow-container" :class="{ 'workflow-workbench-layout': true }">
    <div class="center-content">
      <!-- 共用：顶部栏（标题 + 标签 + 右侧按钮插槽） -->
      <div class="workbench-header-bar" v-if="workbench.hasContent">
        <h2 class="current-task-title">{{ workbench.headerTitle }}</h2>
        <div class="header-right">
          <el-tag :type="workbench.headerTagType" effect="plain">{{ workbench.headerTagLabel }}</el-tag>
          <slot name="header-actions" />
        </div>
      </div>

      <div class="workbench-main" v-if="workbench.hasContent">
        <div class="workbench-top">
          <div class="workbench-left">
            <div class="step-content immersive-canvas-container">
              <!-- 共用：工具栏插槽（标准=重置/保存/校验/完成，自由=恢复/保存/更多）；聊天工作流时显示全局变量入口 -->
              <div class="floating-actions floating-actions--top">
                <slot name="toolbar" />
                <el-badge
                  v-if="isChatFromMode(workbench.difyAppMode) && workbench.conversationVariables"
                  :value="globalVarsList.length"
                  :hidden="globalVarsList.length === 0"
                  class="toolbar-badge"
                >
                  <el-button type="default" plain @click="workbench.conversationVariables.openDrawer()">
                    变量管理
                  </el-button>
                </el-badge>
              </div>
              <!-- 共用：画布（两模式同一套，仅 props 不同） -->
              <div class="canvas-wrapper">
                <WorkflowCanvas
                  :read-only="workbench.canvasReadOnly"
                  :step-policy="workbench.canvasStepPolicy"
                  :current-step="workbench.canvasCurrentStep"
                  :node-execution-by-node-id="workbench.nodeExecutionByNodeId"
                  :focus-node-id="workbench.focusNodeId"
                  :breakpoint-node-ids="workbench.breakpointNodeIds ?? []"
                  :highlight-node-ids="workbench.highlightNodeIds ?? []"
                  :dify-app-mode="workbench.difyAppMode"
                  @node-select="workbench.onNodeSelect"
                />
              </div>
              <!-- 共用：节点库侧栏 -->
              <div class="node-library-anchor">
                <NodeSidebar
                  :step-allowed-node-types="workbench.stepAllowedNodeTypes"
                  :allow-answer-node="isChatFromMode(workbench.difyAppMode)"
                  :selected-node="workbench.selectedNode"
                />
              </div>
              <!-- 共用：步骤引导面板 -->
              <TaskGuidePanel
                :show="showGuideValue"
                @update:show="setShowGuide"
                :steps="workbench.guideSteps ?? []"
                :show-reset="workbench.guideShowReset ?? false"
                @complete="workbench.onGuideComplete"
                @reset="workbench.onGuideReset"
              />
              <!-- 共用：属性抽屉 -->
              <transition name="slide-fade">
                <div v-if="workbench.selectedNode" class="floating-drawer">
                  <div class="drawer-header">
                    <span>属性配置</span>
                    <el-icon class="close-btn" @click="workbench.clearSelectedNode"><Close /></el-icon>
                  </div>
                  <div class="drawer-content">
                    <slot name="property-panel" :node="workbench.selectedNode" :dify-app-mode="workbench.difyAppMode" />
                  </div>
                </div>
              </transition>
            </div>
            <!-- 标准模式独有：调试暂停条 -->
            <div v-if="workbench.debugPaused" class="debug-paused-bar">
              <span class="debug-paused-label">等待确认</span>
              <span v-if="workbench.debugPausedObservation" class="debug-paused-hint">可查看上方 Observation 后点击继续</span>
              <el-button type="primary" size="small" @click="workbench.onResumeDebug">继续执行</el-button>
            </div>
            <!-- 共用：执行流条（两模式同一套，运行中高亮与点击联动） -->
            <div class="execution-log-strip-wrap" v-if="!workbench.compareMode">
              <ExecutionLogStrip
                :log-entries="workbench.effectiveLogEntries"
                :active-node-id="workbench.activeNodeId"
                :paused-at-node-id="workbench.pausedAtNodeId"
                :trace-id="workbench.detailTraceId"
                :dify-app-mode="workbench.difyAppMode"
                @node-click="workbench.onStripNodeClick"
                @rollback-to-node="(id: string) => workbench.onRollbackToNode?.(id)"
              />
            </div>
            <!-- 标准模式对比实验：双列执行条 -->
            <template v-else>
              <div class="execution-log-strip-dual">
                <div class="execution-log-strip-half">
                  <span class="execution-log-strip-half-label">分支 A</span>
                  <ExecutionLogStrip
                    :log-entries="workbench.logEntriesA ?? []"
                    :active-node-id="null"
                    :paused-at-node-id="null"
                    :trace-id="null"
                    :dify-app-mode="workbench.difyAppMode"
                  />
                </div>
                <div class="execution-log-strip-half">
                  <span class="execution-log-strip-half-label">分支 B</span>
                  <ExecutionLogStrip
                    :log-entries="workbench.logEntriesB ?? []"
                    :active-node-id="null"
                    :paused-at-node-id="null"
                    :trace-id="null"
                    :dify-app-mode="workbench.difyAppMode"
                  />
                </div>
              </div>
            </template>
          </div>
          <!-- 共用：右侧面板插槽（标准=输入+运行+结果+对比，自由=对话或输入+运行+结果） -->
          <aside ref="runPanelRef" class="run-panel run-panel--right">
            <slot name="right-panel" />
          </aside>
        </div>
      </div>

      <!-- 自由模式无 taskId 时的空状态 -->
      <div v-else-if="!workbench.isStandardMode" class="empty-selection">
        <div class="empty-content">
          <el-icon class="empty-icon"><Files /></el-icon>
          <h3>请从左侧侧边栏选择一个实验任务</h3>
          <p>选择任务后，您将看到详细的指导书和操作工作台。</p>
        </div>
      </div>
      <div v-else-if="workbench.isStandardMode && !workbench.hasContent" class="empty-selection">
        <div class="empty-content">
          <h3>加载中...</h3>
        </div>
      </div>

      <!-- 共用：运行记录抽屉（通过 ref 写入以支持 v-model） -->
      <el-drawer
        :model-value="drawerVisibleValue"
        @update:model-value="setDrawerVisible"
        title="运行记录"
        direction="rtl"
        size="65%"
        class="run-history-drawer"
        destroy-on-close
        @open="workbench.onRunHistoryDrawerOpen"
      >
        <slot name="run-history-drawer" />
      </el-drawer>
      <!-- 共用：全局变量抽屉（聊天工作流时，两模式共用） -->
      <ConversationVariablesDrawer
        v-if="isChatFromMode(workbench.difyAppMode) && workbench.conversationVariables"
        v-model:visible="globalVarsDrawerVisible"
        :model-value="globalVarsList"
        @add="workbench.conversationVariables.add()"
        @remove="(i: number) => workbench.conversationVariables!.remove(i)"
        @change="workbench.conversationVariables.touch()"
      />
    </div>
    <!-- 各模式自己的弹窗（回溯、调试、Prompt 等） -->
    <slot name="dialogs" />
  </div>
</template>

<script setup lang="ts">
import { Close, Files } from '@element-plus/icons-vue'
import WorkflowCanvas from './WorkflowCanvas.vue'
import NodeSidebar from './NodeSidebar.vue'
import TaskGuidePanel from './TaskGuidePanel.vue'
import ExecutionLogStrip from '@/components/experiment-analysis/ExecutionLogStrip.vue'
import ConversationVariablesDrawer from './ConversationVariablesDrawer.vue'
import type { ConversationVariableItem } from '@/composables/useConversationVariables'
import { isChatWorkflow } from '@/utils/workflowChatUtils'

function isChatFromMode(mode: string | undefined): boolean {
  return isChatWorkflow(mode)
}

export interface ConversationVariablesContext {
  list: import('vue').Ref<ConversationVariableItem[]>
  drawerVisible: import('vue').Ref<boolean>
  add: () => void
  remove: (index: number) => void
  touch: () => void
  openDrawer: () => void
  setDrawerVisible: (v: boolean) => void
}

export interface WorkbenchLayoutContext {
  hasContent: boolean
  isStandardMode: boolean
  headerTitle: string
  headerTagLabel: string
  headerTagType: 'primary' | 'info' | 'success' | 'warning' | 'danger'
  canvasReadOnly: boolean
  canvasStepPolicy?: any
  canvasCurrentStep?: any
  nodeExecutionByNodeId: Record<string, any>
  focusNodeId: string | null
  breakpointNodeIds?: string[]
  highlightNodeIds?: string[]
  /** 当前任务/视图的 Dify 应用模式（如 advanced-chat），据此判断是否为聊天工作流 */
  difyAppMode?: string
  stepAllowedNodeTypes?: string[]
  guideSteps: any[]
  guideShowReset?: boolean
  /** Ref 以便布局内 v-model 可写 */
  showGuide: import('vue').Ref<boolean>
  selectedNode: any
  effectiveLogEntries: any[]
  activeNodeId: string | null
  pausedAtNodeId?: string | null
  detailTraceId?: string | null
  compareMode?: boolean
  logEntriesA?: any[]
  logEntriesB?: any[]
  debugPaused?: boolean
  debugPausedObservation?: string
  /** Ref 以便布局内 v-model 可写 */
  runHistoryDrawerVisible: import('vue').Ref<boolean>
  onNodeSelect: (node: any) => void
  clearSelectedNode: () => void
  onStripNodeClick: (nodeId: string) => void
  onRollbackToNode?: (nodeId: string) => void
  onGuideComplete: () => void
  onGuideReset?: () => void
  onResumeDebug?: () => void
  onRunHistoryDrawerOpen: () => void
  /** 聊天工作流时由两模式注入，供布局渲染全局变量按钮与抽屉 */
  conversationVariables?: ConversationVariablesContext
}

import { computed, ref, unref } from 'vue'

const props = defineProps<{ workbench: WorkbenchLayoutContext }>()
const workbench = computed(() => props.workbench)
const runPanelRef = ref<HTMLElement | null>(null)
defineExpose({ runPanelRef })

const showGuideValue = computed(() => unref(props.workbench.showGuide))
const drawerVisibleValue = computed(() => unref(props.workbench.runHistoryDrawerVisible))
const globalVarsDrawerVisible = computed({
  get: () => props.workbench.conversationVariables?.drawerVisible?.value ?? false,
  set: (v: boolean) => props.workbench.conversationVariables?.setDrawerVisible?.(v)
})
const globalVarsList = computed(() => props.workbench.conversationVariables?.list?.value ?? [])

function setDrawerVisible(v: boolean) {
  const r = (props.workbench as { runHistoryDrawerVisible?: { value?: boolean } }).runHistoryDrawerVisible
  if (r && typeof r === 'object' && 'value' in r) (r as { value: boolean }).value = v
}

function setShowGuide(v: boolean) {
  const s = (props.workbench as { showGuide?: { value?: boolean } }).showGuide
  if (s && typeof s === 'object' && 'value' in s) (s as { value: boolean }).value = v
}
</script>

<style scoped>
.workflow-workbench-layout,
.workflow-container {
  display: flex;
  flex-direction: column;
  height: 100%;
  width: 100%;
  background-color: #f8fafc;
  box-sizing: border-box;
}

.center-content {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-width: 0;
  height: 100%;
  overflow: hidden;
}

.workbench-header-bar {
  background: rgba(255, 255, 255, 0.7);
  backdrop-filter: blur(10px);
  padding: 12px 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid rgba(0, 0, 0, 0.05);
  z-index: 5;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

.current-task-title {
  margin: 0;
  font-size: 18px;
  font-weight: 700;
  color: #0f172a;
}

.workbench-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  min-height: 0;
}

.workbench-top {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: row;
  overflow: hidden;
}

.workbench-left {
  min-width: 0;
  min-height: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.run-panel {
  flex-shrink: 0;
  width: 420px;
  min-width: 320px;
  background: #f8fafc;
  border-left: 1px solid #e2e8f0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.run-panel--right {
  overflow-y: auto;
  overflow-x: hidden;
}

.execution-log-strip-wrap {
  flex-shrink: 0;
  height: 120px;
  min-height: 90px;
  max-height: 200px;
  border-top: 1px solid #e2e8f0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.execution-log-strip-dual {
  flex-shrink: 0;
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  width: 100%;
  border-top: 1px solid #e2e8f0;
  padding: 8px 12px;
  min-height: 90px;
  max-height: 200px;
  overflow: hidden;
}

.execution-log-strip-half {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.execution-log-strip-half-label {
  font-size: 11px;
  font-weight: 600;
  color: #64748b;
  margin-bottom: 6px;
}

.step-content {
  position: relative;
  flex: 1;
  display: flex;
  flex-direction: column;
  height: 100%;
  overflow: hidden;
}

.immersive-canvas-container {
  position: relative;
  flex: 1;
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}

.canvas-wrapper {
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

.node-library-anchor {
  position: absolute;
  left: 12px;
  bottom: 12px;
  z-index: 4;
}

.toolbar-badge :deep(.el-badge__content) {
  font-size: 10px;
}
.floating-actions {
  position: absolute;
  left: 12px;
  top: 12px;
  z-index: 4;
}

.floating-drawer {
  position: absolute;
  right: 0;
  top: 0;
  bottom: 0;
  width: 360px;
  max-width: 90%;
  background: #fff;
  box-shadow: -4px 0 12px rgba(0, 0, 0, 0.08);
  z-index: 10;
  display: flex;
  flex-direction: column;
}

.drawer-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
  border-bottom: 1px solid #e2e8f0;
}

.drawer-content {
  flex: 1;
  overflow-y: auto;
  padding: 16px;
}

.debug-paused-bar {
  flex-shrink: 0;
  padding: 8px 12px;
  background: #fef3c7;
  border-top: 1px solid #f59e0b;
  display: flex;
  align-items: center;
  gap: 12px;
}

.debug-paused-label {
  font-weight: 600;
  color: #92400e;
}

.debug-paused-hint {
  font-size: 12px;
  color: #b45309;
}

.empty-selection {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
}

.empty-content {
  text-align: center;
  max-width: 400px;
}

.empty-content h3 {
  margin: 0 0 8px;
  font-size: 18px;
  color: #0f172a;
}

.empty-content p {
  margin: 0;
  color: #64748b;
}

.empty-icon {
  font-size: 48px;
  color: #cbd5e1;
  margin-bottom: 16px;
}
</style>
