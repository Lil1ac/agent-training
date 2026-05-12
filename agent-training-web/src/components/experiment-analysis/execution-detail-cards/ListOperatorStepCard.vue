<template>
  <StepCardFrame
    :step="step"
    type-label="列表操作"
    :title="step.title || '列表操作'"
    card-class="edp-card--list-operator"
  >
    <div class="edp-list-section">
      <div v-if="listValue" class="edp-list-block">
        <span class="edp-list-label">list</span>
        <pre class="edp-list-value">{{ listValue }}</pre>
      </div>
      <div v-if="operationValue" class="edp-list-block">
        <span class="edp-list-label">operation</span>
        <span class="edp-list-val">{{ operationValue }}</span>
      </div>
      <div v-if="resultValue" class="edp-list-block">
        <span class="edp-list-label">result</span>
        <pre class="edp-list-value">{{ resultValue }}</pre>
      </div>
      <div v-if="!listValue && !operationValue && !resultValue" class="edp-list-empty">(无输入输出)</div>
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

const listValue = computed(() =>
  inp.value.list !== undefined ? formatValueFull(inp.value.list) : ''
)

const operationValue = computed(() =>
  inp.value.operation != null ? String(inp.value.operation) : ''
)

const resultValue = computed(() =>
  out.value.result !== undefined ? formatValueFull(out.value.result) : ''
)
</script>

<style scoped>
.edp-list-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.edp-list-block {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.edp-list-label {
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.edp-list-value {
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

.edp-list-val {
  font-size: 12px;
  color: var(--text-color);
}

.edp-list-empty {
  color: var(--panel-muted);
  font-size: 13px;
}
</style>
