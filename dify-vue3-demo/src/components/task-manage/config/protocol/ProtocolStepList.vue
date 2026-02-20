<!--
  步骤列表：右侧未进入详情时显示的步骤卡片列表，支持拖拽排序与每步的更多菜单（复制/上移/下移/删除）。
-->
<template>
  <div class="step-list-wrap">
    <div class="steps-header">
      <span class="steps-title">步骤列表</span>
      <el-text type="info">{{ steps.length }} 步</el-text>
    </div>
    <div class="step-list-scroll">
      <div class="step-list">
        <div
          v-for="(s, idx) in steps"
          :key="s.stepId"
          class="step-item"
          :class="{ active: idx === activeIndex }"
          draggable="true"
          @dragstart="$emit('dragStart', idx)"
          @dragover.prevent
          @drop="$emit('drop', idx)"
          @click="$emit('selectStep', idx)"
        >
          <div class="step-left">
            <div class="badge">{{ idx + 1 }}</div>
          </div>
          <div class="step-body">
            <div class="step-title">{{ s.title || '未命名步骤' }}</div>
            <div class="step-sub">
              <span class="step-id">{{ s.stepId }}</span>
              <span class="step-dot" />
              <span>{{ shortGuide(s.guide) }}</span>
            </div>
          </div>
          <div class="step-actions" @click.stop>
            <el-dropdown trigger="click" @command="(cmd: string) => $emit('stepCommand', cmd, idx)">
              <el-button text>更多</el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="duplicate">复制</el-dropdown-item>
                  <el-dropdown-item command="moveUp" :disabled="idx === 0">上移</el-dropdown-item>
                  <el-dropdown-item command="moveDown" :disabled="idx === steps.length - 1">下移</el-dropdown-item>
                  <el-dropdown-item command="remove" divided>删除</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
        </div>
        <el-empty v-if="steps.length === 0" description="暂无步骤" :image-size="70" />
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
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
.steps-header {
  flex-shrink: 0;
  padding: 12px 14px;
  border-bottom: 1px solid #e8e8e8;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.steps-title {
  font-weight: 600;
  font-size: 14px;
}
.step-list-scroll {
  flex: 1 1 0;
  min-height: 0;
  max-height: min(55vh, 420px);
  overflow-y: auto;
  overflow-x: hidden;
  padding: 8px;
}
.step-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-height: min-content;
}
.step-item {
  display: grid;
  grid-template-columns: 38px 1fr auto;
  align-items: center;
  gap: 10px;
  padding: 10px;
  border: 1px solid var(--el-border-color-lighter);
  cursor: pointer;
  user-select: none;
}
.step-item:hover {
  border-color: var(--el-color-primary-light-7);
}
.step-item.active {
  border-color: var(--el-color-primary-light-5);
  border-width: 2px;
}
.badge {
  width: 28px;
  height: 28px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-weight: 700;
}
.step-body {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
.step-title {
  font-weight: 600;
  color: var(--el-text-color-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.step-sub {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  display: flex;
  align-items: center;
  gap: 8px;
}
.step-id {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, 'Liberation Mono', 'Courier New', monospace;
  color: var(--el-text-color-secondary);
}
.step-dot {
  width: 4px;
  height: 4px;
  border-radius: 999px;
  background: var(--el-border-color);
  flex-shrink: 0;
}
.step-list-wrap {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}
</style>
