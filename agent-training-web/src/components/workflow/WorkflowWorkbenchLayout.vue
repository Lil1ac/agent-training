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
              <div class="workbench-canvas-row">
                <!-- 画布与浮动层（节点库改为点击弹出） -->
                <div class="canvas-main">
                  <div class="floating-actions floating-actions--top">
                    <el-popover
                      placement="bottom-start"
                      :width="280"
                      trigger="click"
                      popper-class="node-library-popover"
                      :show-arrow="false"
                    >
                      <template #reference>
                        <el-button type="default" plain class="node-library-trigger">
                          <el-icon><Grid /></el-icon>
                          <span>节点库</span>
                        </el-button>
                      </template>
                      <div class="node-library-popover-inner">
                        <div class="node-library-popover-hint">拖拽到画布添加</div>
                        <NodeSidebar
                          :step-allowed-node-types="workbench.stepAllowedNodeTypes"
                          :allow-answer-node="isChatFromMode(workbench.difyAppMode)"
                          :selected-node="workbench.selectedNode"
                          hide-header
                        />
                      </div>
                    </el-popover>
                    <slot name="toolbar" />
                    <el-badge
                      v-if="workbench.appConfig"
                      :value="appConfigCount"
                      :hidden="appConfigCount === 0"
                      class="toolbar-badge"
                    >
                      <el-button type="default" plain @click="workbench.appConfig.openDrawer()">
                        应用设置
                      </el-button>
                    </el-badge>
                  </div>
                  <div class="canvas-wrapper">
                    <WorkflowCanvas
                      ref="workflowCanvasRef"
                      :read-only="workbench.canvasReadOnly"
                      :step-policy="workbench.canvasStepPolicy"
                      :current-step="workbench.canvasCurrentStep"
                      :node-execution-by-node-id="workbench.nodeExecutionByNodeId"
                      :focus-node-id="workbench.focusNodeId"
                      :breakpoint-node-ids="[]"
                      :highlight-node-ids="workbench.highlightNodeIds ?? []"
                      :highlight-edge-ids="workbench.highlightEdgeIds ?? []"
                      :dify-app-mode="workbench.difyAppMode"
                      :selected-node="workbench.selectedNode"
                      @node-select="workbench.onNodeSelect"
                      @inspector-anchor="workbench.setInspectorAnchor?.($event)"
                      @canvas-click="onCanvasClick"
                    />
                  </div>
                  <!-- 共用：步骤引导面板（可含建议输入与全部完成后 CTA） -->
                  <TaskGuidePanel
                    :show="showGuideValue"
                    @update:show="setShowGuide"
                    :steps="workbench.guideSteps ?? []"
                    :allow-complete="workbench.guideAllowComplete !== false"
                    :show-reset="workbench.guideShowReset ?? false"
                    @complete="workbench.onGuideComplete"
                    @reset="workbench.onGuideReset"
                    @step-click="onStepClick"
                  >
                    <template v-if="$slots['guide-suggested-input']" #suggested-input>
                      <slot name="guide-suggested-input" />
                    </template>
                    <template v-if="$slots['guide-all-completed-extra']" #all-completed-extra>
                      <slot name="guide-all-completed-extra" />
                    </template>
                  </TaskGuidePanel>
                  <!-- 共用：悬浮检查器（Teleport 到 body，zoom 跟随节点） -->
                  <Teleport to="body">
                    <transition name="slide-fade">
                      <div
                        v-if="workbench.selectedNode && workbench.inspectorAnchor"
                        ref="inspectorRef"
                        class="floating-inspector"
                        :class="{ 'is-dragging': isDraggingInspector }"
                        :style="floatingInspectorStyle"
                      >
                        <header class="drawer-header" @mousedown="onInspectorHeaderMouseDown">
                          <span class="drawer-header-accent" aria-hidden="true" />
                          <div class="drawer-header-inner">
                            <div class="drawer-header-text">
                              <span class="drawer-header-title">
                                <el-icon class="drawer-header-icon"><Setting /></el-icon>
                                节点配置
                              </span>
                            </div>
                            <el-icon class="close-btn" aria-label="关闭" @click="workbench.clearSelectedNode"><Close /></el-icon>
                          </div>
                        </header>
                        <div class="drawer-content">
                          <slot name="property-panel" :node="workbench.selectedNode" :dify-app-mode="workbench.difyAppMode" />
                        </div>
                      </div>
                    </transition>
                  </Teleport>
                </div>
              </div>
            </div>
            <!-- 共用：执行流条（两模式同一套，运行中高亮与点击联动） -->
            <div class="execution-log-strip-wrap">
              <ExecutionLogStrip
                :log-entries="workbench.effectiveLogEntries"
                :active-node-id="workbench.activeNodeId"
                :paused-at-node-id="workbench.pausedAtNodeId"
                :trace="workbench.trace"
                :node-config-by-node-id="workbench.nodeConfigByNodeId"
                :dify-app-mode="workbench.difyAppMode"
                @node-click="workbench.onStripNodeClick"
              />
            </div>
          </div>
          <!-- 共用：右侧面板（任务描述 / 运行与结果 可切换） -->
          <aside ref="runPanelRef" class="run-panel run-panel--right">
            <div class="run-panel-wrap">
              <header class="run-panel-header">
                <div class="run-panel-tabs">
                  <button
                    type="button"
                    class="run-panel-tab"
                    :class="{ active: rightPanelTab === 'task-desc' }"
                    @click="rightPanelTab = 'task-desc'"
                  >
                    任务描述
                  </button>
                  <button
                    type="button"
                    class="run-panel-tab"
                    :class="{ active: rightPanelTab === 'run-result' }"
                    @click="rightPanelTab = 'run-result'"
                  >
                    运行与结果
                  </button>
                </div>
                <p v-if="rightPanelTab === 'run-result'" class="run-panel-desc">填写入参后执行工作流，下方查看输出与思考过程。</p>
              </header>
              <div class="run-panel-body">
                <div v-show="rightPanelTab === 'task-desc'" class="run-panel-task-desc">
                  <template v-if="taskDescriptionSections.length > 0">
                    <header class="task-desc-doc-header">
                      <span class="task-desc-doc-label">实验任务书</span>
                      <h3 v-if="workbench.headerTitle" class="task-desc-doc-title">{{ workbench.headerTitle }}</h3>
                      <div class="task-desc-doc-rule" aria-hidden="true" />
                    </header>
                    <div v-if="taskDescriptionSections.length > 1" class="task-desc-actions">
                      <button type="button" class="task-desc-action-btn" @click="expandAllSections(true)">全部展开</button>
                      <span class="task-desc-action-sep">|</span>
                      <button type="button" class="task-desc-action-btn" @click="expandAllSections(false)">全部收起</button>
                    </div>
                    <div class="task-desc-sections">
                      <div
                        v-for="(section, i) in taskDescriptionSections"
                        :key="i"
                        class="task-desc-section"
                        :class="{ collapsed: !sectionOpen[i] }"
                      >
                        <button
                          type="button"
                          class="task-desc-section-summary"
                          :aria-expanded="sectionOpen[i]"
                          @click="toggleSection(i)"
                        >
                          <el-icon class="task-desc-section-icon">
                            <ArrowDown v-if="sectionOpen[i]" />
                            <ArrowRight v-else />
                          </el-icon>
                          <span class="task-desc-section-title">{{ section.title }}</span>
                        </button>
                        <div v-show="sectionOpen[i]" class="task-desc-section-body task-desc-body" v-html="section.contentHtml" />
                      </div>
                    </div>
                  </template>
                  <template v-else-if="taskDescriptionHtml">
                    <header class="task-desc-doc-header">
                      <span class="task-desc-doc-label">实验任务书</span>
                      <h3 v-if="workbench.headerTitle" class="task-desc-doc-title">{{ workbench.headerTitle }}</h3>
                      <div class="task-desc-doc-rule" aria-hidden="true" />
                    </header>
                    <div class="task-desc-sheet-inner task-desc-body" v-html="taskDescriptionHtml" />
                  </template>
                  <div v-else class="task-desc-empty">当前任务暂无描述。</div>
                </div>
                <div v-show="rightPanelTab === 'run-result'" class="run-panel-slot-wrap">
                  <slot name="right-panel" />
                </div>
              </div>
            </div>
          </aside>
        </div>
      </div>

      <!-- 自由模式无 taskId 时的空状态 -->
      <div v-else-if="!workbench.isStandardMode && !workbench.hasContent" class="empty-selection">
        <div class="empty-content loading-prepare">
          <div class="loading-orb">
            <div class="orb-ring orb-ring--outer"></div>
            <div class="orb-ring orb-ring--middle"></div>
            <div class="orb-ring orb-ring--inner"></div>
            <div class="orb-core"></div>
          </div>
          <h3 class="loading-title">
            <span class="loading-title-word">正</span>
            <span class="loading-title-word">在</span>
            <span class="loading-title-word">加</span>
            <span class="loading-title-word">载</span>
            <span class="loading-title-word">实</span>
            <span class="loading-title-word">验</span>
            <span class="loading-title-word">.</span>
            <span class="loading-title-word">.</span>
            <span class="loading-title-word">.</span>
          </h3>
        </div>
      </div>
      <div v-else-if="workbench.isStandardMode && !workbench.hasContent" class="empty-selection">
        <div class="empty-content loading-prepare">
          <div class="loading-orb">
            <div class="orb-ring orb-ring--outer"></div>
            <div class="orb-ring orb-ring--middle"></div>
            <div class="orb-ring orb-ring--inner"></div>
            <div class="orb-core"></div>
          </div>
          <h3 class="loading-title">
            <span class="loading-title-word">正</span>
            <span class="loading-title-word">在</span>
            <span class="loading-title-word">准</span>
            <span class="loading-title-word">备</span>
            <span class="loading-title-word">演</span>
            <span class="loading-title-word">练</span>
            <span class="loading-title-word">.</span>
            <span class="loading-title-word">.</span>
            <span class="loading-title-word">.</span>
          </h3>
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
      <!-- 共用：应用级 Dify 配置抽屉（features / environment_variables / conversation_variables） -->
      <ConversationVariablesDrawer
        v-if="workbench.appConfig"
        v-model:visible="appConfigDrawerVisible"
        :is-chat-workflow="isChatFromMode(workbench.difyAppMode)"
        :environment-variables="environmentVariablesList"
        :conversation-variables="conversationVariablesList"
        :features="featuresConfig"
        @add-environment="workbench.appConfig.addEnvironment()"
        @remove-environment="(i: number) => workbench.appConfig!.removeEnvironment(i)"
        @environment-change="workbench.appConfig.touchEnvironment()"
        @add-conversation="workbench.appConfig.addConversation()"
        @remove-conversation="(i: number) => workbench.appConfig!.removeConversation(i)"
        @conversation-change="workbench.appConfig.touchConversation()"
        @features-change="(next: any) => workbench.appConfig!.touchFeatures(next)"
      />
    </div>
    <!-- 各模式自己的弹窗（Prompt 等） -->
    <slot name="dialogs" />
  </div>
