<template>
  <div 
    ref="panelRef"
    class="guide-panel" 
    :class="{ collapsed: !show, docked, 'is-dragging': isDragging }"
    :style="docked ? undefined : panelStyle"
  >
    <!-- 头部：展开时横条；折叠时悬浮球 -->
    <div class="guide-heading-row">
      <button type="button" class="guide-header" :aria-expanded="show"
        :aria-label="show ? '收起实验进展' : '展开实验进展'" @click="togglePanel" @mousedown.stop="startDrag">
        <span class="header-title">
          <span class="header-icon-wrap">
            <el-icon><Notebook /></el-icon>
          </span>
          <span v-if="show || docked" class="header-label">实验进展</span>
        </span>
        <span v-if="(show || docked) && steps.length" class="guide-count" :aria-label="`已完成 ${completedCount} 步，共 ${steps.length} 步`">
          {{ completedCount }} / {{ steps.length }}
        </span>
        <el-icon v-if="show || docked" aria-hidden="true"><ArrowDown v-if="show" /><ArrowRight v-else /></el-icon>
      </button>
      <button v-if="show || docked" type="button" class="guide-dock-toggle"
        :aria-label="docked ? '浮动到画布' : '固定到侧栏'" :title="docked ? '浮动到画布' : '固定到侧栏'" @click="$emit('toggle-dock')">
        <el-icon><CopyDocument v-if="docked" /><Fold v-else /></el-icon>
      </button>
    </div>
    <div v-if="show && steps.length" class="guide-progress" aria-hidden="true">
      <span :style="{ width: (completedCount / steps.length * 100) + '%' }" />
    </div>

    <!-- Tab：步骤 | 建议输入（有建议输入插槽时显示） -->
    <div v-if="show && hasSuggestedInputSlot" class="guide-tabs">
      <button
        type="button"
        class="guide-tab"
        :class="{ active: activeTab === 'steps' }"
        @click="activeTab = 'steps'"
      >
        步骤
      </button>
      <button
        type="button"
        class="guide-tab"
        :class="{ active: activeTab === 'suggested' }"
        @click="activeTab = 'suggested'"
      >
        建议输入
      </button>
    </div>

    <!-- 内容区域 -->
    <div v-if="show" class="guide-content custom-scrollbar">
      <!-- Tab：建议输入 -->
      <div v-if="activeTab === 'suggested' && hasSuggestedInputSlot" class="guide-tab-content">
        <slot name="suggested-input" />
      </div>
      <!-- Tab：步骤 -->
      <div v-else-if="steps && steps.length > 0" class="step-list">
        <div 
          v-for="(step, index) in steps" 
          :key="index" 
          class="step-item"
          :class="{ 
            'is-active': step.status === 'active',
            'is-done': step.status === 'done',
            'is-wait': step.status === 'wait'
          }"
        >
          <div class="step-connector" v-if="index < steps.length - 1" aria-hidden="true" />

          <button type="button" class="step-header" :aria-expanded="expandedSteps.includes(index)" @click="toggleStep(index)">
            <span class="step-marker" :class="'step-marker--' + step.status">
              <template v-if="step.status === 'done'">
                <el-icon class="step-marker-icon"><CircleCheckFilled /></el-icon>
              </template>
              <template v-else>
                <span class="step-num">{{ index + 1 }}</span>
              </template>
            </span>
            <span class="step-title-row">
              <span class="step-title">{{ step.title }}</span>
              <span class="status-pill" :class="'status-pill--' + step.status">
                {{ getStatusText(step.status) }}
              </span>
            </span>
            <el-icon class="expand-icon" :class="{ 'is-expanded': expandedSteps.includes(index) }" aria-hidden="true">
              <ArrowRight />
            </el-icon>
          </button>

          <transition name="step-body">
            <div v-show="expandedSteps.includes(index)" class="step-body">
              <div class="step-guide-text">
                {{ step.guide }}
              </div>
              <div v-if="allowComplete && !completeInToolbar" class="step-actions-row">
                <button 
                  v-if="step.status !== 'done'"
                  type="button"
                  class="action-btn"
                  @click.stop="handleComplete(step, index)"
                >
                  <el-icon><Check /></el-icon>
                  <span>{{ step.canSkip ? '跳过' : '标记为完成' }}</span>
                </button>
                <span v-else class="completed-text">
                  <el-icon><CircleCheck /></el-icon>
                  <span>已完成</span>
                </span>
              </div>
            </div>
          </transition>
        </div>

        <div v-if="allowComplete && allStepsCompleted" class="all-completed-msg">
          <div class="all-completed-icon" aria-hidden="true">
            <el-icon><CircleCheckFilled /></el-icon>
          </div>
          <p class="all-completed-text">所有步骤已完成</p>
          <div class="all-completed-actions">
            <button v-if="showReset" type="button" class="reset-btn" @click="$emit('reset')">
              <el-icon><Refresh /></el-icon>
              <span>重设</span>
            </button>
            <slot name="all-completed-extra" />
          </div>
        </div>
        <div v-else-if="!allowComplete && steps && steps.length > 0" class="guide-readonly-hint">
          <el-icon class="hint-icon" aria-hidden="true"><InfoFilled /></el-icon>
          <span>步骤仅作参考，自由实验无需标记完成。</span>
        </div>
      </div>

      <div v-else class="empty-guide">
        <span class="empty-guide-dash">—</span>
        <span>暂无详细步骤</span>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, watch, computed, useSlots } from 'vue'
