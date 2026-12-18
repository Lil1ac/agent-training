<template>
  <div class="workflow-container workflow-workbench-layout" :class="{ 'practice-workbench': workbench.practice }">
    <div class="center-content">
      <!-- 共用：顶部栏（标题 + 标签 + 右侧按钮插槽） -->
      <header class="workbench-header-bar" v-if="workbench.hasContent">
        <div class="task-identity">
          <span class="task-emblem" aria-hidden="true"><el-icon><Share /></el-icon></span>
          <div class="task-heading">
            <span class="task-mode">{{ workbench.headerTagLabel }}</span>
            <h1 class="current-task-title" :title="workbench.headerTitle">{{ workbench.headerTitle }}</h1>
          </div>
        </div>
        <div class="header-right">
          <slot name="header-actions" />
        </div>
      </header>

      <div class="workbench-main" v-if="workbench.hasContent">
        <div class="workbench-top">
          <aside v-if="!workbench.isStandardMode" class="experiment-library" :class="{ 'shelf-open': shelfOpen,'reading-mode':reading }">
            <div v-if="workbench.practice" class="shelf-tabs">
              <button type="button" :aria-pressed="!reading" @click="toggleReading(false)">节点与工具</button>
              <button type="button" :aria-pressed="reading" @click="toggleReading(true)">固定题面</button>
            </div>
            <div v-if="reading" class="left-statement"><slot name="problem" /></div>
            <NodeSidebar v-show="!reading" class="experiment-nodes" learn :grading="!!workbench.practice"
              @insert="insertNode" :selected-node="workbench.selectedNode" />
            <TeachingTools v-show="!reading" :selected="workbench.selectedNode" :preferred="workbench.preferredTools" :readonly="workbench.canvasReadOnly"
              @attach="(id, name) => workflowCanvasRef?.attachTool(id, name)" />
          </aside>
          <div class="workbench-left">
            <div class="step-content immersive-canvas-container">
              <div class="workbench-canvas-row">
                <!-- 画布与浮动层（节点库改为点击弹出） -->
                <div class="canvas-main">
                  <div class="canvas-toolbar" :class="{ 'is-standard': workbench.isStandardMode }" role="group" aria-label="工作流编辑工具">
                    <el-button v-if="!workbench.isStandardMode" class="shelf-toggle" :aria-expanded="shelfOpen"
                      @click="shelfOpen=!shelfOpen">{{ shelfOpen?'收起节点库':'节点库' }}</el-button>
                    <el-popover v-else
                      ref="nodeLibrary"
                      @show="listenForLibraryEscape"
                      @hide="stopLibraryListener"
                      placement="bottom-start"
                      :width="280"
                      trigger="click"
                      popper-class="node-library-popover"
                      :show-arrow="false"
                    >
                      <template #reference>
                        <el-button type="default" plain class="node-library-trigger">
                          <el-icon><Plus /></el-icon>
                          <span>节点库</span>
                        </el-button>
                      </template>
                      <div class="node-library-popover-inner">
                        <div class="node-library-popover-hint">拖拽到画布添加</div>
                        <NodeSidebar
                          :step-allowed-node-types="workbench.stepAllowedNodeTypes"
                          :selected-node="workbench.selectedNode"
                          hide-header
                        />
                      </div>
                    </el-popover>
                    <slot name="toolbar" />
                  </div>
                  <div class="canvas-wrapper">
                    <WorkflowCanvas
                      ref="workflowCanvasRef"
                      workbench-view
                      :teaching-tools="!workbench.isStandardMode"
          :grading="!!workbench.practice"
                      :read-only="workbench.canvasReadOnly"
                      :step-policy="workbench.canvasStepPolicy"
                      :current-step="workbench.canvasCurrentStep"
                      :node-execution-by-node-id="workbench.nodeExecutionByNodeId"
                      :focus-node-id="workbench.focusNodeId"
                      :breakpoint-node-ids="[]"
                      :highlight-node-ids="workbench.highlightNodeIds ?? []"
                      :highlight-edge-ids="workbench.highlightEdgeIds ?? []"
                      :workflow-mode="workbench.workflowMode"
                      :selected-node="workbench.selectedNode"
                      @node-select="workbench.onNodeSelect"
                      @inspector-anchor="workbench.setInspectorAnchor?.($event)"
                      @canvas-click="onCanvasClick"
                    />
                  </div>
                  <!-- 同一份步骤状态可固定到侧栏，也可移回画布拖动。 -->
                  <Teleport v-if="!workbench.practice" :to="guideDock || 'body'" :disabled="guideFloating || !guideDock">
                    <TaskGuidePanel
                      :docked="!guideFloating"
                      :complete-in-toolbar="workbench.isStandardMode"
                      @toggle-dock="guideFloating = !guideFloating"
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
                  </Teleport>
                  <!-- 共用：悬浮检查器（Teleport 到 body，zoom 跟随节点） -->
                  <Teleport to="body">
                    <transition name="slide-fade">
                      <div
                        v-if="!workbench.practice && workbench.selectedNode && workbench.inspectorAnchor"
                        ref="inspectorRef"
                        class="floating-inspector"
                        :class="{ 'is-dragging': isDraggingInspector }"
                        :style="floatingInspectorStyle"
                      >
                        <header class="drawer-header" @mousedown="onInspectorHeaderMouseDown">
                          <div class="drawer-header-inner">
                            <div class="drawer-header-text">
                              <span class="drawer-header-title">
                                <el-icon class="drawer-header-icon"><Setting /></el-icon>
                                节点配置
                              </span>
                            </div>
                            <button type="button" class="close-btn" aria-label="关闭节点配置" @mousedown.stop @click="workbench.clearSelectedNode"><el-icon><Close /></el-icon></button>
                          </div>
                        </header>
                        <div class="drawer-content">
                          <slot name="property-panel" :node="workbench.selectedNode" :workflow-mode="workbench.workflowMode" />
                        </div>
                      </div>
                    </transition>
                  </Teleport>
                </div>
              </div>
            </div>
            <slot name="practice-bench" />
            <!-- 共用：执行流条（两模式同一套，运行中高亮与点击联动） -->
            <div class="execution-log-strip-wrap">
              <ExecutionLogStrip
                :practice="workbench.practice"
                :practice-graph-changed="workbench.practiceGraphChanged"
                :log-entries="workbench.effectiveLogEntries"
                :active-node-id="workbench.activeNodeId"
                :paused-at-node-id="workbench.pausedAtNodeId"
                :trace="workbench.trace"
                :workflow-mode="workbench.workflowMode"
                @node-click="workbench.onStripNodeClick"
              />
            </div>
          </div>
          <!-- 共用：右侧面板（任务描述 / 运行与结果 可切换） -->
          <aside ref="runPanelRef" class="run-panel run-panel--right">
            <div ref="guideDock" class="guide-dock" v-show="!guideFloating" />
            <div class="run-panel-wrap">
              <header class="run-panel-header">
                <div class="run-panel-tabs">
                  <button v-if="workbench.practice && workbench.selectedNode" type="button" class="run-panel-tab"
                    :class="{ active: rightPanelTab === 'config' }" :aria-pressed="rightPanelTab === 'config'"
                    @click="rightPanelTab='config'"><el-icon><Setting /></el-icon>配置</button>
                  <button
                    v-if="!reading"
                    type="button"
                    class="run-panel-tab"
                    :class="{ active: rightPanelTab === 'task-desc' }"
                    :aria-pressed="rightPanelTab === 'task-desc'"
                    @click="rightPanelTab = 'task-desc'"
                  >
                    <el-icon aria-hidden="true"><Document /></el-icon>{{ workbench.practice ? '题面' : '任务描述' }}
                  </button>
                  <button
                    type="button"
                    class="run-panel-tab"
                    :class="{ active: rightPanelTab === 'run-result' }"
                    :aria-pressed="rightPanelTab === 'run-result'"
                    @click="rightPanelTab = 'run-result'"
                  >
                    <el-icon aria-hidden="true"><VideoPlay /></el-icon>{{ workbench.practice ? '试运行' : '运行与结果' }}
                  </button>
                </div>
              </header>
              <div class="run-panel-body">
                <div v-if="workbench.practice && workbench.selectedNode" v-show="rightPanelTab === 'config'" class="practice-config">
                  <details v-if="selectedGuide">
                    <summary>{{ selectedGuide[0] }} · 概念与示例</summary>
                    <p>{{ selectedGuide[2] }}</p>
                  </details>
                  <div class="practice-inspector">
                    <slot name="property-panel" :node="workbench.selectedNode" :workflow-mode="workbench.workflowMode" />
                  </div>
                </div>
                <div v-if="!reading" v-show="rightPanelTab === 'task-desc'" class="run-panel-task-desc">
                  <el-button v-if="workbench.practice" class="pin-problem" link type="primary" @click="toggleReading(true)">把题面固定在左侧</el-button>
                  <slot name="problem">
                  <template v-if="taskDescriptionSections.length > 0">
                    <div v-if="taskDescriptionSections.length > 1" class="task-desc-actions">
                      <span class="task-desc-chapters">{{ taskDescriptionSections.length }} 个章节</span>
                      <button type="button" class="task-desc-action-btn" @click="expandAllSections(true)">全部展开</button>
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
                    <div class="task-desc-sheet-inner task-desc-body" v-html="taskDescriptionHtml" />
                  </template>
                  <div v-else class="task-desc-empty">当前任务暂无描述。</div>
                  </slot>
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
        size="min(1100px, 100vw)"
        class="run-history-drawer"
        destroy-on-close
        @open="workbench.onRunHistoryDrawerOpen"
      >
        <slot name="run-history-drawer" />
      </el-drawer>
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
import { ArrowDown, ArrowRight, Close, Document, Plus, Setting, Share, VideoPlay } from '@element-plus/icons-vue'
import { renderMarkdown, splitMarkdownByHeadings } from '@/utils/markdown'
import type { MarkdownSection } from '@/utils/markdown'
import WorkflowCanvas from './WorkflowCanvas.vue'
import NodeSidebar from './NodeSidebar.vue'
import TeachingTools from './TeachingTools.vue'
import { nodeGuide } from './nodeGuide'
import TaskGuidePanel, { type GuideStep } from './TaskGuidePanel.vue'
import ExecutionLogStrip from '@/components/experiment-analysis/ExecutionLogStrip.vue'
export interface WorkbenchLayoutContext {
  hasContent: boolean
  isStandardMode: boolean
  headerTitle: string
  headerTagLabel: string
  practice?: boolean
  practiceGraphChanged?: boolean
  preferredTools?: string[]
  headerTagType: 'primary' | 'info' | 'success' | 'warning' | 'danger'
  canvasReadOnly: boolean
  canvasStepPolicy?: any
  canvasCurrentStep?: any
  nodeExecutionByNodeId: Record<string, any>
  focusNodeId: string | null
  highlightNodeIds?: string[]
  /** 配置气泡打开时高亮的边 id 列表（与选中节点相连的边），画布上会加粗/发光 */
  highlightEdgeIds?: string[]
  /** 当前任务/视图的 工作流模式（如 chat），据此判断是否为聊天工作流 */
  workflowMode?: string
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
  /** 悬浮检查器锚点（视口坐标 px），由 Canvas 在 node-click 及 zoom/move 后写入 */
  inspectorAnchor?: { left: number; top: number; width: number; height: number } | null
  /** 设置悬浮检查器锚点 */
  setInspectorAnchor?: (rect: { left: number; top: number; width: number; height: number } | null) => void
  /** 步骤被点击时（画布定位到该步骤关联节点并打开检查器） */
  onStepClick?: (step: GuideStep, index: number) => void
  /** 聚焦到指定节点（定位 + 选中 + 打开检查器） */
  focusNodeById?: (nodeId: string) => void
  /** 当前任务描述（Markdown），用于右侧面板「任务描述」Tab */
  taskDescription?: string
  /** 实验进展是否全部完成：true 时右侧默认显示「运行与结果」，否则默认「任务描述」 */
  guideAllCompleted?: boolean
}

