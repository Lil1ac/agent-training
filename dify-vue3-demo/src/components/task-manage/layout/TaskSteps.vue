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
          <span class="steps-bar__dot" />
          <span class="steps-bar__label">{{ label }}</span>
        </button>
        <span v-if="i < labels.length - 1" class="steps-bar__connector" :class="{ done: modelValue > i }" aria-hidden="true" />
      </template>
    </div>
    <div class="steps-bar__nav">
      <el-button size="small" text :disabled="modelValue <= 0" @click="requestChange(modelValue - 1)">上一步</el-button>
      <el-button size="small" type="primary" :disabled="modelValue >= 3" @click="requestChange(modelValue + 1)">下一步</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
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
  --sb-primary-light: rgba(0, 181, 120, 0.12);
  --sb-text: var(--tm-text, #0f172a);
  --sb-muted: var(--tm-muted, #94a3b8);
  --sb-border: var(--tm-border, #e2e8f0);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 10px 14px;
  background: var(--tm-bg, #fff);
  border: 1px solid var(--sb-border);
  border-radius: 10px;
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
  gap: 6px;
  padding: 4px 0;
  font-size: 12px;
  color: var(--sb-muted);
  background: none;
  border: none;
  cursor: pointer;
  transition: color 0.18s ease;
}

.steps-bar__step:hover:not(.current) {
  color: var(--sb-text);
}

.steps-bar__step.current .steps-bar__dot {
  background: var(--sb-primary);
  border-color: var(--sb-primary);
  box-shadow: 0 0 0 2px var(--sb-primary-light);
}

.steps-bar__step.current .steps-bar__label {
  color: var(--sb-text);
  font-weight: 600;
}

.steps-bar__step.done .steps-bar__dot {
  background: var(--sb-primary);
  border-color: var(--sb-primary);
}

.steps-bar__step.done .steps-bar__label {
  color: var(--sb-text);
}

.steps-bar__dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  border: 2px solid var(--sb-border);
  background: var(--tm-bg, #fff);
  flex-shrink: 0;
  transition: background 0.18s ease, border-color 0.18s ease, box-shadow 0.18s ease;
}

.steps-bar__label {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 78px;
  transition: color 0.18s ease, font-weight 0.18s ease;
}

.steps-bar__connector {
  width: 20px;
  height: 2px;
  margin: 0 2px;
  background: var(--sb-border);
  border-radius: 1px;
  flex-shrink: 0;
  transition: background 0.18s ease;
}

.steps-bar__connector.done {
  background: var(--sb-primary);
}

.steps-bar__nav {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}
</style>
