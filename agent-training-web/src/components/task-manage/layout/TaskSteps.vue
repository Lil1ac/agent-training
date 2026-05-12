<template>
  <div class="steps-bar">
    <div class="steps-bar__track">
      <template v-for="(label, i) in labels" :key="i">
        <button
          type="button"
          class="steps-bar__step"
          :class="stepClass(i)"
          :aria-current="modelValue === i ? 'step' : undefined"
          @click="requestChange(i)"
        >
          <span class="steps-bar__num">{{ i + 1 }}</span>
          <span class="steps-bar__label">{{ label }}</span>
        </button>
        <span v-if="i < labels.length - 1" class="steps-bar__connector" :class="{ done: modelValue > i }" aria-hidden="true" />
      </template>
    </div>
    <div class="steps-bar__nav">
      <el-button size="small" :disabled="modelValue <= 0" @click="requestChange(modelValue - 1)">
        <el-icon><ArrowLeft /></el-icon>
      </el-button>
      <el-button size="small" type="primary" :disabled="modelValue >= 3" @click="requestChange(modelValue + 1)">
        <el-icon><ArrowRight /></el-icon>
      </el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ArrowLeft, ArrowRight } from '@element-plus/icons-vue'

const labels = ['基础信息', '模板配置', '权限与协议', '预览与发布']

const props = defineProps<{
  modelValue: number
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', v: number): void
  (e: 'request-change', v: number): void
}>()

const requestChange = (next: number) => {
  emit('request-change', next)
}

function stepClass(i: number) {
  const v = props.modelValue
  if (v === i) return 'current'
  if (v > i) return 'done'
  return 'wait'
}
</script>

<style scoped>
.steps-bar {
  --sb-primary: var(--tm-primary, #00b578);
  --sb-primary-light: rgba(0, 181, 120, 0.1);
  --sb-text: var(--tm-text, #0f172a);
  --sb-muted: var(--tm-muted, #94a3b8);
  --sb-border: var(--tm-border, #e2e8f0);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 5px 10px;
  background: var(--tm-bg);
  border: 1px solid var(--sb-border);
  border-radius: 8px;
  flex-shrink: 0;
}

.steps-bar__track {
  display: flex;
  align-items: center;
  flex: 1;
  min-width: 0;
}

.steps-bar__step {
  display: flex;
  align-items: center;
  gap: 5px;
  padding: 3px 6px;
  font-size: 12px;
  color: var(--sb-muted);
  background: none;
  border: none;
  border-radius: 5px;
  cursor: pointer;
  transition: color 0.15s ease, background 0.15s ease;
}

.steps-bar__step:hover {
  color: var(--sb-text);
  background: var(--sb-primary-light);
}

.steps-bar__step.current {
  color: var(--sb-text);
  background: var(--sb-primary-light);
}

.steps-bar__step.current .steps-bar__num {
  background: var(--sb-primary);
  color: #fff;
  box-shadow: 0 0 0 2px var(--sb-primary-light);
}

.steps-bar__step.current .steps-bar__label {
  color: var(--sb-text);
  font-weight: 600;
}

.steps-bar__step.done .steps-bar__num {
  background: var(--sb-primary);
  color: #fff;
}

.steps-bar__step.done .steps-bar__label {
  color: var(--sb-primary);
}

.steps-bar__num {
  width: 18px;
  height: 18px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 10px;
  font-weight: 700;
  color: var(--sb-muted);
  background: var(--panel-bg);
  border: 2px solid var(--sb-border);
  flex-shrink: 0;
  transition: background 0.15s ease, border-color 0.15s ease, color 0.15s ease, box-shadow 0.15s ease;
}

.steps-bar__step.done .steps-bar__num {
  border-color: var(--sb-primary);
}

.steps-bar__connector {
  width: 10px;
  height: 1.5px;
  margin: 0 1px;
  background: var(--sb-border);
  border-radius: 1px;
  flex-shrink: 0;
  transition: background 0.15s ease;
}

.steps-bar__connector.done {
  background: var(--sb-primary);
}

.steps-bar__nav {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
}

.steps-bar__nav :deep(.el-button) {
  padding: 3px 8px;
}
</style>
