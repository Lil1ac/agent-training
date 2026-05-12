<template>
  <StepCardFrame
    :step="step"
    type-label="HTTP 请求"
    :title="step.title || 'HTTP 请求'"
    card-class="edp-card--http"
  >
    <div class="edp-http-section">
      <div v-if="hasInputs" class="edp-http-block">
        <span class="edp-http-label">输入</span>
        <div class="edp-http-box">
          <div v-if="method" class="edp-http-row"><span class="edp-http-key">method</span><span class="edp-http-val">{{ method }}</span></div>
          <div v-if="url" class="edp-http-row"><span class="edp-http-key">url</span><span class="edp-http-val">{{ url }}</span></div>
          <div v-if="bodyValue" class="edp-http-row"><span class="edp-http-key">body</span><pre class="edp-http-pre">{{ bodyValue }}</pre></div>
        </div>
      </div>
      <div v-if="hasOutputs" class="edp-http-block">
        <span class="edp-http-label">输出</span>
        <div class="edp-http-box">
          <div v-if="statusCode != null" class="edp-http-row"><span class="edp-http-key">status_code</span><span class="edp-http-val">{{ statusCode }}</span></div>
          <div v-if="bodyOutValue" class="edp-http-row"><span class="edp-http-key">body</span><pre class="edp-http-pre">{{ bodyOutValue }}</pre></div>
        </div>
      </div>
      <div v-if="!hasInputs && !hasOutputs" class="edp-http-empty">(无输入输出)</div>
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

const method = computed(() => inp.value.method != null ? String(inp.value.method) : '')
const url = computed(() => inp.value.url != null ? String(inp.value.url) : '')
const bodyValue = computed(() => inp.value.body !== undefined ? formatValueFull(inp.value.body) : '')

const statusCode = computed(() => out.value.status_code)
const bodyOutValue = computed(() =>
  out.value.body !== undefined ? formatValueFull(out.value.body) : ''
)

const hasInputs = computed(() => !!method.value || !!url.value || !!bodyValue.value)
const hasOutputs = computed(() => statusCode.value != null || !!bodyOutValue.value)
</script>

<style scoped>
.edp-http-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.edp-http-block {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.edp-http-label {
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.edp-http-box {
  border-radius: 8px;
  background: var(--panel-bg);
  border: 1px solid var(--panel-border);
  padding: 10px 12px;
}

.edp-http-row {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-bottom: 8px;
  font-size: 12px;
}

.edp-http-row:last-child {
  margin-bottom: 0;
}

.edp-http-key {
  font-weight: 600;
  color: var(--panel-muted);
}

.edp-http-val {
  word-break: break-word;
  color: var(--text-color);
}

.edp-http-pre {
  margin: 0;
  font-family: ui-monospace, monospace;
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 400px;
  overflow-y: auto;
  color: var(--text-color);
}

.edp-http-empty {
  color: var(--panel-muted);
  font-size: 13px;
}
</style>