</template>

<script setup lang="ts">
/**
 * 画布工作台布局（两模式共用）
 * - 本布局为「标准演练」与「自由实验」两模式共用的画布工作台，所有与画布相关的 UI、插槽、执行条、运行记录抽屉等均在此处统一渲染。
 * - 唯一例外：「校验本步」相关逻辑仅用于标准演练，保留在 WorkflowEditor 中，不在此布局内。
 * - 两模式通过传入的 workbench 上下文注入数据与回调，共用同一套画布、节点库、属性抽屉、右侧运行面板插槽等。
 */
import { ArrowDown, ArrowRight, Close, Files, Grid, Setting } from '@element-plus/icons-vue'
import { renderMarkdown, splitMarkdownByHeadings } from '@/utils/markdown'
import type { MarkdownSection } from '@/utils/markdown'
import WorkflowCanvas from './WorkflowCanvas.vue'
import NodeSidebar from './NodeSidebar.vue'
import TaskGuidePanel from './TaskGuidePanel.vue'
import ExecutionLogStrip from '@/components/experiment-analysis/ExecutionLogStrip.vue'
import ConversationVariablesDrawer from './ConversationVariablesDrawer.vue'
import type { ConversationVariableItem, EnvironmentVariableItem, WorkflowFeatures } from '@/components/workflow/composables/useConversationVariables'
import { isChatWorkflow } from '@/utils/workflowChatUtils'

