<template>
  <StepCardFrame
    :step="step"
    :type-label="step.node_type || '节点'"
    :title="step.title || step.node_id || fallbackTitle"
    card-class="edp-card--generic"
  >
    <div v-if="hasInputs && !isAnswerLikeOutput" class="edp-generic-section">
      <span class="edp-generic-section__label">输入</span>
      <div class="edp-generic-box">
        <pre class="edp-pre">{{ formatJson(step.inputs) }}</pre>
      </div>
    </div>
    <!-- 聊天工作流 Answer 节点：友好展示 answer 正文 + 附件数量，不展示原始 JSON -->
    <div v-if="isAnswerLikeOutput" class="edp-generic-section">
      <span class="edp-generic-section__label">回复</span>
      <div v-if="answerDisplayText" class="edp-answer-box">
        <div class="edp-answer-content markdown-body" v-html="answerDisplayHtml"></div>
      </div>
      <div v-if="answerFilesSummary" class="edp-answer-files">{{ answerFilesSummary }}</div>
      <div v-if="!answerDisplayText && !answerFilesSummary" class="edp-generic-empty">(无内容)</div>
    </div>
    <div v-else-if="hasOutputs" class="edp-generic-section">
      <span class="edp-generic-section__label">输出</span>
      <div class="edp-generic-box">
        <pre class="edp-pre">{{ formatJson(step.outputs) }}</pre>
      </div>
    </div>
    <div v-if="!hasInputs && !hasOutputs && !isAnswerLikeOutput" class="edp-generic-empty">(无输入输出)</div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { renderMarkdown } from '@/utils/markdown'
import { stripThinkFromText } from '@/utils/traceOutput'
import { formatJson } from './shared'
import type { ParsedStep } from './shared'
import StepCardFrame from './StepCardFrame.vue'

const props = defineProps<{
  step: ParsedStep
  stepIndex: number
}>()

const fallbackTitle = computed(() => `节点 ${(props.stepIndex ?? 0) + 1}`)

const hasInputs = computed(() => props.step.inputs && Object.keys(props.step.inputs).length > 0)
const hasOutputs = computed(() => props.step.outputs && Object.keys(props.step.outputs).length > 0)

/** 聊天工作流 Answer 节点输出形如 { answer: string, files?: any[] }，友好展示不展示原始 JSON */
const isAnswerLikeOutput = computed(() => {
  const out = props.step.outputs as Record<string, unknown> | undefined
  return out && typeof out.answer === 'string'
})

const answerDisplayText = computed(() => {
  const out = props.step.outputs as Record<string, unknown> | undefined
  const text = out?.answer
  if (typeof text !== 'string') return ''
  return stripThinkFromText(text).trim()
})

const answerDisplayHtml = computed(() =>
  answerDisplayText.value ? renderMarkdown(answerDisplayText.value) : ''
)

const answerFilesSummary = computed(() => {
  const out = props.step.outputs as Record<string, unknown> | undefined
  const files = out?.files
  if (!Array.isArray(files)) return ''
  return files.length > 0 ? `附件：${files.length} 个文件` : ''
})
</script>

<style scoped>
.edp-generic-section__label {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 8px;
}

.edp-generic-box {
  border-radius: 8px;
  background: #f8fafc;
  border: 1px solid var(--panel-border);
  overflow: hidden;
}

.edp-pre {
  margin: 0;
  padding: 10px 12px;
  font-size: 12px;
  line-height: 1.5;
  overflow-x: auto;
  max-height: 200px;
  overflow-y: auto;
  font-family: ui-monospace, monospace;
  color: #334155;
}

.edp-generic-empty {
  color: var(--panel-muted);
  font-size: 13px;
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
  color: #334155;
  max-height: 280px;
  overflow-y: auto;
}
.edp-answer-content :deep(pre),
.edp-answer-content :deep(code) {
  background: #e2e8f0;
  border-radius: 4px;
  padding: 2px 6px;
}
.edp-answer-files {
  margin-top: 8px;
  font-size: 12px;
  color: var(--panel-muted);
}
</style>
