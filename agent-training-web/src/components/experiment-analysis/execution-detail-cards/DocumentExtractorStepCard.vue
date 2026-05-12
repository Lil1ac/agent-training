<template>
  <StepCardFrame
    :step="step"
    type-label="文档解析"
    :title="step.title || '文档解析'"
    card-class="edp-card--document-extractor"
  >
    <div class="edp-doc-section">
      <div v-if="documentValue" class="edp-doc-block">
        <span class="edp-doc-label">文档</span>
        <pre class="edp-doc-value">{{ documentValue }}</pre>
      </div>
      <div v-if="textValue" class="edp-doc-block">
        <span class="edp-doc-label">text</span>
        <pre class="edp-doc-value">{{ textValue }}</pre>
      </div>
      <div v-else-if="resultValue" class="edp-doc-block">
        <span class="edp-doc-label">result</span>
        <pre class="edp-doc-value">{{ resultValue }}</pre>
      </div>
      <div v-if="!documentValue && !textValue && !resultValue" class="edp-doc-empty">(无输入输出)</div>
    </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import StepCardFrame from './StepCardFrame.vue'
import { formatValueFull } from './shared'
import type { ParsedStep } from './shared'

const props = defineProps<{
  step: ParsedStep
}>()

const inp = computed(() => (props.step.inputs || {}) as Record<string, unknown>)
const out = computed(() => (props.step.outputs || {}) as Record<string, unknown>)

const documentValue = computed(() =>
  inp.value.document !== undefined ? formatValueFull(inp.value.document)
    : inp.value.file !== undefined ? formatValueFull(inp.value.file) : ''
)

const textValue = computed(() =>
  out.value.text !== undefined ? formatValueFull(out.value.text) : ''
)

const resultValue = computed(() =>
  out.value.text === undefined && out.value.result !== undefined ? formatValueFull(out.value.result) : ''
)
</script>

<style scoped>
.edp-doc-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.edp-doc-block {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.edp-doc-label {
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.edp-doc-value {
  margin: 0;
  font-family: ui-monospace, monospace;
  font-size: 12px;
  line-height: 1.5;
  color: var(--text-color);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 400px;
  overflow-y: auto;
  border-radius: 8px;
  background: var(--panel-bg);
  border: 1px solid var(--panel-border);
  padding: 10px 12px;
}

.edp-doc-empty {
  color: var(--panel-muted);
  font-size: 13px;
}
</style>
