<template>
  <StepCardFrame
    :step="step"
    :type-label="step.node_type || '节点'"
    :title="step.title || step.node_id || fallbackTitle"
    card-class="edp-card--generic"
  >
    <div v-if="hasInputs" class="edp-generic-section">
      <span class="edp-generic-section__label">输入</span>
      <div class="edp-generic-box">
        <pre class="edp-pre">{{ formatJson(step.inputs) }}</pre>
      </div>
    </div>
    <div v-if="hasOutputs" class="edp-generic-section">
      <span class="edp-generic-section__label">输出</span>
      <div class="edp-generic-box">
        <pre class="edp-pre">{{ formatJson(step.outputs) }}</pre>
      </div>
    </div>
    <div v-if="!hasInputs && !hasOutputs" class="edp-generic-empty">(无输入输出)</div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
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
</script>

<style scoped>
.edp-generic-section__label {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: var(--edp-muted, #64748b);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 8px;
}

.edp-generic-box {
  border-radius: 8px;
  background: #f8fafc;
  border: 1px solid var(--edp-border, #e2e8f0);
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
  color: var(--edp-muted, #64748b);
  font-size: 13px;
}
</style>
