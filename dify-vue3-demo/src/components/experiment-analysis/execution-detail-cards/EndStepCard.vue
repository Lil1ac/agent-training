<template>
  <StepCardFrame
    :step="step"
    type-label="结束"
    :title="step.title || '输出'"
    card-class="edp-card--end"
  >
    <div class="edp-end-section">
        <span class="edp-end-section__label">最终输出</span>
        <div v-if="displayText" class="edp-end-box edp-end-box--text">
          <div class="edp-end-content markdown-body" v-html="displayHtml"></div>
        </div>
        <div v-else-if="hasOtherOutputs" class="edp-end-box">
          <pre class="edp-pre">{{ formatJson(displayOutputs) }}</pre>
        </div>
        <div v-else class="edp-end-empty">(无输出)</div>
      </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { renderMarkdown } from '@/utils/markdown'
import { stripThinkFromText } from '@/utils/traceOutput'
import { formatJson } from './shared'
import StepCardFrame from './StepCardFrame.vue'
import type { ParsedStep } from './shared'

const props = defineProps<{
  step: ParsedStep
}>()

/** 用于展示的 outputs：不包含 json（内部结构），仅展示用户关心的字段 */
const displayOutputs = computed(() => {
  const out = props.step.outputs as Record<string, unknown> | undefined
  if (!out || typeof out !== 'object') return {}
  const rest: Record<string, unknown> = {}
  for (const [k, v] of Object.entries(out)) {
    if (k === 'json') continue
    rest[k] = v
  }
  return rest
})

const displayText = computed(() => {
  const out = props.step.outputs as Record<string, unknown> | undefined
  const text = out?.text
  if (typeof text !== 'string') return ''
  return stripThinkFromText(text).trim()
})

const displayHtml = computed(() => (displayText.value ? renderMarkdown(displayText.value) : ''))

const hasOtherOutputs = computed(() => {
  const o = displayOutputs.value
  return o && Object.keys(o).length > 0
})
</script>

<style scoped>
.edp-card {
  border: 1px solid var(--edp-border, #e2e8f0);
  border-radius: 8px;
  overflow: hidden;
  background: var(--edp-card, #fff);
}

.edp-card-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 10px 14px;
  background: #fef3c7;
  border-bottom: 1px solid var(--edp-border, #e2e8f0);
  font-size: 13px;
}

.edp-card-type {
  font-size: 11px;
  font-weight: 600;
  color: #92400e;
  text-transform: uppercase;
  padding: 2px 6px;
  background: #fde68a;
  border-radius: 4px;
}

.edp-card-title {
  font-weight: 600;
  color: var(--edp-text, #0f172a);
}

.edp-card-duration {
  margin-left: auto;
  font-variant-numeric: tabular-nums;
  color: var(--edp-muted, #64748b);
  font-size: 12px;
}

.edp-card-body {
  padding: 12px 14px;
  font-size: 13px;
}

.edp-end-section__label {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: var(--edp-muted, #64748b);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 8px;
}

.edp-end-box {
  border-radius: 8px;
  background: #fffbeb;
  border: 1px solid #fde68a;
  overflow: hidden;
}

.edp-end-box--text {
  padding: 12px 14px;
}

.edp-end-content {
  font-size: 13px;
  line-height: 1.6;
  color: #334155;
  max-height: 280px;
  overflow-y: auto;
}

.edp-end-content :deep(pre),
.edp-end-content :deep(code) {
  background: #f1f5f9;
  border-radius: 4px;
}

.edp-pre {
  margin: 0;
  padding: 10px 12px;
  font-size: 12px;
  line-height: 1.5;
  overflow-x: auto;
  max-height: 240px;
  overflow-y: auto;
  font-family: ui-monospace, monospace;
  color: #334155;
}

.edp-end-empty {
  color: var(--edp-muted, #64748b);
  font-size: 13px;
  padding: 12px 0;
}
</style>