function isChatFromMode(mode: string | undefined): boolean {
  return isChatWorkflow(mode)
}

export interface AppConfigContext {
  environmentList: import('vue').Ref<EnvironmentVariableItem[]>
  conversationList: import('vue').Ref<ConversationVariableItem[]>
  features: import('vue').Ref<WorkflowFeatures>
  drawerVisible: import('vue').Ref<boolean>
  addEnvironment: () => void
  removeEnvironment: (index: number) => void
  touchEnvironment: () => void
  addConversation: () => void
  removeConversation: (index: number) => void
  touchConversation: () => void
  touchFeatures: (next?: WorkflowFeatures) => void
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
  /** 按 nodeId 的代码节点配置（画布 data），供执行流卡片展示代码，SSE 不返回代码 */
  nodeConfigByNodeId?: Record<string, { code?: string; code_language?: string }>
  focusNodeId: string | null
  highlightNodeIds?: string[]
  /** 配置气泡打开时高亮的边 id 列表（与选中节点相连的边），画布上会加粗/发光 */
  highlightEdgeIds?: string[]
  /** 当前任务/视图的 Dify 应用模式（如 advanced-chat），据此判断是否为聊天工作流 */
  difyAppMode?: string
  stepAllowedNodeTypes?: string[]
  guideSteps: any[]
  /** 是否展示「标记为完成」/「重设」。标准模式 true，自由模式 false */
  guideAllowComplete?: boolean
  guideShowReset?: boolean
  /** Ref 以便布局内 v-model 可写 */
  showGuide: import('vue').Ref<boolean>
  selectedNode: any
  effectiveLogEntries: any[]
  activeNodeId: string | null
  pausedAtNodeId?: string | null
  /** 当前查看的执行记录（含 inputs），供代码卡片等使用 */
  trace?: import('@/api/types').ExecutionTrace | null
  /** Ref 以便布局内 v-model 可写 */
  runHistoryDrawerVisible: import('vue').Ref<boolean>
  onNodeSelect: (node: any) => void
  clearSelectedNode: () => void
  onStripNodeClick: (nodeId: string) => void
  onGuideComplete: (step?: any, index?: number) => void
  onGuideReset?: () => void
  onRunHistoryDrawerOpen: () => void
  /** 应用级配置：Dify features、环境变量、会话变量 */
  appConfig?: AppConfigContext
  /** 悬浮检查器锚点（视口坐标 px），由 Canvas 在 node-click 及 zoom/move 后写入 */
  inspectorAnchor?: { left: number; top: number; width: number; height: number } | null
  /** 设置悬浮检查器锚点 */
  setInspectorAnchor?: (rect: { left: number; top: number; width: number; height: number } | null) => void
  /** 步骤被点击时（画布定位到该步骤关联节点并打开检查器） */
  onStepClick?: (step: any, index: number) => void
  /** 聚焦到指定节点（定位 + 选中 + 打开检查器） */
  focusNodeById?: (nodeId: string) => void
  /** 当前任务描述（Markdown），用于右侧面板「任务描述」Tab */
  taskDescription?: string
  /** 实验进展是否全部完成：true 时右侧默认显示「运行与结果」，否则默认「任务描述」 */
  guideAllCompleted?: boolean
}

