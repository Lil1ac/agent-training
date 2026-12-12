<template>
  <div class="step-list-wrap">
    <div class="steps-header">
      <div class="steps-header-left">
        <span class="steps-title">步骤列表</span>
        <span class="steps-count">{{ steps.length }}</span>
      </div>
      <span class="steps-hint">点击编辑 · 拖拽排序</span>
    </div>
    <div class="step-list-scroll">
      <div class="step-list">
        <div
          v-for="(s, idx) in steps"
          :key="s.stepId"
          class="step-item"
          :class="{ active: idx === activeIndex }"
          role="button" tabindex="0" :aria-pressed="idx === activeIndex"
          @keydown.enter.self.prevent="$emit('selectStep', idx)"
          @keydown.space.self.prevent="$emit('selectStep', idx)"
          draggable="true"
          @dragstart="$emit('dragStart', idx)"
          @dragover.prevent
          @drop="$emit('drop', idx)"
          @click="$emit('selectStep', idx)"
        >
          <div class="step-item-grip" aria-hidden="true">
            <span class="grip-dot" />
            <span class="grip-dot" />
            <span class="grip-dot" />
          </div>
          <div class="step-item-badge">{{ idx + 1 }}</div>
          <div class="step-item-body">
            <div class="step-item-title">{{ s.title || '未命名步骤' }}</div>
            <div class="step-item-sub">
              <span class="step-item-id">{{ s.stepId }}</span>
              <span class="step-item-dot" />
              <span class="step-item-guide">{{ shortGuide(s.guide) }}</span>
            </div>
            <div v-if="!s.title" class="step-item-warn">需要填写标题</div>
          </div>
          <div class="step-item-actions" @click.stop>
            <el-dropdown trigger="click" @command="(cmd: string) => $emit('stepCommand', cmd, idx)">
              <button type="button" class="step-more-btn" aria-label="更多操作">
                <svg width="14" height="14" viewBox="0 0 24 24" fill="currentColor"><circle cx="12" cy="5" r="2"/><circle cx="12" cy="12" r="2"/><circle cx="12" cy="19" r="2"/></svg>
              </button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="duplicate">
                    <el-icon><CopyDocument /></el-icon>
                    复制
                  </el-dropdown-item>
                  <el-dropdown-item command="moveUp" :disabled="idx === 0">
                    <el-icon><Top /></el-icon>
                    上移
                  </el-dropdown-item>
                  <el-dropdown-item command="moveDown" :disabled="idx === steps.length - 1">
                    <el-icon><Bottom /></el-icon>
                    下移
                  </el-dropdown-item>
                  <el-dropdown-item command="remove" divided>
                    <span class="dropdown-danger">删除</span>
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
        </div>
        <div v-if="steps.length === 0" class="step-empty">
          <div class="step-empty-icon">
            <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.2" stroke-linecap="round"><path d="M9 5H7a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2h-2"/><rect x="9" y="3" width="6" height="4" rx="1"/><path d="M9 12h6M9 16h6"/></svg>
          </div>
          <p class="step-empty-text">暂无步骤</p>
          <p class="step-empty-hint">点击上方「新增步骤」开始配置</p>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { CopyDocument, Top, Bottom } from '@element-plus/icons-vue'
import type { StandardStep } from '@/api/types'

defineProps<{
  steps: StandardStep[]
  activeIndex: number
  shortGuide: (text: string) => string
}>()

defineEmits<{
  (e: 'selectStep', idx: number): void
  (e: 'dragStart', idx: number): void
  (e: 'drop', idx: number): void
  (e: 'stepCommand', cmd: string, idx: number): void
}>()
</script>

<style scoped>
.step-list-wrap {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: var(--card-bg);
}

.steps-header {
  flex-shrink: 0;
  padding: 14px 16px;
  border-bottom: 1px solid var(--card-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.steps-header-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.steps-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-color);
  letter-spacing: -0.01em;
}

.steps-count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 20px;
  height: 20px;
  padding: 0 6px;
  font-size: 11px;
  font-weight: 600;
  color: var(--text-color-secondary);
  background: var(--panel-bg);
  border-radius: 10px;
}

.steps-hint {
  font-size: 11px;
  color: var(--text-color-secondary);
}

/* Scroll area */
.step-list-scroll {
  flex: 1 1 0;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 10px;
}

.step-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-height: min-content;
}

/* Step item cards */
.step-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 8px;
  cursor: pointer;
  user-select: none;
  transition: border-color 0.18s ease, box-shadow 0.18s ease, background 0.18s ease;
  position: relative;
}

.step-item:hover {
  border-color: var(--student-accent);
  box-shadow: var(--workbench-control-shadow);
}

.step-item.active {
  border-color: var(--student-accent);
  background: var(--student-accent-soft);
  box-shadow: inset 3px 0 var(--student-accent);
}

/* Drag grip */
.step-item-grip {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 4px 2px;
  cursor: grab;
  opacity: 0.3;
  transition: opacity 0.15s ease;
  flex-shrink: 0;
}

.step-item:hover .step-item-grip {
  opacity: 0.6;
}

.step-item-grip:active {
  cursor: grabbing;
  opacity: 1;
}

.grip-dot {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: currentColor;
}

/* Badge */
.step-item-badge {
  width: 26px;
  height: 26px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  font-weight: 700;
  color: var(--student-accent);
  background: var(--student-accent-soft);
  border-radius: 6px;
  flex-shrink: 0;
}

.step-item.active .step-item-badge {
  background: var(--student-accent);
  color: var(--student-surface);
}

/* Body */
.step-item-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.step-item-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-color);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.step-item-sub {
  font-size: 11px;
  color: var(--text-color-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  display: flex;
  align-items: center;
  gap: 6px;
}

.step-item-id {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  color: var(--text-color-secondary);
}

.step-item-dot {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: var(--card-border);
  flex-shrink: 0;
}

.step-item-guide {
  overflow: hidden;
  text-overflow: ellipsis;
}

.step-item-warn {
  font-size: 10px;
  color: var(--el-color-warning);
  margin-top: 1px;
}

/* More actions button */
.step-item-actions {
  flex-shrink: 0;
}

.step-more-btn {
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
}

.step-more-btn:hover {
  background: var(--panel-bg);
  color: var(--text-color);
}

.dropdown-danger {
  color: var(--el-color-danger);
}

/* Empty state */
.step-empty {
  padding: 36px 20px;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.step-empty-icon {
  color: var(--text-color-secondary);
  opacity: 0.4;
  margin-bottom: 4px;
}

.step-empty-text {
  margin: 0;
  font-size: 13px;
  font-weight: 500;
  color: var(--text-color-secondary);
}

.step-empty-hint {
  margin: 0;
  font-size: 12px;
  color: var(--text-color-placeholder);
}
</style>
