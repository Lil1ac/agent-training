<template>
  <StepCardFrame
    :step="step"
    type-label="用户输入"
    :title="step.title || '开始'"
    card-class="edp-card--start"
  >
    <div class="edp-start-section">
        <span class="edp-start-section__label">入参</span>
        <div class="edp-start-box">
          <template v-if="queryText">
            <div class="edp-start-query">
              <span class="edp-start-query-label">query</span>
              <div class="edp-start-query-value">{{ queryText }}</div>
            </div>
          </template>
          <div v-if="otherKeys.length" class="edp-start-vars">
            <div v-for="key in otherKeys" :key="key" class="edp-start-var">
              <span class="edp-start-var-key">{{ key }}</span>
              <span class="edp-start-var-value">{{ formatValue((step.inputs as Record<string, unknown>)[key]) }}</span>
            </div>
          </div>
          <div v-if="!queryText && !otherKeys.length" class="edp-generic-box">
            <pre class="edp-pre">{{ formatJson(step.inputs) }}</pre>
          </div>
        </div>
      </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { formatJson } from './shared'
import StepCardFrame from './StepCardFrame.vue'
import type { ParsedStep } from './shared'

const props = defineProps<{
  step: ParsedStep
}>()

const queryText = computed(() => {
  const inp = props.step.inputs as Record<string, unknown> | undefined
  if (!inp) return ''
  const q = inp.query ?? inp.query_text ?? inp.input ?? inp.message
  return typeof q === 'string' ? q : ''
})

const otherKeys = computed(() => {
  const inp = props.step.inputs as Record<string, unknown> | undefined
  if (!inp) return []
  const skip = new Set(['query', 'query_text', 'input', 'message'])
  return Object.keys(inp).filter((k) => !skip.has(k) && !k.startsWith('sys.') && k !== 'sys')
})

function formatValue(v: unknown): string {
  if (v == null) return '—'
  if (typeof v === 'string') return v
  if (typeof v === 'object') return JSON.stringify(v, null, 2)
  return String(v)
}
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
  background: #f0fdf4;
  border-bottom: 1px solid var(--edp-border, #e2e8f0);
  font-size: 13px;
}

.edp-card-type {
  font-size: 11px;
  font-weight: 600;
  color: #166534;
  text-transform: uppercase;
  padding: 2px 6px;
  background: #dcfce7;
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

.edp-start-section__label {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: var(--edp-muted, #64748b);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 8px;
}

.edp-start-box {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.edp-start-query {
  padding: 12px 14px;
  background: linear-gradient(135deg, #eff6ff 0%, #dbeafe 100%);
  border-radius: 8px;
  border-left: 4px solid #0ea5e9;
}

.edp-start-query-label {
  display: block;
  font-size: 10px;
  font-weight: 600;
  color: var(--edp-muted, #64748b);
  margin-bottom: 6px;
}

.edp-start-query-value {
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 13px;
  color: #0f172a;
}

.edp-start-vars {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.edp-start-var {
  display: flex;
  gap: 10px;
  align-items: flex-start;
  font-size: 12px;
}

.edp-start-var-key {
  flex-shrink: 0;
  font-weight: 600;
  color: var(--edp-muted, #64748b);
}

.edp-start-var-value {
  word-break: break-word;
  font-family: ui-monospace, monospace;
  color: #334155;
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
</style>