import { computed, onMounted, onUnmounted, ref, unref, watch } from 'vue'

const props = defineProps<{ workbench: WorkbenchLayoutContext }>()
const workbench = computed(() => props.workbench)
const runPanelRef = ref<HTMLElement | null>(null)
const guideDock = ref<HTMLElement | null>(null)
const guideFloating = ref(false)
const nodeLibrary = ref<{ hide: () => void } | null>(null)

// 节点库会覆盖左侧节点，拖拽时焦点可能仍在画布上。
function onLibraryKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape') nodeLibrary.value?.hide()
}
function listenForLibraryEscape() {
  window.addEventListener('keydown', onLibraryKeydown)
}
function stopLibraryListener() {
  window.removeEventListener('keydown', onLibraryKeydown)
}
onUnmounted(stopLibraryListener)

const workflowCanvasRef = ref<InstanceType<typeof WorkflowCanvas> | null>(null)

/** 右侧面板当前 Tab：实验进展未完成默认任务描述，完成后默认运行与结果；用户可自由切换 */
const defaultRightPanelTab = computed(() =>
  props.workbench.guideAllCompleted ? 'run-result' : 'task-desc'
)
const shelfOpen = ref(false)
const reading=ref(false)
function toggleReading(value:boolean) {
  reading.value=value
  if(value) {
    shelfOpen.value=true
    if(rightPanelTab.value==='task-desc') rightPanelTab.value=props.workbench.selectedNode?'config':'run-result'
  } else if(!props.workbench.selectedNode) rightPanelTab.value='task-desc'
}
function insertNode(type:string) {
  workflowCanvasRef.value?.insertInView(type)
  shelfOpen.value=false
}