import { computed, ref, unref, watch } from 'vue'

const props = defineProps<{ workbench: WorkbenchLayoutContext }>()
const workbench = computed(() => props.workbench)
const runPanelRef = ref<HTMLElement | null>(null)
const workflowCanvasRef = ref<InstanceType<typeof WorkflowCanvas> | null>(null)

/** 右侧面板当前 Tab：实验进展未完成默认任务描述，完成后默认运行与结果；用户可自由切换 */
const defaultRightPanelTab = computed(() =>
  props.workbench.guideAllCompleted ? 'run-result' : 'task-desc'
)
const rightPanelTab = ref<'task-desc' | 'run-result'>(defaultRightPanelTab.value)

watch(
  () => defaultRightPanelTab.value,
  () => {
    rightPanelTab.value = defaultRightPanelTab.value
  },
  { immediate: true }
)

const taskDescriptionHtml = computed(() => {
  const raw = props.workbench.taskDescription
  if (!raw || typeof raw !== 'string' || !raw.trim()) return ''
  return renderMarkdown(raw)
})

/** 按标题拆分的章节（含渲染后 HTML），用于折叠展示 */
const taskDescriptionSections = computed(() => {
  const raw = props.workbench.taskDescription
  if (!raw || typeof raw !== 'string' || !raw.trim()) return []
  const sections = splitMarkdownByHeadings(raw)
  return sections.map((s: MarkdownSection) => ({
    title: s.title,
    contentHtml: renderMarkdown(s.content || '')
  }))
})

const sectionOpen = ref<boolean[]>([])
watch(
  taskDescriptionSections,
  (sections) => {
    // 保留现有展开/折叠状态，新增章节默认展开
    sectionOpen.value = sections.map((_, i) =>
      i < sectionOpen.value.length ? sectionOpen.value[i] : true
    )
  },
  { immediate: true }
)

function toggleSection(i: number) {
  const next = [...sectionOpen.value]
  next[i] = !next[i]
  sectionOpen.value = next
}

function expandAllSections(open: boolean) {
  sectionOpen.value = taskDescriptionSections.value.map(() => open)
}

function focusNodeById(nodeId: string) {
  workflowCanvasRef.value?.focusNodeById?.(nodeId)
}

function onStepClick(step: any, index: number) {
  const nodeId = step?.targetNodeId ?? step?.target_node_id
  if (nodeId) focusNodeById(nodeId)
  props.workbench.onStepClick?.(step, index)
}

defineExpose({ runPanelRef, focusNodeById })

