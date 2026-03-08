<template>
  <div 
    ref="panelRef"
    class="guide-panel" 
    :class="{ collapsed: !show, 'is-dragging': isDragging }"
    :style="panelStyle"
  >
    <!-- 头部：展开时横条；折叠时悬浮球 -->
    <div
      class="guide-header"
      :title="show ? '' : '展开实验进展'"
      @click="togglePanel"
      @mousedown.stop="startDrag"
    >
      <span class="guide-header-accent" aria-hidden="true" />
      <div class="header-title">
        <span class="header-icon-wrap">
          <el-icon><Notebook /></el-icon>
        </span>
        <span v-if="show" class="header-label">实验进展</span>
      </div>
      <div v-if="show" class="header-actions">
        <el-icon class="toggle-icon" aria-hidden="true">
          <ArrowDown />
        </el-icon>
      </div>
    </div>

    <!-- Tab：步骤 | 建议输入 | 调试（有插槽时显示） -->
    <div v-if="show && (hasSuggestedInputSlot || hasDebugSlot)" class="guide-tabs">
      <button
        type="button"
        class="guide-tab"
        :class="{ active: activeTab === 'steps' }"
        @click="activeTab = 'steps'"
      >
        步骤
      </button>
      <button
        v-if="hasSuggestedInputSlot"
        type="button"
        class="guide-tab"
        :class="{ active: activeTab === 'suggested' }"
        @click="activeTab = 'suggested'"
      >
        建议输入
      </button>
      <button
        v-if="hasDebugSlot"
        type="button"
        class="guide-tab"
        :class="{ active: activeTab === 'debug' }"
        @click="activeTab = 'debug'"
      >
        调试
      </button>
    </div>

    <!-- 内容区域 -->
    <div v-if="show" class="guide-content custom-scrollbar">
      <!-- Tab：建议输入 -->
      <div v-if="activeTab === 'suggested' && hasSuggestedInputSlot" class="guide-tab-content">
        <slot name="suggested-input" />
      </div>
      <!-- Tab：调试 -->
      <div v-else-if="activeTab === 'debug' && hasDebugSlot" class="guide-tab-content">
        <slot name="debug" />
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

          <div class="step-header" @click="toggleStep(index)">
            <div class="step-marker" :class="'step-marker--' + step.status">
              <template v-if="step.status === 'done'">
                <el-icon class="step-marker-icon"><CircleCheckFilled /></el-icon>
              </template>
              <template v-else>
                <span class="step-num">{{ index + 1 }}</span>
              </template>
            </div>
            <div class="step-title-row">
              <span class="step-title">{{ step.title }}</span>
              <span class="status-pill" :class="'status-pill--' + step.status">
                {{ getStatusText(step.status) }}
              </span>
            </div>
            <el-icon class="expand-icon" :class="{ 'is-expanded': expandedSteps.includes(index) }" aria-hidden="true">
              <ArrowRight />
            </el-icon>
          </div>

          <transition name="step-body">
            <div v-show="expandedSteps.includes(index)" class="step-body">
              <div class="step-guide-text">
                {{ step.guide }}
              </div>
              <div v-if="allowComplete" class="step-actions-row">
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
  CircleCheck, Refresh, InfoFilled 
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
  /** 是否允许「标记为完成」/「重设」。标准模式 true，自由模式 false（仅作参考） */
  allowComplete?: boolean
  showReset?: boolean
}>(), {
  allowComplete: true,
  showReset: true
})

const emit = defineEmits<{
  (e: 'update:show', value: boolean): void
  (e: 'complete', step: GuideStep, index: number): void
  (e: 'reset'): void
  (e: 'step-click', step: GuideStep, index: number): void
}>()

const slots = useSlots()
const hasSuggestedInputSlot = computed(() => !!slots['suggested-input'])
const hasDebugSlot = computed(() => !!slots['debug'])

/** 当前 Tab：steps | suggested | debug */
const activeTab = ref<'steps' | 'suggested' | 'debug'>('steps')

// 状态
const panelRef = ref<HTMLElement | null>(null)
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
  if (!panelRef.value) return
  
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
/* 面板：实验室清单风格，暖灰底 + 主色强调 */
.guide-panel {
  --guide-accent: var(--el-color-primary, #00b578);
  --guide-bg: #faf9f7;
  --guide-surface: #fff;
  --guide-border: #e8e6e2;
  --guide-text: #2c2a26;
  --guide-text-muted: #6b6560;
  --guide-done: #0d9668;
  --guide-active-bg: rgba(0, 181, 120, 0.08);
  position: absolute;
  width: 320px;
  max-height: 560px;
  z-index: 25;
  background: var(--guide-surface);
  border-radius: 10px;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.06), 0 0 0 1px var(--guide-border);
  display: flex;
  flex-direction: column;
  transition: box-shadow 0.2s ease, transform 0.2s ease;
  overflow: hidden;
}