const selectedGuide = computed(() => nodeGuide[props.workbench.selectedNode?.data?.type])
const rightPanelTab = ref<'task-desc' | 'run-result' | 'config'>(defaultRightPanelTab.value)
watch(() => props.workbench.selectedNode, node => {
  if (!props.workbench.practice) return
  if (node) rightPanelTab.value = 'config'
  else if (rightPanelTab.value === 'config') rightPanelTab.value = 'run-result'
})

watch(
  () => defaultRightPanelTab.value,
  () => {
    rightPanelTab.value = reading.value ? 'run-result' : defaultRightPanelTab.value
  },
  { immediate: true }
)

watch(
  () => props.workbench.effectiveLogEntries?.length ?? 0,
  (length, previousLength) => {
    // 运行开始后自动切到结果页，让 SSE 节点状态和输出在右侧即时可见。
    if (length > 0 && previousLength === 0) rightPanelTab.value = 'run-result'
  }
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

function onStepClick(step: GuideStep, index: number) {
  const nodeId = step.targetNodeId
  if (nodeId) focusNodeById(nodeId)
  props.workbench.onStepClick?.(step, index)
}

function showRunPanel() {
  rightPanelTab.value = 'run-result'
}

defineExpose({ runPanelRef, focusNodeById, showRunPanel })

const showGuideValue = computed(() => unref(props.workbench.showGuide))
const drawerVisibleValue = computed(() => unref(props.workbench.runHistoryDrawerVisible))
function setDrawerVisible(v: boolean) {
  const r = (props.workbench as { runHistoryDrawerVisible?: { value?: boolean } }).runHistoryDrawerVisible
  if (r && typeof r === 'object' && 'value' in r) (r as { value: boolean }).value = v
}

function setShowGuide(v: boolean) {
  const s = (props.workbench as { showGuide?: { value?: boolean } }).showGuide
  if (s && typeof s === 'object' && 'value' in s) (s as { value: boolean }).value = v
}

/** 为节点表单保留足够宽度；窄视口下会在定位时自动收缩 */
const INSPECTOR_WIDTH = 420
const INSPECTOR_GAP = 10
/** 面板最大高度（与 CSS max-height 一致），用于计算不超出视口 */
const INSPECTOR_MAX_HEIGHT_PX = 600
const VIEWPORT_PADDING = 16
const VIEWPORT_BOTTOM_PADDING = 24

// 拖拽状态
const inspectorRef = ref<HTMLElement | null>(null)
const isDraggingInspector = ref(false)
const dragOffset = ref({ left: 0, top: 0 })

// 已打开的面板也要随窗口缩放重新定位，否则桌面坐标会落在手机视口外。
const viewport = ref({ width: window.innerWidth, height: window.innerHeight })
function updateViewport() {
  viewport.value = { width: window.innerWidth, height: window.innerHeight }
}
onMounted(() => window.addEventListener('resize', updateViewport))
onUnmounted(() => window.removeEventListener('resize', updateViewport))

function onInspectorHeaderMouseDown(e: MouseEvent) {
  if (!inspectorRef.value || viewport.value.width <= 600) return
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

  const { width: winW, height: winH } = viewport.value
  if (winW <= 600) {
    // 窄屏下节点两侧没有检查器空间，固定在底部仍可看到上方画布。
    return { position: 'fixed' as const, left: '8px', right: '8px', bottom: '8px', maxHeight: '72dvh', zIndex: 1050 }
  }
  const panelWidth = Math.min(INSPECTOR_WIDTH, Math.max(0, winW - VIEWPORT_PADDING * 2))
  const panelMaxH = Math.min(INSPECTOR_MAX_HEIGHT_PX, winH * 0.7)
  const minLeft = VIEWPORT_PADDING
  const maxLeft = Math.max(minLeft, winW - panelWidth - VIEWPORT_PADDING)

  let left: number
  let top: number

  // 拖拽后使用拖拽位置
  if (dragOffset.value.left !== 0 || dragOffset.value.top !== 0) {
    left = Math.max(minLeft, Math.min(dragOffset.value.left, maxLeft))
    top = Math.max(VIEWPORT_PADDING, Math.min(dragOffset.value.top, winH - panelMaxH - VIEWPORT_BOTTOM_PADDING))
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
    left: `${Math.min(maxLeft, Math.max(minLeft, left))}px`,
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
  container: workbench / inline-size;
  background-color: var(--workbench-canvas);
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
  flex: none;
  min-height: 68px;
  box-sizing: border-box;
  padding: 10px clamp(16px, 2vw, 32px);
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px 18px;
  background: var(--student-surface);
  border-bottom: 1px solid var(--student-border);
}
.task-identity, .header-right {
  display: flex;
  min-width: 0;
  align-items: center;
  gap: 12px;
}
.task-identity { flex: 1 1 200px; }
.task-emblem {
  display: grid;
  place-items: center;
  flex: none;
  width: 38px;
  height: 38px;
  border-radius: 12px;
  background: var(--brand-solid);
  color: var(--brand-on-solid);
  font-size: 20px;
}
.task-heading { min-width: 0; }
.task-mode {
  color: var(--student-accent);
  font-size: 12px;
  font-weight: 600;
  line-height: 1.5;
}
.current-task-title {
  margin: 0;
  overflow: hidden;
  color: var(--student-text);
  font: 650 clamp(17px, 1.4vw, 21px)/1.45 var(--font-display);
  text-overflow: ellipsis;
  white-space: nowrap;
}
.header-right { flex-wrap: wrap; gap: 8px; }
.header-right :deep(.el-button) { margin: 0; }
.header-right :deep(.el-button:not(.practice-submit):not(:disabled)) {
  color: var(--student-muted);
  border-color: var(--student-border);
  background: var(--student-surface);
}
.header-right :deep(.el-button:not(.practice-submit):not(:disabled):hover) {
  color: var(--student-accent);
  background: var(--student-accent-soft);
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

.experiment-library { display:flex; flex-direction:column; width:clamp(193px,16vw,232px); min-height:0; flex:none;
  background:var(--student-surface); border-right:1px solid var(--student-border); overflow:hidden; }
.experiment-library .experiment-nodes { min-height:0; height:auto; flex:1; border-right:0; }
.shelf-tabs{display:flex;gap:3px;padding:8px;background:var(--student-surface);border-bottom:1px solid var(--student-border)}
.shelf-tabs button{font:inherit;font-size:12px;flex:1;border:none;background:none;color:var(--student-muted);padding:7px 2px;cursor:pointer;border-radius:6px}
.shelf-tabs button[aria-pressed=true]{background:var(--practice-soft);color:var(--practice-deep);font-weight:600}
.experiment-library.reading-mode{width:clamp(268px,22vw,355px)}
.left-statement{flex:1;min-height:0;overflow:auto;overscroll-behavior:contain;padding:4px 14px 22px}
.run-panel-task-desc .pin-problem{font-size:12px;margin:4px 0}
.shelf-toggle { display:none; }
.practice-config { height:100%; min-height:0; display:flex; flex-direction:column; overflow:hidden; }
.practice-config details { margin:2px 15px 8px; padding:10px 12px; border-radius:9px; background:var(--practice-paper);
  color:var(--practice-deep); font-size:12px; line-height:1.7; }
.practice-config summary { cursor:pointer; font-weight:600; }
.practice-config p { margin:6px 0 0; }
.practice-inspector { flex:1; min-height:0; overflow:auto; }
.practice-workbench .run-panel { width:clamp(315px,26.5vw,410px); }
.practice-workbench .run-panel-tab { padding-inline:4px; font-size:13px; }
.practice-workbench .run-panel-task-desc { padding-top:4px; }
@container workbench (max-width: 1100px) {
  .experiment-library { display:none; }
  .experiment-library.shelf-open { display:flex; position:absolute; top:52px; left:0; bottom:0; z-index:100; width:220px; box-shadow:var(--portal-float-shadow); }
  .experiment-library.shelf-open.reading-mode{width:min(330px,75vw)}
  .workbench-top { position:relative; }
  .shelf-toggle { display:inline-flex; }
}
.workbench-left {
  min-width: 0;
  min-height: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

/* 侧栏独立滚动，画布尺寸和滚轮缩放不随任务书内容变化。 */
.run-panel {
  box-sizing: border-box;
  width: clamp(285px, 25vw, 398px);
  flex: none;
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
  border-left: 1px solid var(--student-border);
  background: var(--student-surface);
  color: var(--student-text);
}
.guide-dock {
  display: flex;
  flex-direction: column;
  flex: 0 1 auto;
  min-height: 0;
  max-height: 48%;
  border-bottom: 1px solid var(--student-border);
}
.run-panel-wrap, .run-panel-body {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}
.run-panel-header { padding: 14px 16px 12px; }
.run-panel-tabs {
  display: flex;
  padding: 3px;
  gap: 4px;
  border-radius: 10px;
  background: var(--student-shell-bg);
}
.run-panel-tab {
  flex: 1;
  min-height: 34px;
  display: inline-flex;
  justify-content: center;
  align-items: center;
  gap: 7px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--student-muted);
  font: 500 13px/1.4 var(--font-body);
  cursor: pointer;
  transition: background 150ms, color 150ms;
}
.run-panel-tab:hover { color: var(--student-accent); }
.run-panel-tab.active {
  background: var(--student-surface);
  color: var(--student-accent);
  font-weight: 650;
  box-shadow: var(--workbench-control-shadow);
}
.run-panel-tab:focus-visible, .task-desc-action-btn:focus-visible, .task-desc-section-summary:focus-visible {
  outline: 2px solid var(--student-accent);
  outline-offset: -2px;
}
.run-panel-task-desc {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 0 18px 18px;
}
.task-desc-actions {
  display: flex;
  gap: 10px;
  align-items: center;
  padding: 5px 0 9px;
  color: var(--student-muted);
  font-size: 12px;
}
.task-desc-chapters { margin-right: auto; }
.task-desc-action-btn {
  padding: 3px 0;
  border: 0;
  background: transparent;
  color: var(--student-accent);
  font: inherit;
  cursor: pointer;
}
.task-desc-action-btn:hover { text-decoration: underline; }
.task-desc-section + .task-desc-section { border-top: 1px solid var(--student-border); }
.task-desc-section-summary {
  display: flex;
  align-items: center;
  width: 100%;
  padding: 12px 0;
  border: none;
  background: transparent;
  color: var(--student-text);
  font: 650 14px/1.5 var(--font-body);
  cursor: pointer;
  text-align: left;
}
.task-desc-section-summary:hover { color: var(--student-accent); }

.task-desc-section-icon {
  flex-shrink: 0;
  margin-right: 8px;
  font-size: 14px;
  color: var(--task-sheet-accent);
}

.task-desc-section-title {
  flex: 1;
  min-width: 0;
}

.task-desc-section-body { padding: 0 0 10px 22px; }
.task-desc-sheet-inner { padding: 8px 0; }

.run-panel-slot-wrap {
  flex: 1;
  min-height: 0;
  padding: 0 16px 16px;
  display: flex;
  flex-direction: column;
  overflow-y: auto;
  overflow-x: hidden;
}
.run-panel-slot-wrap :deep(.el-button--primary:not(.is-link):not(.is-disabled)) {
  color: var(--workbench-on-accent);
  background: var(--student-accent);
  border-color: var(--student-accent);
}
.run-panel-slot-wrap :deep(.el-button--primary.is-link) { color: var(--student-accent); }

/* 低高度窗口中优先滚动内容，不压扁输入区和发送操作。 */
.run-panel-slot-wrap > :deep(.run-input-result-panel) { flex: 1 0 auto; }

.execution-log-strip-wrap {
  flex-shrink: 0;
  height: clamp(100px, 12vh, 124px);
  min-height: 88px;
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
  container: canvas / inline-size;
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

.canvas-toolbar {
  z-index: 4;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  flex: none;
  gap: 6px 12px;
  padding: 9px clamp(12px, 1.5vw, 24px);
  border-bottom: 1px solid var(--student-border);
  background: var(--student-surface);
}
.canvas-toolbar :deep(.el-tag) {
  flex: 1 0 100%;
  height: auto;
  white-space: normal;
  padding-block: 6px;
  line-height: 1.55;
}
.canvas-toolbar :deep(.el-button-group) {
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
}
.canvas-toolbar :deep(.el-button-group .el-button),
.canvas-toolbar > :deep(.el-button) {
  float: none;
  margin: 0;
  border-radius: 7px;
}
.canvas-toolbar :deep(.el-button-group .el-button:not(.is-disabled):not(.el-button--primary):not(.el-button--success)) {
  background: transparent;
  border-color: transparent;
}
.canvas-toolbar :deep(.el-button-group .el-button:not(.is-disabled):not(.el-button--primary):not(.el-button--success):hover) {
  background: var(--student-hover);
  color: var(--student-text);
}
.canvas-toolbar :deep(.el-button--primary:not(.is-disabled)),
.canvas-toolbar :deep(.el-button--success:not(.is-disabled)) {
  background: var(--student-accent);
  border-color: var(--student-accent);
  color: var(--workbench-on-accent);
}
.canvas-toolbar .node-library-trigger {
  gap: 5px;
  border-color: transparent;
  color: var(--student-accent);
  background: var(--student-accent-soft);
  font-weight: 650;
}
.canvas-toolbar :deep(.el-button-group .el-button.is-disabled) {
  background: var(--student-shell-bg);
  color: var(--portal-subtle);
  border-color: transparent;
}
.canvas-toolbar :deep(.el-button--danger.is-plain:not(.is-disabled):not(:hover)) {
  color: var(--student-muted);
}
.canvas-toolbar .node-library-trigger:hover {
  border-color: var(--student-accent);
}
.canvas-toolbar :deep(.el-button--primary:not(.is-disabled):hover),
.canvas-toolbar :deep(.el-button--success:not(.is-disabled):hover) {
  background: var(--student-accent-hover);
  border-color: var(--student-accent-hover);
}
.canvas-toolbar :deep(.el-button-group .el-button--danger.is-plain:not(.is-disabled):hover) {
  color: var(--status-fail-color);
  background: var(--status-fail-bg);
}

/* 依据实际画布宽度排按钮，给侧栏、缩放和窄屏预留空间。 */
@container canvas (max-width: 620px) {
  .canvas-toolbar {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    padding: 8px 12px;
    gap: 5px;
  }
  .canvas-toolbar.is-standard { grid-template-columns: repeat(3, minmax(0, 1fr)); }
  .canvas-toolbar :deep(.el-tag) { grid-column: 1 / -1; }
  .canvas-toolbar :deep(.el-button-group) { display: contents; }
  .canvas-toolbar :deep(.el-button-group::before),
  .canvas-toolbar :deep(.el-button-group::after) { display: none; }
  .canvas-toolbar :deep(.el-button) {
    width: 100%;
    min-width: 0;
    padding-inline: 3px;
    font-size: 13px;
  }
}
@container canvas (max-width: 305px) {
  .canvas-toolbar.is-standard { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
.canvas-wrapper :deep(.workflow-canvas) { background: var(--workbench-canvas); }
.canvas-wrapper :deep(.vue-flow__controls) {
  overflow: hidden;
  border-radius: 9px;
  box-shadow: var(--workbench-control-shadow);
  border: 1px solid var(--student-border);
}
.canvas-wrapper :deep(.vue-flow__controls-button) {
  color: var(--student-muted);
  background: var(--student-surface);
  border-color: var(--student-border);
  fill: currentColor;
}

/* 右侧面板内「任务描述」：实验任务书版式 */
.task-desc-body {
  font-family: var(--font-body);
  font-size: 14px;
  line-height: 1.75;
  color: var(--task-sheet-text);
}

.task-desc-body :deep(h1) {
  font-size: 1.25em;
  font-weight: 700;
  margin: 1.25em 0 0.5em;
  color: var(--task-sheet-text);
  border-bottom: 1px solid var(--task-sheet-border);
  padding-bottom: 0.35em;
}

.task-desc-body :deep(h2),
.task-desc-body :deep(h3) {
  font-size: 1.1em;
  font-weight: 600;
  margin: 1.1em 0 0.45em;
  color: var(--task-sheet-text);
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
  border-top: 1px solid var(--task-sheet-border);
  margin: 1.25em 0;
}

.task-desc-empty {
  font-size: 14px;
  color: var(--student-muted);
  padding: 16px 0;
}

.floating-inspector {
  box-sizing: border-box;
  background: var(--student-surface);
  border: 1px solid var(--workbench-node-border);
  border-radius: 14px;
  box-shadow: var(--workbench-panel-shadow);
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
  border-bottom: 1px solid var(--config-panel-border);
  background: var(--config-section-bg);
  cursor: grab;
  user-select: none;
}

@media (max-width: 600px) { .floating-inspector .drawer-header { cursor: default; } }

.floating-inspector.is-dragging .drawer-header {
  cursor: grabbing;
}

.floating-inspector.is-dragging {
  user-select: none;
}


.drawer-header-inner {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 7px 12px 7px 18px;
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
  color: var(--config-title-color);
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.drawer-header-subtitle {
  font-size: 11px;
  color: var(--config-tip-color);
  letter-spacing: 0.02em;
}

.drawer-header-icon {
  font-size: 16px;
  color: var(--student-accent);
}

.drawer-header .close-btn {
  border: 0;
  background: transparent;
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  font-size: 18px;
  color: var(--config-tip-color);
  cursor: pointer;
  padding: 4px;
  border-radius: 6px;
  transition: color 0.15s ease, background 0.15s ease;
}

.drawer-header .close-btn:hover {
  color: var(--config-title-color);
  background: var(--config-section-bg);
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
  border-top-color: var(--student-accent);
  border-right-color: var(--portal-cyan);
}

.orb-ring--middle {
  inset: 8px;
  border-bottom-color: var(--portal-focus);
  border-left-color: color-mix(in srgb, var(--portal-cyan) 30%, transparent);
  animation-duration: 1.5s;
  animation-direction: reverse;
}

.orb-ring--inner {
  inset: 18px;
  border-top-color: color-mix(in srgb, var(--portal-cyan) 60%, transparent);
  border-right-color: color-mix(in srgb, var(--portal-cyan) 80%, transparent);
  animation-duration: 1s;
}

.orb-core {
  position: absolute;
  inset: 24px;
  background: radial-gradient(circle, var(--portal-cyan) 0%, var(--student-accent) 100%);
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
.loading-title-word:nth-child(7) { animation-delay: 0.6s; color: var(--portal-cyan); }
.loading-title-word:nth-child(8) { animation-delay: 0.8s; color: var(--portal-cyan); }
.loading-title-word:nth-child(9) { animation-delay: 1s; color: var(--portal-cyan); }

@keyframes title-wave {
  0%, 100% {
    opacity: 0.5;
    transform: translateY(0);
  }
  50% {
    opacity: 1;
    transform: translateY(-2px);
    color: var(--student-accent);
  }
}

/* 按实际工作区宽度排列，兼顾侧栏占位和浏览器缩放。 */
@container workbench (max-width: 760px) {
  .workbench-top { display: block; overflow-y: auto; }
  .practice-workbench .run-panel { width:100%; }
  .experiment-library.shelf-open { height: max(385px,55vh); bottom: auto; max-width:58vw; }
  .workbench-left { height: max(500px, 68vh); }
  .run-panel { width: 100%; border-left: 0; border-top: 1px solid var(--student-border); }
  .guide-dock { max-height: 330px; }
  .run-panel-wrap { flex: none; min-height: 320px; height: min(64vh, 560px); }
}

/* 节点库 Popover：高度缩短，内容可滚动 */
.node-library-popover-inner {
  max-height: min(52vh, 465px);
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
  font-size: 12px;
  color: var(--student-muted);
  padding: 0 10px 10px;
  border-bottom: 1px solid var(--student-border);
  margin-bottom: 4px;
  flex-shrink: 0;
}
</style>

<style>
/* 节点库 Popover 容器（popper 挂到 body，需全局样式） */
.node-library-popover.el-popper {
  max-height: calc(100dvh - 24px);
  max-width: calc(100vw - 20px);
  padding: 14px 10px 10px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
</style>