import { 
  Notebook, ArrowRight, ArrowDown, Check, CircleCheckFilled, 
  CircleCheck, Refresh, InfoFilled, CopyDocument, Fold
} from '@element-plus/icons-vue'

export interface GuideStep {
  id: string
  title: string
  guide: string
  status: 'wait' | 'active' | 'done'
  canSkip?: boolean
  /** 关联节点 ID，步骤点击时用于定位画布并打开检查器 */
  targetNodeId?: string
}

const props = withDefaults(defineProps<{
  steps: GuideStep[]
  show: boolean
  docked?: boolean
  /** 标准演练统一从工具栏完成当前步骤，自由实验支持逐项手动标记。 */
  completeInToolbar?: boolean
  /** 是否允许「标记为完成」/「重设」。标准模式 true，自由模式 false（仅作参考） */
  allowComplete?: boolean
  showReset?: boolean
}>(), {
  allowComplete: true,
  showReset: true
})

const emit = defineEmits<{
  (e: 'update:show', value: boolean): void
  (e: 'toggle-dock'): void
  (e: 'complete', step: GuideStep, index: number): void
  (e: 'reset'): void
  (e: 'step-click', step: GuideStep, index: number): void
}>()

const slots = useSlots()
const hasSuggestedInputSlot = computed(() => !!slots['suggested-input'])

/** 当前 Tab：steps | suggested */
const activeTab = ref<'steps' | 'suggested'>('steps')

// 状态
const panelRef = ref<HTMLElement | null>(null)
const completedCount = computed(() => props.steps.filter(step => step.status === 'done').length)
const expandedSteps = ref<number[]>([])
const isDragging = ref(false)

const panelStyle = reactive({
  left: '',
  top: '',
  right: '20px',
  bottom: '20px'
})

// 计算属性
const allStepsCompleted = computed(() => {
  return props.steps && props.steps.length > 0 && props.steps.every(s => s.status === 'done')
})

// 方法

const toggleStep = (index: number) => {
  const step = props.steps?.[index]
  if (step) emit('step-click', step, index)
  const i = expandedSteps.value.indexOf(index)
  if (i > -1) {
    expandedSteps.value.splice(i, 1)
  } else {
    expandedSteps.value.push(index)
  }
}

const getStatusText = (status: string) => {
  switch (status) {
    case 'active': return '进行中'
    case 'done': return '已完成'
    case 'wait': return '待开始'
    default: return status
  }
}

const handleComplete = (step: GuideStep, index: number) => {
  emit('complete', step, index)
}

