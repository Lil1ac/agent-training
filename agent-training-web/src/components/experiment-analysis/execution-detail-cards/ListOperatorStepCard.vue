<template>
  <StepCardFrame
    :step="step"
    type-label="列表操作"
    :title="step.title || '列表操作'"
    card-class="edp-card--list-operator"
  >
    <div class="edp-list-section">
      <div v-if="listValue" class="edp-list-block">
        <span class="edp-list-label">输入列表</span>
        <pre class="edp-list-value">{{ listValue }}</pre>
      </div>
      <div v-if="ruleValue" class="edp-list-block">
        <span class="edp-list-label">处理规则</span>
        <span class="edp-list-val">{{ ruleValue }}</span>
      </div>
      <div v-if="resultValue" class="edp-list-block">
        <span class="edp-list-label">处理结果</span>
        <pre class="edp-list-value">{{ resultValue }}</pre>
      </div>
      <div v-if="firstRecordValue" class="edp-list-block">
        <span class="edp-list-label">首条记录</span>
        <pre class="edp-list-value">{{ firstRecordValue }}</pre>
      </div>
      <div v-if="lastRecordValue" class="edp-list-block">
        <span class="edp-list-label">末条记录</span>
        <pre class="edp-list-value">{{ lastRecordValue }}</pre>
      </div>
      <div v-if="!listValue && !ruleValue && !resultValue && !firstRecordValue && !lastRecordValue" class="edp-list-empty">(无输入输出)</div>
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
  inp.value.variable !== undefined ? formatValueFull(inp.value.variable) : ''
)

const ruleValue = computed(() => {
  const parts: string[] = []
  const processData = (props.step.process_data || {}) as Record<string, any>
  if (processData.filter_by?.enabled) parts.push('过滤')
  if (processData.extract_by?.enabled) parts.push(`提取第 ${processData.extract_by.serial || 1} 段`)
  if (processData.order_by?.enabled) parts.push(`排序 ${processData.order_by.value || 'asc'}`)
  if (processData.limit?.enabled) parts.push(`限制 ${processData.limit.size ?? 10}`)
  return parts.join(' · ')
})

const resultValue = computed(() =>
  out.value.result !== undefined ? formatValueFull(out.value.result) : ''
)

const firstRecordValue = computed(() =>
  out.value.first_record !== undefined ? formatValueFull(out.value.first_record) : ''
)

const lastRecordValue = computed(() =>
  out.value.last_record !== undefined ? formatValueFull(out.value.last_record) : ''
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
