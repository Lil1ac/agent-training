<template>
  <StepCardFrame
    :step="step"
    type-label="直接回复"
    :title="step.title || '直接回复'"
    card-class="edp-card--answer"
  >
    <div class="edp-answer-section">
      <div v-if="answerDisplayText" class="edp-answer-box">
        <div class="edp-answer-content markdown-body" v-html="answerDisplayHtml"></div>
      </div>
      <div v-if="answerFilesSummary" class="edp-answer-files">{{ answerFilesSummary }}</div>
      <div v-if="!answerDisplayText && !answerFilesSummary" class="edp-answer-empty">(无内容)</div>
    </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { renderMarkdown } from '@/utils/markdown'
import { stripThinkFromText } from '@/utils/traceOutput'
import StepCardFrame from './StepCardFrame.vue'
import type { ParsedStep } from './shared'

const props = defineProps<{
  step: ParsedStep
}>()

const out = computed(() => (props.step.outputs || {}) as Record<string, unknown>)

const answerDisplayText = computed(() => {
  const text = out.value?.answer
  if (typeof text !== 'string') return ''
  return stripThinkFromText(text).trim()
})

const answerDisplayHtml = computed(() =>
  answerDisplayText.value ? renderMarkdown(answerDisplayText.value) : ''
)

const answerFilesSummary = computed(() => {
  const files = out.value?.files
  if (!Array.isArray(files)) return ''
  return files.length > 0 ? `附件：${files.length} 个文件` : ''
})
</script>

<style scoped>
.edp-answer-section {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.edp-answer-box {
  border-radius: 8px;
  background: linear-gradient(135deg, #f0fdf4 0%, #ecfdf5 100%);
  border: 1px solid rgba(16, 185, 129, 0.25);
  padding: 12px 14px;
  border-left: 3px solid #10b981;
}

.edp-answer-content {
  font-size: 13px;
  line-height: 1.6;
  color: var(--text-color);
  max-height: 400px;
  overflow-y: auto;
}

.edp-answer-content :deep(pre),
.edp-answer-content :deep(code) {
  background: var(--el-fill-color-light);
  border-radius: 4px;
  padding: 2px 6px;
}

.edp-answer-files {
  font-size: 12px;
  color: var(--panel-muted);
}

.edp-answer-empty {
  color: var(--panel-muted);
  font-size: 13px;
}
</style>
