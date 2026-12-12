<template>
  <section class="edp-card" :class="cardClass" :style="{ '--step-ink': getNodeColor(step.node_type) }">
    <div class="edp-card-head">
      <el-icon class="edp-card-icon"><component :is="getIcon(step.node_type || '')" /></el-icon>
      <div class="edp-card-heading">
        <span class="edp-card-title">{{ title || typeLabel }}</span>
        <span v-if="title && title !== typeLabel" class="edp-card-type">{{ typeLabel }}</span>
      </div>
      <span v-if="elapsedTime != null" class="edp-card-duration">{{ formatDurationSeconds(elapsedTime) }}</span>
    </div>
    <div class="edp-card-body">
      <div v-if="stepError" class="edp-card-error">{{ stepError }}</div>
      <slot />
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { getNodeColor, getIcon } from '@/components/workflow/nodes'
import { formatDurationSeconds } from './shared'
import { workflowErrorToChinese } from '@/utils/workflowErrorI18n'

const props = defineProps<{
  step: { node_type?: string; elapsed_time?: number | null; error?: string | null }
  typeLabel: string
  title: string
  /** 可选：卡片修饰类，如 edp-card--generic、edp-card--start */
  cardClass?: string
}>()

const elapsedTime = computed(() => props.step?.elapsed_time ?? null)
const stepError = computed(() => {
  const err = props.step && 'error' in props.step ? props.step.error : null
  if (err == null || String(err).trim() === '') return null
  return workflowErrorToChinese(err)
})
</script>

<style scoped>
.edp-card { overflow: hidden; border: 1px solid var(--student-border); border-radius: 10px; background: var(--student-surface); }
.edp-card-head { display: flex; align-items: center; gap: 10px; padding: 12px 14px; border-bottom: 1px solid var(--student-border); }
.edp-card-icon {
  width: 32px; height: 32px; flex: none; font-size: 17px; border-radius: 8px;
  color: color-mix(in srgb, var(--step-ink) 70%, var(--student-text));
  background: color-mix(in srgb, var(--step-ink) 13%, var(--student-surface));
}
.edp-card-heading { display: grid; gap: 2px; min-width: 0; overflow-wrap: anywhere; }
.edp-card-type { color: var(--student-muted); font-size: 11px; }
.edp-card-title { color: var(--student-text); font-size: 14px; font-weight: 650; }
.edp-card-duration {
  margin-left: auto;
  font-variant-numeric: tabular-nums;
  color: var(--panel-muted);
  font-size: 12px;
}

.edp-card-body {
  padding: 12px 14px;
  font-size: 13px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.edp-card-error {
  padding: 10px 12px;
  background: var(--status-fail-bg);
  border: 1px solid var(--status-fail-border);
  border-radius: 6px;
  color: var(--status-fail-color);
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
}
</style>
