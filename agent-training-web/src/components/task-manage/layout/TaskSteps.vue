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
      </template>
    </div>
    <div class="steps-bar__nav">
      <el-button size="small" aria-label="上一步" :disabled="modelValue <= 0" @click="requestChange(modelValue - 1)">
        <el-icon><ArrowLeft /></el-icon>
      </el-button>
      <el-button size="small" aria-label="下一步" :disabled="modelValue >= 3" @click="requestChange(modelValue + 1)">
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
  display: flex;
  align-items: center;
  flex: none;
  gap: 10px;
  padding: 5px;
  background: var(--student-shell-bg);
  border-radius: 11px;
}
.steps-bar__track {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  flex: 1;
  gap: 3px;
}
.steps-bar__step {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  min-height: 38px;
  border: 0;
  border-radius: 8px;
  padding: 4px;
  background: transparent;
  color: var(--student-muted);
  cursor: pointer;
  font: inherit;
  font-size: 13px;
}
.steps-bar__step:hover { background: var(--student-hover); }
.steps-bar__step.current {
  color: var(--student-accent);
  background: var(--student-surface);
  box-shadow: var(--workbench-control-shadow);
  font-weight: 650;
}
.steps-bar__num {
  display: grid;
  place-items: center;
  flex: none;
  border: 1px solid var(--student-border);
  background: var(--student-surface);
  border-radius: 50%;
  width: 21px;
  height: 21px;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}
.current .steps-bar__num {
  background: var(--student-accent);
  border-color: var(--student-accent);
  color: var(--workbench-on-accent);
}
.done .steps-bar__num { color: var(--student-accent); border-color: var(--primary-border); }
.steps-bar__nav { display: flex; gap: 4px; }
.steps-bar__nav :deep(.el-button) { min-width: 30px; min-height: 30px; margin: 0; }
@container editor (max-width: 635px) {
  .steps-bar__nav { display: none; }
}
@container editor (max-width: 510px) {
  .steps-bar__step { flex-direction: column; gap: 4px; padding: 5px 0; font-size: 12px; }
}
</style>