// 自动展开进行中的步骤
watch(() => props.steps, (newSteps) => {
  if (newSteps) {
    newSteps.forEach((step, index) => {
      if (step.status === 'active' && !expandedSteps.value.includes(index)) {
        expandedSteps.value.push(index)
      }
    })
  }
}, { immediate: true, deep: true })

// 防止拖拽松手后触发 click 导致面板关闭
const isDraggingByClick = ref(false)
const DRAG_THRESHOLD = 5 // 超过该像素数视为拖拽，否则视为点击

// 拖拽逻辑
const startDrag = (e: MouseEvent) => {
  if (props.docked || !panelRef.value) return
  
  e.preventDefault()
  isDragging.value = true
  
  const rect = panelRef.value.getBoundingClientRect()
  const parentRect = panelRef.value.offsetParent?.getBoundingClientRect() || { left: 0, top: 0 }
  
  // 转换为相对位置
  const startLeft = rect.left - parentRect.left
  const startTop = rect.top - parentRect.top
  
  panelStyle.left = `${startLeft}px`
  panelStyle.top = `${startTop}px`
  panelStyle.right = 'auto'
  panelStyle.bottom = 'auto'
  
  const startX = e.clientX
  const startY = e.clientY
  
  const onMouseMove = (moveEvent: MouseEvent) => {
    const deltaX = moveEvent.clientX - startX
    const deltaY = moveEvent.clientY - startY
    // 发生明显位移时标记为“拖拽中”，松手后的 click 不再触发折叠
    if (Math.abs(deltaX) > DRAG_THRESHOLD || Math.abs(deltaY) > DRAG_THRESHOLD) {
      isDraggingByClick.value = true
    }
    panelStyle.left = `${startLeft + deltaX}px`
    panelStyle.top = `${startTop + deltaY}px`
  }
  
  const onMouseUp = () => {
    isDragging.value = false
    window.removeEventListener('mousemove', onMouseMove)
    window.removeEventListener('mouseup', onMouseUp)
    // 下一帧再清除，确保随后触发的 click 能读到“刚拖拽过”
    requestAnimationFrame(() => {
      setTimeout(() => {
        isDraggingByClick.value = false
      }, 0)
    })
  }
  
  window.addEventListener('mousemove', onMouseMove)
  window.addEventListener('mouseup', onMouseUp)
}
const togglePanel = () => {
  if (isDraggingByClick.value) return
  emit('update:show', !props.show)
}
</script>

<style scoped>
/* 固定到侧栏时参与布局。浮动时保持原有画布拖拽坐标。 */
.guide-panel {
  --guide-accent: var(--student-accent);
  --guide-bg: var(--student-surface);
  --guide-surface: var(--student-surface);
  --guide-border: var(--student-border);
  --guide-text: var(--student-text);
  --guide-text-muted: var(--student-muted);
  --guide-done: var(--status-success-color);
  --guide-active-bg: var(--student-accent-soft);
  position: absolute;
  z-index: 25;
  width: min(320px, calc(100% - 40px));
  max-height: calc(100% - 80px);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--guide-surface);
  border: 1px solid var(--guide-border);
  border-radius: 14px;
  box-shadow: var(--workbench-control-shadow);
}
.guide-panel.docked {
  position: static;
  width: 100%;
  min-height: 0;
  max-height: none;
  border: 0;
  border-radius: 0;
  box-shadow: none;
}
.guide-panel.is-dragging { user-select: none; }
.guide-panel.collapsed:not(.docked) { width: 44px; height: 44px; border-radius: 50%; }
.guide-heading-row {
  display: flex;
  flex: none;
  align-items: center;
  gap: 7px;
  padding: 10px 15px;
}
.guide-header, .guide-dock-toggle {
  display: inline-flex;
  align-items: center;
  border: 0;
  background: transparent;
  color: var(--guide-text-muted);
  cursor: pointer;
  font: inherit;
}
.guide-header { min-width: 0; flex: 1; gap: 8px; padding: 0; min-height: 32px; }
.guide-panel:not(.docked) .guide-header { cursor: grab; }
.guide-panel:not(.docked) .guide-header:active { cursor: grabbing; }
.guide-dock-toggle { height: 32px; width: 32px; justify-content: center; padding: 0; border-radius: 7px; }
.guide-dock-toggle:hover { background: var(--guide-active-bg); color: var(--guide-accent); }
.guide-header:focus-visible, .guide-dock-toggle:focus-visible { outline: 2px solid var(--guide-accent); }
.header-title { display: inline-flex; align-items: center; gap: 8px; margin-right: auto; }
.header-icon-wrap {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border-radius: 8px;
  background: var(--guide-active-bg);
  color: var(--guide-accent);
  font-size: 16px;
}
.header-label { color: var(--guide-text); font-size: 16px; font-weight: 650; }
.guide-count { font-size: 12px; font-variant-numeric: tabular-nums; }
.guide-progress { height: 3px; margin: 0 17px 6px; border-radius: 2px; flex: none; background: var(--guide-border); overflow: hidden; }
.guide-progress > span { display: block; height: 100%; background: var(--guide-accent); }
.guide-panel.collapsed:not(.docked) .guide-heading-row { padding: 0; }
.guide-panel.collapsed:not(.docked) .header-icon-wrap { width: 44px; height: 44px; }

