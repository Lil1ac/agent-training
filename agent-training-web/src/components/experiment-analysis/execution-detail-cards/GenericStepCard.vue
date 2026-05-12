<template>
  <StepCardFrame
    :step="step"
    :type-label="typeLabelDisplay"
    :title="step.title || step.node_id || fallbackTitle"
    card-class="edp-card--generic"
  >
    <div class="edp-generic-section">
      <div v-if="hasInputs" class="edp-generic-block">
        <span class="edp-generic-label">输入</span>
        <pre class="edp-pre">{{ formatJson(step.inputs) }}</pre>
      </div>
      <div v-if="hasOutputs" class="edp-generic-block">
        <span class="edp-generic-label">输出</span>
        <pre v-if="!outputsEmpty" class="edp-pre">{{ formatJson(step.outputs) }}</pre>
        <p v-else class="edp-generic-empty-msg">（无有效输出）</p>
      </div>
      <div v-if="!hasInputs && !hasOutputs" class="edp-generic-empty">(无输入输出)</div>
    </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { formatJson, isOutputsEmpty } from './shared'
import type { ParsedStep } from './shared'
import StepCardFrame from './StepCardFrame.vue'

const props = defineProps<{
  step: ParsedStep
  stepIndex?: number
}>()

const fallbackTitle = computed(() => `节点 ${(props.stepIndex ?? 0) + 1}`)

const hasInputs = computed(() => props.step.inputs && Object.keys(props.step.inputs).length > 0)
const hasOutputs = computed(() => props.step.outputs && Object.keys(props.step.outputs).length > 0)
const outputsEmpty = computed(() => isOutputsEmpty(props.step.outputs as Record<string, unknown>))

const normalizedNodeType = computed(() => (props.step.node_type || '').toLowerCase().replace(/_/g, '-'))

const typeLabelDisplay = computed(() => {
  const t = normalizedNodeType.value
  const labels: Record<string, string> = {
    'loop': '循环',
    'iteration': '迭代',
    'iteration-start': '迭代开始',
    'template-transform': '模板转换'
  }
  return labels[t] || props.step.node_type || '节点'
})
</script>

<style scoped>
.edp-generic-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.edp-generic-block {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.edp-generic-label {
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.edp-pre {
  margin: 0;
  padding: 10px 12px;
  font-size: 12px;
  line-height: 1.5;
  overflow-x: auto;
  max-height: 400px;
  overflow-y: auto;
  font-family: ui-monospace, monospace;
  color: var(--text-color);
  border-radius: 8px;
  background: var(--panel-bg);
  border: 1px solid var(--panel-border);
}

.edp-generic-empty,
.edp-generic-empty-msg {
  color: var(--panel-muted);
  font-size: 13px;
}

.edp-generic-empty-msg {
  margin: 0;
  padding: 10px 12px;
  background: var(--panel-bg);
  border-radius: 8px;
  border: 1px solid var(--panel-border);
}
</style>