const showGuideValue = computed(() => unref(props.workbench.showGuide))
const drawerVisibleValue = computed(() => unref(props.workbench.runHistoryDrawerVisible))
const appConfigDrawerVisible = computed({
  get: () => props.workbench.appConfig?.drawerVisible?.value ?? false,
  set: (v: boolean) => props.workbench.appConfig?.setDrawerVisible?.(v)
})
const environmentVariablesList = computed(() => props.workbench.appConfig?.environmentList?.value ?? [])
const conversationVariablesList = computed(() => props.workbench.appConfig?.conversationList?.value ?? [])
const featuresConfig = computed(() => props.workbench.appConfig?.features?.value ?? {})
const appConfigCount = computed(() => {
  const env = environmentVariablesList.value.length
  const conv = isChatFromMode(props.workbench.difyAppMode) ? conversationVariablesList.value.length : 0
  return env + conv
})

function setDrawerVisible(v: boolean) {
  const r = (props.workbench as { runHistoryDrawerVisible?: { value?: boolean } }).runHistoryDrawerVisible
  if (r && typeof r === 'object' && 'value' in r) (r as { value: boolean }).value = v
}

function setShowGuide(v: boolean) {
  const s = (props.workbench as { showGuide?: { value?: boolean } }).showGuide
  if (s && typeof s === 'object' && 'value' in s) (s as { value: boolean }).value = v
}

/** 为节点表单保留足够宽度；窄视口下会在定位时自动收缩 */
const INSPECTOR_WIDTH = 360
const INSPECTOR_GAP = 4
/** 面板最大高度（与 CSS max-height 一致），用于计算不超出视口 */
const INSPECTOR_MAX_HEIGHT_PX = 600
const VIEWPORT_PADDING = 16
const VIEWPORT_BOTTOM_PADDING = 24

// 拖拽状态
const inspectorRef = ref<HTMLElement | null>(null)
const isDraggingInspector = ref(false)
const dragOffset = ref({ left: 0, top: 0 })

function onInspectorHeaderMouseDown(e: MouseEvent) {
  if (!inspectorRef.value) return
  e.preventDefault()
  isDraggingInspector.value = true

  const rect = inspectorRef.value.getBoundingClientRect()
  const startLeft = rect.left
  const startTop = rect.top
  dragOffset.value = { left: startLeft, top: startTop }

  const startX = e.clientX
  const startY = e.clientY

  const onMouseMove = (moveEvent: MouseEvent) => {
    const deltaX = moveEvent.clientX - startX
    const deltaY = moveEvent.clientY - startY
    dragOffset.value = { left: startLeft + deltaX, top: startTop + deltaY }
  }

  const onMouseUp = () => {
    isDraggingInspector.value = false
    window.removeEventListener('mousemove', onMouseMove)
    window.removeEventListener('mouseup', onMouseUp)
  }

  window.addEventListener('mousemove', onMouseMove)
  window.addEventListener('mouseup', onMouseUp)
}

// 切换节点时重置拖拽偏移
watch(() => props.workbench.selectedNode?.id, () => {
  dragOffset.value = { left: 0, top: 0 }
})

function onCanvasClick() {
  props.workbench.clearSelectedNode?.()
  props.workbench.setInspectorAnchor?.(null)
}

const floatingInspectorStyle = computed(() => {
  const anchor = props.workbench.inspectorAnchor ?? null
  if (!anchor || typeof anchor !== 'object' || !('left' in anchor)) return {}
  if (typeof window === 'undefined') return {}

  const winW = window.innerWidth
  const winH = window.innerHeight
  const panelWidth = Math.min(INSPECTOR_WIDTH, Math.max(0, winW - VIEWPORT_PADDING * 2))
  const panelMaxH = Math.min(INSPECTOR_MAX_HEIGHT_PX, winH * 0.7)
  const minLeft = VIEWPORT_PADDING
  const maxLeft = Math.max(minLeft, winW - panelWidth - VIEWPORT_PADDING)

  let left: number
  let top: number

  // 拖拽后使用拖拽位置
  if (dragOffset.value.left !== 0 || dragOffset.value.top !== 0) {
    left = Math.max(minLeft, Math.min(dragOffset.value.left, maxLeft))
    top = Math.max(VIEWPORT_PADDING, Math.min(dragOffset.value.top, winH - VIEWPORT_BOTTOM_PADDING))
  } else {
    const rightOfNode = anchor.left + anchor.width + INSPECTOR_GAP
    const leftOfNode = anchor.left - panelWidth - INSPECTOR_GAP
    if (rightOfNode + panelWidth <= winW - VIEWPORT_PADDING) {
      left = Math.max(minLeft, rightOfNode)
    } else if (leftOfNode >= minLeft) {
      left = leftOfNode
    } else {
      left = Math.max(minLeft, Math.min(rightOfNode, maxLeft))
    }

    const desiredTop = anchor.top
    const minTop = VIEWPORT_PADDING
    const maxTop = winH - panelMaxH - VIEWPORT_BOTTOM_PADDING
    top = Math.max(minTop, Math.min(desiredTop, maxTop))
  }

  return {
    position: 'fixed' as const,
    left: `${left}px`,
    top: `${top}px`,
    width: `${panelWidth}px`,
    maxHeight: 'min(600px, 70vh)',
    zIndex: 1050
  }
})
</script>

