<template>
  <div 
    ref="panelRef"
    class="guide-panel" 
    :class="{ collapsed: !show, 'is-dragging': isDragging }"
    :style="panelStyle"
  >
    <!-- 头部 -->
    <div class="guide-header" @click="togglePanel" @mousedown.stop="startDrag">
      <div class="header-title">
        <el-icon><Notebook /></el-icon>
        <span v-if="show">实验进展</span>
      </div>
      <div class="header-actions">
        <el-icon class="toggle-icon">
          <ArrowRight v-if="!show" />
          <ArrowDown v-else />
        </el-icon>
      </div>
    </div>

    <!-- 内容区域 -->
    <div v-if="show" class="guide-content custom-scrollbar">
      <div v-if="steps && steps.length > 0" class="step-list">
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
          <!-- 步骤连接线 -->
          <div class="step-connector" v-if="index < steps.length - 1"></div>

          <!-- 步骤标题栏 -->
          <div class="step-header" @click="toggleStep(index)">
            <div class="step-icon">
              <el-icon v-if="step.status === 'done'"><CircleCheckFilled /></el-icon>
              <el-icon v-else-if="step.status === 'active'"><VideoPlay /></el-icon>
              <el-icon v-else><Clock /></el-icon>
            </div>
            <div class="step-title-row">
              <span class="step-title">{{ step.title }}</span>
              <el-tag 
                size="small" 
                :type="step.status === 'done' ? 'success' : (step.status === 'active' ? 'primary' : 'info')"
                effect="plain"
                class="status-tag"
              >
                {{ getStatusText(step.status) }}
              </el-tag>
            </div>
            <el-icon class="expand-icon" :class="{ 'is-expanded': expandedSteps.includes(index) }">
              <ArrowRight />
            </el-icon>
          </div>

          <!-- 步骤详情 -->
          <div v-show="expandedSteps.includes(index)" class="step-body">
            <div class="step-guide-text">
              {{ step.guide }}
            </div>
            
            <!-- 仅标准模式展示「标记为完成」；自由模式为只读引导，不展示操作 -->
            <div v-if="allowComplete" class="step-actions-row">
              <el-button 
                v-if="step.status !== 'done'"
                type="primary" 
                size="small" 
                @click.stop="handleComplete(step, index)"
                class="action-btn"
              >
                <el-icon><Check /></el-icon>
                {{ step.canSkip ? '跳过' : '标记为完成' }}
              </el-button>
              <span v-else class="completed-text">
                <el-icon><CircleCheck /></el-icon> 已完成
              </span>
            </div>
          </div>
        </div>
        
        <div v-if="allowComplete && allStepsCompleted" class="all-completed-msg">
          <el-icon class="success-icon"><CircleCheckFilled /></el-icon>
          <p>您已完成所有的实验步骤</p>
          <el-button v-if="showReset" text bg size="small" @click="$emit('reset')">
            <el-icon><Refresh /></el-icon> 重设
          </el-button>
        </div>
        <div v-else-if="!allowComplete && steps && steps.length > 0" class="guide-readonly-hint">
          <el-icon><InfoFilled /></el-icon>
          <span>步骤仅作参考，自由实验无需标记完成。</span>
        </div>
      </div>
      
      <div v-else class="empty-guide">
        暂无详细步骤
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, watch, computed } from 'vue'
import { 
  Notebook, ArrowRight, ArrowDown, Check, CircleCheckFilled, 
  VideoPlay, Clock, CircleCheck, Refresh, InfoFilled 
} from '@element-plus/icons-vue'

export interface GuideStep {
  id: string
  title: string
  guide: string
  status: 'wait' | 'active' | 'done'
  canSkip?: boolean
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
}>()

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
.guide-panel {
  position: absolute;
  width: 320px;
  max-height: 600px;
  z-index: 25;
  background: rgba(255, 255, 255, 0.95);
  backdrop-filter: blur(12px);
  border-radius: 12px;
  box-shadow: 0 8px 30px rgba(0, 0, 0, 0.12);
  border: 1px solid rgba(255, 255, 255, 0.6);
  display: flex;
  flex-direction: column;
  transition: width 0.3s, height 0.3s, border-radius 0.3s;
  overflow: hidden;
}

.guide-panel.is-dragging {
  transition: none !important;
  user-select: none;
  cursor: grabbing;
}

