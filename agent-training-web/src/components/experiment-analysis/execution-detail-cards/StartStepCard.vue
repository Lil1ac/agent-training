<template>
  <StepCardFrame
    :step="step"
    type-label="用户输入"
    :title="step.title || '开始'"
    card-class="edp-card--start"
  >
    <div class="edp-start-box">
      <section v-if="queryText" class="edp-start-block">
        <div class="edp-start-block__label">本轮问题</div>
        <div class="edp-start-query">{{ queryText }}</div>
      </section>

      <section v-if="filesSummary" class="edp-start-block">
        <div class="edp-start-block__label">附件</div>
        <div class="edp-start-file">{{ filesSummary }}</div>
      </section>

      <section v-if="customRows.length" class="edp-start-block">
        <div class="edp-start-block__label">自定义输入</div>
        <div class="edp-start-vars">
          <div v-for="row in customRows" :key="row.key" class="edp-start-var">
            <span class="edp-start-var-key">{{ row.key }}</span>
            <pre v-if="row.multiline" class="edp-start-var-value edp-start-var-value--block">{{ row.value }}</pre>
            <span v-else class="edp-start-var-value">{{ row.value }}</span>
          </div>
        </div>
      </section>

      <div v-if="!queryText && !filesSummary && !customRows.length" class="edp-start-empty">
        无额外输入
      </div>
    </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import StepCardFrame from './StepCardFrame.vue'
import type { ParsedStep } from './shared'
import { formatStartInputValue, isStartSystemInputKey, summarizeStartFiles } from './shared'

const props = defineProps<{
  step: ParsedStep
}>()

const inputRecord = computed(() => {
  const inputs = props.step.inputs
  return inputs && typeof inputs === 'object' ? inputs as Record<string, unknown> : {}
})

const queryText = computed(() => {
  const inp = inputRecord.value
  const q = inp.query ?? inp['sys.query'] ?? inp.query_text ?? inp.input ?? inp.message
  return typeof q === 'string' ? q.trim() : ''
})

const filesSummary = computed(() => {
  const inp = inputRecord.value
  return summarizeStartFiles(inp['sys.files'] ?? inp.files)
})

const customRows = computed(() => {
  return Object.entries(inputRecord.value)
    .filter(([key]) => !isStartSystemInputKey(key))
    .map(([key, value]) => {
      const formatted = formatStartInputValue(value, key)
      return {
        key,
        value: formatted,
        multiline: formatted.includes('\n') || formatted.length > 80
      }
    })
})
</script>

<style scoped>
.edp-start-box {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.edp-start-block {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.edp-start-block__label {
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  letter-spacing: 0.04em;
}

.edp-start-query,
.edp-start-file,
.edp-start-vars {
  border: 1px solid var(--node-card-border);
  border-radius: 8px;
  background: var(--panel-bg);
}

.edp-start-query {
  padding: 10px 12px;
  color: var(--text-color);
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.6;
}

.edp-start-file {
  padding: 8px 12px;
  color: var(--text-color-secondary);
  font-size: 12px;
}

.edp-start-vars {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.edp-start-var {
  display: grid;
  grid-template-columns: minmax(72px, 0.32fr) minmax(0, 1fr);
  gap: 10px;
  padding: 8px 12px;
  border-bottom: 1px solid var(--node-card-border);
  font-size: 12px;
}

.edp-start-var:last-child {
  border-bottom: 0;
}

.edp-start-var-key {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 600;
  color: var(--panel-muted);
}

.edp-start-var-value {
  min-width: 0;
  margin: 0;
  word-break: break-word;
  color: var(--text-color);
}

.edp-start-var-value--block {
  max-height: 180px;
  overflow: auto;
  padding: 8px 10px;
  border-radius: 6px;
  background: var(--node-card-bg);
  font-family: ui-monospace, "SF Mono", monospace;
  line-height: 1.5;
  white-space: pre-wrap;
}

.edp-start-empty {
  color: var(--panel-muted);
  font-size: 13px;
  padding: 8px 0;
}
</style>