/* Tab 栏 */
.guide-tabs {
  display: flex;
  gap: 0;
  padding: 0 10px;
  background: var(--guide-bg);
  border-bottom: 1px solid var(--guide-border);
  flex-shrink: 0;
}

.guide-tab {
  padding: 8px 12px;
  font-size: 12px;
  font-weight: 500;
  color: var(--guide-text-muted);
  background: none;
  border: none;
  border-bottom: 2px solid transparent;
  cursor: pointer;
  transition: color 0.15s ease, border-color 0.15s ease;
}

.guide-tab:hover {
  color: var(--guide-text);
}

.guide-tab.active {
  color: var(--guide-accent);
  border-bottom-color: var(--guide-accent);
}

.guide-tab-content {
  padding: 12px 14px 16px;
  min-height: 80px;
  max-height: 380px;
  overflow-y: auto;
}

/* 内容区 */
.guide-content {
  flex: 1;
  overflow-y: auto;
  padding: 10px 12px 14px;
  background: var(--guide-bg);
}

.step-list {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 0;
}

.step-item {
  position: relative;
  padding-bottom: 6px;
}

.step-item:last-child {
  padding-bottom: 0;
}

/* 步骤间连接线：待办虚线，已完成实线 */
.step-connector {
  position: absolute;
  left: 21px;
  top: 28px;
  bottom: 2px;
  width: 1.5px;
  background: repeating-linear-gradient(
    to bottom,
    var(--guide-border) 0,
    var(--guide-border) 4px,
    transparent 4px,
    transparent 8px
  );
  z-index: 0;
}

.step-item.is-done .step-connector {
  background: var(--guide-done);
  opacity: 0.5;
}

.step-item.is-active .step-connector {
  background: var(--guide-border);
}

/* 步骤行：数字/勾 + 标题 + 状态丸 */
.step-header {
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
  position: relative;
  z-index: 1;
  padding: 6px 8px;
  width: 100%;
  box-sizing: border-box;
  border: 0;
  border-radius: 9px;
  text-align: left;
  color: inherit;
  font: inherit;
  background: transparent;
  transition: background 0.15s ease;
}

.step-item.is-active .step-header { background: var(--guide-active-bg); }
.step-header:focus-visible { outline: 2px solid var(--guide-accent); }
.step-header:hover {
  background: var(--student-hover);
}

.step-marker {
  width: 26px;
  height: 26px;
  border-radius: 6px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  font-size: 12px;
  font-weight: 600;
  color: var(--guide-text-muted);
  background: var(--guide-surface);
  border: 1px solid var(--guide-border);
  transition: border-color 0.2s ease, background 0.2s ease, color 0.2s ease;
}

.step-marker--active {
  background: var(--guide-accent);
  border-color: var(--guide-accent);
  color: var(--workbench-on-accent);
}