.guide-panel.collapsed {
  width: auto;
  min-width: auto;
  height: 40px;
  border-radius: 20px;
  border: 1px solid rgba(255, 255, 255, 0.8);
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.08);
}

.guide-header {
  padding: 12px 16px;
  background: rgba(248, 250, 252, 0.8);
  border-bottom: 1px solid rgba(0, 0, 0, 0.05);
  display: flex;
  justify-content: space-between;
  align-items: center;
  cursor: grab;
  user-select: none;
  height: 100%;
  box-sizing: border-box;
}

.guide-panel.collapsed .guide-header {
  padding: 0 12px;
  background: transparent;
  border-bottom: none;
}

.guide-header:active {
  cursor: grabbing;
}

.header-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-weight: 600;
  color: #1e293b;
  font-size: 14px;
}

.toggle-icon {
  font-size: 14px;
  color: #64748b;
  cursor: pointer;
}

.guide-content {
  flex: 1;
  overflow-y: auto;
  padding: 16px;
  background: white;
}

/* 步骤列表样式 */
.step-list {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.step-item {
  position: relative;
  padding-bottom: 16px;
}

.step-item:last-child {
  padding-bottom: 0;
}

/* 连接线样式 */
.step-connector {
  position: absolute;
  left: 14px;
  top: 32px;
  bottom: -4px;
  width: 2px;
  background: #e2e8f0;
  z-index: 0;
}

.step-item.is-done .step-connector {
  background: #10b981;
}

/* 标题样式 */
.step-header {
  display: flex;
  align-items: center;
  gap: 12px;
  cursor: pointer;
  position: relative;
  z-index: 1;
  padding: 4px 0;
}

.step-icon {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f1f5f9;
  color: #94a3b8;
  border: 2px solid white;
  box-shadow: 0 0 0 1px #e2e8f0;
  flex-shrink: 0;
  transition: all 0.3s;
}

.step-item.is-active .step-icon {
  background: #eff6ff;
  color: #3b82f6;
  box-shadow: 0 0 0 1px #3b82f6;
}

.step-item.is-done .step-icon {
  background: #ecfdf5;
  color: #10b981;
  box-shadow: 0 0 0 1px #10b981;
}

.step-title-row {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.step-title {
  font-size: 14px;
  font-weight: 500;
  color: #334155;
}

.step-item.is-active .step-title {
  color: #1e293b;
  font-weight: 600;
}

.step-item.is-done .step-title {
  color: #64748b;
  text-decoration: line-through;
}

.status-tag {
  transform: scale(0.9);
}

.expand-icon {
  font-size: 12px;
  color: #94a3b8;
  transition: transform 0.2s;
}

.expand-icon.is-expanded {
  transform: rotate(90deg);
}

/* 内容样式 */
.step-body {
  margin-left: 42px;
  padding-top: 8px;
  font-size: 13px;
}

.step-guide-text {
  color: #475569;
  line-height: 1.6;
  background: #f8fafc;
  padding: 10px;
  border-radius: 8px;
  border: 1px solid #f1f5f9;
  margin-bottom: 12px;
}

.step-actions-row {
  display: flex;
  align-items: center;
}

.action-btn {
  width: 100%;
  border-radius: 6px;
}

.completed-text {
  color: #10b981;
  font-size: 12px;
  display: flex;
  align-items: center;
  gap: 4px;
}

/* 空状态和完成状态 */
.guide-readonly-hint {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
  padding: 10px 12px;
  background: #f1f5f9;
  border-radius: 8px;
  color: #64748b;
  font-size: 13px;
}

.guide-readonly-hint .el-icon {
  font-size: 16px;
  color: #94a3b8;
}

.empty-guide {
  text-align: center;
  color: #94a3b8;
  font-size: 13px;
  padding: 20px 0;
}

.all-completed-msg {
  text-align: center;
  padding: 30px 10px;
  background: #f0fdf4;
  border-radius: 12px;
  border: 1px dashed #86efac;
  margin-top: 20px;
}

.all-completed-msg .success-icon {
  font-size: 32px;
  color: #10b981;
  margin-bottom: 8px;
}

.all-completed-msg p {
  margin: 0 0 12px 0;
  color: #166534;
  font-weight: 500;
}
</style>