<style scoped>
.workflow-workbench-layout,
.workflow-container {
  display: flex;
  flex-direction: column;
  height: 100%;
  width: 100%;
  background-color: var(--bg-color);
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
  background: var(--card-bg);
  backdrop-filter: blur(10px);
  padding: 12px 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid var(--card-border);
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
  color: var(--text-color);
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

/* 右侧面板：运行与结果（工具感、暖灰、单色强调） */
.run-panel {
  flex-shrink: 0;
  width: 420px;
  min-width: 320px;
  --run-panel-bg: var(--panel-bg);
  --run-panel-border: var(--card-border);
  --run-panel-accent: var(--el-color-primary);
  --run-panel-text: var(--text-color);
  --run-panel-muted: var(--text-color-secondary);
  background: var(--run-panel-bg);
  border-left: 1px solid var(--run-panel-border);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.run-panel--right {
  overflow-y: auto;
  overflow-x: hidden;
  padding: 20px 18px;
}

.run-panel-wrap {
  display: flex;
  flex-direction: column;
  gap: 18px;
  height: 100%;
  min-height: 0;
}

.run-panel-header {
  flex-shrink: 0;
  padding: 10px 12px 8px 14px;
  border-left: 3px solid var(--run-panel-accent);
}

.run-panel-tabs {
  display: flex;
  gap: 2px;
  margin-bottom: 6px;
}

.run-panel-tab {
  padding: 6px 12px;
  font-size: 13px;
  font-weight: 500;
  color: var(--run-panel-muted);
  background: transparent;
  border: none;
  border-radius: 4px;
  cursor: pointer;
  transition: color 0.15s, background 0.15s;
}

.run-panel-tab:hover {
  color: var(--run-panel-text);
  background: var(--el-fill-color);
}

.run-panel-tab.active {
  color: var(--run-panel-accent);
  background: var(--student-accent-soft);
}

.run-panel-desc {
  margin: 0;
  font-size: 12px;
  color: var(--run-panel-muted);
  line-height: 1.5;
  padding-left: 2px;
}

.run-panel-body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.run-panel-body > * {
  min-height: 0;
}

.run-panel-task-desc {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 0;
  background: var(--task-sheet-bg, #faf8f5);
  display: flex;
  flex-direction: column;
}

.task-desc-doc-header {
  flex-shrink: 0;
  padding: 14px 14px 12px;
  background: var(--card-bg);
  border-bottom: 1px solid var(--card-border);
}

.task-desc-doc-label {
  display: block;
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.14em;
  color: var(--task-sheet-accent, #0c5c54);
  text-transform: uppercase;
  margin-bottom: 4px;
}

.task-desc-doc-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--task-sheet-text, #1c1b19);
  letter-spacing: -0.01em;
  line-height: 1.35;
}

.task-desc-doc-rule {
  margin-top: 10px;
  height: 0;
  border-top: 2px solid var(--task-sheet-accent, #0c5c54);
  width: 28px;
}

.task-desc-actions {
  flex-shrink: 0;
  padding: 6px 14px 8px;
  font-size: 12px;
  color: var(--task-sheet-muted, #6b6560);
}

.task-desc-action-btn {
  padding: 0;
  font-size: 12px;
  color: var(--task-sheet-accent, #0c5c54);
  background: none;
  border: none;
  cursor: pointer;
}

.task-desc-action-btn:hover {
  text-decoration: underline;
}

.task-desc-action-sep {
  margin: 0 8px;
  color: var(--task-sheet-border, #e8e4de);
}

.task-desc-sections {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 0 14px 14px;
}

.task-desc-section {
  border: 1px solid var(--task-sheet-border, #e8e4de);
  border-radius: 4px;
  margin-bottom: 10px;
  background: var(--card-bg);
  overflow: hidden;
}

.task-desc-section:last-child {
  margin-bottom: 0;
}

.task-desc-section-summary {
  display: flex;
  align-items: center;
  width: 100%;
  padding: 10px 12px;
  font-size: 13px;
  font-weight: 600;
  color: var(--task-sheet-text, #1c1b19);
  background: var(--panel-bg);
  border: none;
  cursor: pointer;
  text-align: left;
  transition: background 0.15s;
}

.task-desc-section-summary:hover {
  background: var(--panel-hover);
}

.task-desc-section-icon {
  flex-shrink: 0;
  margin-right: 8px;
  font-size: 14px;
  color: var(--task-sheet-accent, #0c5c54);
}

.task-desc-section-title {
  flex: 1;
  min-width: 0;
}

.task-desc-section-body {
  padding: 12px 14px 14px;
  border-top: 1px solid var(--task-sheet-border, #e8e4de);
}

.task-desc-sheet-inner {
  padding: 14px;
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}

.run-panel-slot-wrap {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.run-panel-slot-wrap > * {
  min-height: 0;
}

.execution-log-strip-wrap {
  flex-shrink: 0;
  height: 120px;
  min-height: 90px;
  max-height: 200px;
  border-top: 1px solid var(--card-border);
  overflow: hidden;
  display: flex;
  flex-direction: column;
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

.workbench-canvas-row {
  flex: 1;
  display: flex;
  min-height: 0;
  overflow: hidden;
}

.canvas-main {
  flex: 1;
  position: relative;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.canvas-wrapper {
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

.toolbar-badge :deep(.el-badge__content) {
  font-size: 10px;
}
.floating-actions {
  position: absolute;
  left: 12px;
  top: 12px;
  z-index: 4;
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.node-library-trigger {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

/* 右侧面板内「任务描述」：实验任务书版式 */
.task-desc-body {
  font-family: "Noto Serif SC", "Source Han Serif SC", "SimSun", serif;
  font-size: 14px;
  line-height: 1.75;
  color: var(--task-sheet-text, #1c1b19);
}

.task-desc-body :deep(h1) {
  font-size: 1.25em;
  font-weight: 700;
  margin: 1.25em 0 0.5em;
  color: var(--task-sheet-text, #1c1b19);
  border-bottom: 1px solid var(--task-sheet-border, #e8e4de);
  padding-bottom: 0.35em;
}

.task-desc-body :deep(h2),
.task-desc-body :deep(h3) {
  font-size: 1.1em;
  font-weight: 600;
  margin: 1.1em 0 0.45em;
  color: var(--task-sheet-text, #1c1b19);
}

.task-desc-body :deep(p) {
  margin: 0 0 0.85em;
}

.task-desc-body :deep(ul),
.task-desc-body :deep(ol) {
  padding-left: 1.6em;
  margin: 0 0 0.85em;
}

.task-desc-body :deep(li) {
  margin-bottom: 0.25em;
}

.task-desc-body :deep(blockquote) {
  margin: 0.85em 0;
  padding: 0.5em 0 0.5em 1em;
  border-left: 3px solid var(--task-sheet-accent);
  background: var(--student-accent-soft);
  color: var(--task-sheet-muted);
}

.task-desc-body :deep(pre) {
  font-family: ui-monospace, "Cascadia Code", "Source Code Pro", monospace;
  font-size: 12px;
  line-height: 1.5;
  background: var(--panel-bg);
  padding: 12px 14px;
  border-radius: 2px;
  overflow-x: auto;
  margin: 0.85em 0;
  border: 1px solid var(--card-border);
}

.task-desc-body :deep(code) {
  font-family: ui-monospace, "Cascadia Code", "Source Code Pro", monospace;
  font-size: 0.92em;
  background: var(--panel-bg);
  padding: 2px 5px;
  border-radius: 2px;
  border: 1px solid var(--card-border);
}

.task-desc-body :deep(a) {
  color: var(--task-sheet-accent);
  text-decoration: underline;
  text-underline-offset: 2px;
}

.task-desc-body :deep(hr) {
  border: none;
  border-top: 1px solid var(--task-sheet-border, #e8e4de);
  margin: 1.25em 0;
}

.task-desc-empty {
  font-family: "Noto Serif SC", "Source Han Serif SC", serif;
  font-size: 14px;
  color: var(--task-sheet-muted, #6b6560);
  padding: 32px 0;
  text-align: center;
  font-style: italic;
}

.floating-inspector {
  background: var(--card-bg);
  backdrop-filter: blur(10px);
  -webkit-backdrop-filter: blur(10px);
  box-shadow: 0 8px 32px rgba(0, 0, 0, 0.12);
  border-radius: 12px;
  border: 1px solid var(--config-panel-border, rgba(232, 236, 240, 0.9));
  display: flex;
  flex-direction: column;
  overflow: hidden;
  max-height: min(600px, 70vh);
}

.drawer-header {
  flex-shrink: 0;
  position: relative;
  display: flex;
  align-items: stretch;
  border-bottom: 1px solid var(--config-panel-border, rgba(232, 236, 240, 0.9));
  background: var(--card-bg);
  backdrop-filter: blur(8px);
  cursor: grab;
  user-select: none;
}

.floating-inspector.is-dragging .drawer-header {
  cursor: grabbing;
}

.floating-inspector.is-dragging {
  user-select: none;
}

.drawer-header-accent {
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 3px;
  background: var(--inspector-accent, var(--el-color-primary, #00b578));
  border-radius: 12px 0 0 0;
}

.drawer-header-inner {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 14px 20px 14px 20px;
  min-width: 0;
}

.drawer-header-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.drawer-header-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--config-title-color, #0f172a);
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.drawer-header-subtitle {
  font-size: 11px;
  color: var(--config-tip-color, #64748b);
  letter-spacing: 0.02em;
}

.drawer-header-icon {
  font-size: 16px;
  color: var(--config-label-color, #475569);
}

.drawer-header .close-btn {
  font-size: 18px;
  color: var(--config-tip-color, #64748b);
  cursor: pointer;
  padding: 4px;
  border-radius: 6px;
  transition: color 0.15s ease, background 0.15s ease;
}

.drawer-header .close-btn:hover {
  color: var(--config-title-color, #0f172a);
  background: var(--config-section-bg, #fafbfc);
}

.floating-inspector .drawer-content {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  -webkit-overflow-scrolling: touch;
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
  color: var(--text-color);
}

.empty-content p {
  margin: 0;
  color: var(--text-color-secondary);
}

.empty-icon {
  font-size: 48px;
  color: var(--text-color-secondary);
  margin-bottom: 16px;
}

.empty-loading-icon {
  font-size: 36px;
  color: var(--panel-accent);
  margin-bottom: 12px;
}

/* 演练准备加载动画 */
.loading-prepare {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 20px;
}

.loading-orb {
  position: relative;
  width: 64px;
  height: 64px;
}

.orb-ring {
  position: absolute;
  border-radius: 50%;
  border: 2px solid transparent;
  animation: orb-rotate 2s linear infinite;
}

.orb-ring--outer {
  inset: 0;
  border-top-color: #0d5c54;
  border-right-color: #0d9488;
}

.orb-ring--middle {
  inset: 8px;
  border-bottom-color: rgba(13, 92, 84, 0.5);
  border-left-color: rgba(13, 148, 136, 0.3);
  animation-duration: 1.5s;
  animation-direction: reverse;
}

.orb-ring--inner {
  inset: 18px;
  border-top-color: rgba(13, 148, 136, 0.6);
  border-right-color: rgba(13, 148, 136, 0.8);
  animation-duration: 1s;
}

.orb-core {
  position: absolute;
  inset: 24px;
  background: radial-gradient(circle, #0d9488 0%, #0d5c54 100%);
  border-radius: 50%;
  animation: core-pulse 1.2s ease-in-out infinite;
}

@keyframes orb-rotate {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}

@keyframes core-pulse {
  0%, 100% {
    transform: scale(0.9);
    opacity: 0.7;
  }
  50% {
    transform: scale(1.1);
    opacity: 1;
  }
}

.loading-title {
  margin: 0;
  font-size: 18px;
  font-weight: 500;
  color: var(--text-color);
  letter-spacing: 0.02em;
  display: flex;
  gap: 4px;
}

.loading-title-word {
  display: inline-block;
  animation: title-wave 2s ease-in-out infinite;
  color: var(--panel-muted);
}

.loading-title-word:nth-child(1) { animation-delay: 0s; }
.loading-title-word:nth-child(2) { animation-delay: 0.08s; }
.loading-title-word:nth-child(3) { animation-delay: 0.16s; }
.loading-title-word:nth-child(4) { animation-delay: 0.24s; }
.loading-title-word:nth-child(5) { animation-delay: 0.32s; }
.loading-title-word:nth-child(6) { animation-delay: 0.4s; }
.loading-title-word:nth-child(7) { animation-delay: 0.6s; color: #0d9488; }
.loading-title-word:nth-child(8) { animation-delay: 0.8s; color: #0d9488; }
.loading-title-word:nth-child(9) { animation-delay: 1s; color: #0d9488; }

@keyframes title-wave {
  0%, 100% {
    opacity: 0.5;
    transform: translateY(0);
  }
  50% {
    opacity: 1;
    transform: translateY(-2px);
    color: #0d5c54;
  }
}

/* 节点库 Popover：高度缩短，内容可滚动 */
.node-library-popover-inner {
  max-height: 320px;
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}

.node-library-popover-inner :deep(.node-sidebar-root) {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.node-library-popover-inner :deep(.sidebar-list) {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}

.node-library-popover-hint {
  font-size: 11px;
  color: var(--text-color-secondary, #64748b);
  margin-bottom: 8px;
  flex-shrink: 0;
}
</style>

<style>
/* 节点库 Popover 容器（popper 挂到 body，需全局样式） */
.node-library-popover.el-popper {
  max-height: 360px;
  padding: 12px 10px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
</style>