.guide-panel:hover {
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.08), 0 0 0 1px var(--guide-border);
}

.guide-panel.is-dragging {
  transition: none !important;
  user-select: none;
  cursor: grabbing;
}

/* 折叠态：悬浮球 */
.guide-panel.collapsed {
  width: 48px;
  height: 48px;
  min-width: 48px;
  border-radius: 50%;
  box-shadow:
    0 4px 14px rgba(0, 0, 0, 0.1),
    0 0 0 1px rgba(0, 0, 0, 0.04),
    inset 0 1px 0 rgba(255, 255, 255, 0.6);
  transition: box-shadow 0.2s ease, transform 0.2s ease;
}

.guide-panel.collapsed:hover {
  box-shadow:
    0 8px 24px rgba(0, 0, 0, 0.12),
    0 0 0 1px rgba(0, 0, 0, 0.06),
    inset 0 1px 0 rgba(255, 255, 255, 0.7);
  transform: scale(1.05);
}

.guide-panel.collapsed:active {
  transform: scale(0.98);
}

/* 头部：展开时横条，折叠时占满球体 */
.guide-header {
  position: relative;
  padding: 10px 14px 10px 12px;
  background: var(--guide-bg);
  border-bottom: 1px solid var(--guide-border);
  display: flex;
  justify-content: space-between;
  align-items: center;
  cursor: grab;
  user-select: none;
  min-height: 40px;
  box-sizing: border-box;
}

.guide-panel.collapsed .guide-header {
  padding: 0;
  background: transparent;
  border-bottom: none;
  justify-content: center;
  align-items: center;
  min-height: 48px;
}

.guide-header:active {
  cursor: grabbing;
}

.guide-header-accent {
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 3px;
  background: var(--guide-accent);
  border-radius: 10px 0 0 0;
}

.guide-panel.collapsed .guide-header-accent {
  display: none;
}

.header-title {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-left: 6px;
}

.guide-panel.collapsed .header-title {
  padding: 0;
  justify-content: center;
  width: 100%;
  height: 100%;
}

.header-icon-wrap {
  width: 28px;
  height: 28px;
  border-radius: 6px;
  background: var(--guide-surface);
  border: 1px solid var(--guide-border);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--guide-accent);
  font-size: 14px;
}

.guide-panel.collapsed .header-icon-wrap {
  width: 48px;
  height: 48px;
  border-radius: 50%;
  border: none;
  background: linear-gradient(145deg, #fff 0%, #f5f5f2 100%);
  color: var(--guide-accent);
  font-size: 20px;
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.9);
}

.header-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--guide-text);
  letter-spacing: 0.02em;
}

.toggle-icon {
  font-size: 14px;
  color: var(--guide-text-muted);
  transition: color 0.15s ease;
}

.guide-header:hover .toggle-icon {
  color: var(--guide-text);
}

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
  padding: 12px 14px 16px;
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
  left: 13px;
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
  margin: 0 -8px;
  border-radius: 6px;
  transition: background 0.15s ease;
}

.step-header:hover {
  background: rgba(0, 0, 0, 0.03);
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
  background: var(--guide-active-bg);
  border-color: var(--guide-accent);
  color: var(--guide-accent);
}

.step-marker--done {
  background: rgba(13, 150, 104, 0.12);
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
  background: var(--guide-surface);
  color: var(--guide-text-muted);
  border: 1px solid var(--guide-border);
}

.status-pill--active {
  background: var(--guide-active-bg);
  color: var(--guide-accent);
}

.status-pill--done {
  background: rgba(13, 150, 104, 0.12);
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
  margin-left: 36px;
  padding: 8px 0 12px;
  font-size: 13px;
}

.step-guide-text {
  color: var(--guide-text-muted);
  line-height: 1.55;
  background: var(--guide-surface);
  padding: 10px 12px;
  border-radius: 6px;
  border: 1px solid var(--guide-border);
  margin-bottom: 10px;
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
  color: #fff;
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
  background: rgba(13, 150, 104, 0.12);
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