.step-marker--done {
  background: var(--status-success-bg);
  border-color: var(--guide-done);
  color: var(--guide-done);
}

.step-marker-icon {
  font-size: 14px;
}

.step-num {
  line-height: 1;
}

.step-title-row {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.step-title {
  overflow-wrap: anywhere;
  font-size: 13px;
  font-weight: 500;
  color: var(--guide-text);
  line-height: 1.35;
}

.step-item.is-active .step-title {
  font-weight: 600;
}

.step-item.is-done .step-title {
  color: var(--guide-text-muted);
  text-decoration: line-through;
}

.status-pill {
  flex-shrink: 0;
  font-size: 11px;
  font-weight: 500;
  padding: 2px 6px;
  border-radius: 4px;
  letter-spacing: 0.01em;
}

.status-pill--wait {
  color: var(--guide-text-muted);
}

.status-pill--active {
  background: var(--guide-active-bg);
  color: var(--guide-accent);
}

.status-pill--done {
  background: var(--status-success-bg);
  color: var(--guide-done);
}

.expand-icon {
  font-size: 12px;
  color: var(--guide-text-muted);
  transition: transform 0.2s ease, color 0.15s ease;
}

.expand-icon.is-expanded {
  transform: rotate(90deg);
}

/* 步骤展开内容 */
.step-body-enter-active,
.step-body-leave-active {
  transition: opacity 0.18s ease, transform 0.18s ease;
}

.step-body-enter-from,
.step-body-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}

.step-body {
  margin-left: 46px;
  padding: 8px 8px 6px 0;
  overflow-wrap: anywhere;
  font-size: 13px;
}

.step-guide-text {
  color: var(--guide-text-muted);
  line-height: 1.55;
  padding: 0;
  margin-bottom: 4px;
}

.step-actions-row {
  display: flex;
  align-items: center;
}

.action-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  width: 100%;
  padding: 8px 12px;
  font-size: 12px;
  font-weight: 500;
  color: var(--workbench-on-accent);
  background: var(--guide-accent);
  border: none;
  border-radius: 6px;
  cursor: pointer;
  transition: background 0.15s ease, opacity 0.15s ease;
}

.action-btn:hover {
  background: var(--guide-done);
}

.action-btn:active {
  opacity: 0.9;
}

.completed-text {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--guide-done);
  font-weight: 500;
}

.completed-text .el-icon {
  font-size: 14px;
}

/* 只读提示 */
.guide-readonly-hint {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
  padding: 10px 12px;
  background: var(--guide-surface);
  border: 1px solid var(--guide-border);
  border-radius: 6px;
  color: var(--guide-text-muted);
  font-size: 12px;
}

.guide-readonly-hint .hint-icon {
  font-size: 14px;
  flex-shrink: 0;
  color: var(--guide-text-muted);
}

/* 空状态 */
.empty-guide {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 24px 12px;
  color: var(--guide-text-muted);
  font-size: 13px;
}

.empty-guide-dash {
  font-size: 18px;
  color: var(--guide-border);
}

/* 全部完成区块 */
.all-completed-msg {
  text-align: center;
  padding: 20px 12px;
  margin-top: 12px;
  background: var(--guide-surface);
  border: 1px solid var(--guide-border);
  border-radius: 8px;
}

.all-completed-icon {
  width: 40px;
  height: 40px;
  margin: 0 auto 10px;
  border-radius: 50%;
  background: var(--status-success-bg);
  color: var(--guide-done);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
}

.all-completed-text {
  margin: 0 0 12px;
  font-size: 13px;
  font-weight: 600;
  color: var(--guide-text);
}

.all-completed-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  justify-content: center;
}

.reset-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 6px 10px;
  font-size: 12px;
  color: var(--guide-text-muted);
  background: transparent;
  border: 1px solid var(--guide-border);
  border-radius: 6px;
  cursor: pointer;
  transition: background 0.15s ease, color 0.15s ease, border-color 0.15s ease;
}

.reset-btn:hover {
  background: var(--guide-bg);
  color: var(--guide-text);
  border-color: var(--guide-text-muted);
}
</style>
