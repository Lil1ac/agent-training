<template>
  <StepCardFrame
    :step="step"
    type-label="工具"
    :title="step.title || '工具'"
    card-class="edp-card--tool"
  >
    <div class="edp-tool-section">
      <div v-if="inputFields.length || outputFields.length" class="edp-tool-box">
        <template v-if="inputFields.length">
          <span class="edp-tool-label">输入</span>
          <div v-for="(f, i) in inputFields" :key="'in-' + i" class="edp-tool-row">
            <span class="edp-tool-key">{{ f.label }}</span>
            <pre class="edp-tool-value">{{ f.value }}</pre>
          </div>
        </template>
        <template v-if="outputFields.length">
          <span class="edp-tool-label">输出</span>
          <div v-for="(f, i) in outputFields" :key="'out-' + i" class="edp-tool-row">
            <span class="edp-tool-key">{{ f.label }}</span>
            <pre class="edp-tool-value">{{ f.value }}</pre>
          </div>
        </template>
      </div>
      <div v-else class="edp-tool-empty">(无输入输出)</div>
    </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import StepCardFrame from './StepCardFrame.vue'
import { formatValueFull } from './shared'
import { getToolCardConfig, getToolCardConfigByTitle } from '@/components/workflow/tools'
import type { ParsedStep } from './shared'

const props = defineProps<{
  step: ParsedStep
}>()

const inp = computed(() => (props.step.inputs || {}) as Record<string, unknown>)
const out = computed(() => (props.step.outputs || {}) as Record<string, unknown>)

const cardConfig = computed(() => {
  const providerName = (inp.value.provider_name ?? '') as string
  const toolName = (inp.value.tool_name ?? '') as string
  const stepTitle = (props.step.title ?? '') as string
  let config = (providerName || toolName) ? getToolCardConfig(providerName, toolName) : undefined
  if (!config && stepTitle) config = getToolCardConfigByTitle(stepTitle)
  return config
})

const inputFields = computed(() => {
  const fields: { label: string; value: string }[] = []
  const cfg = cardConfig.value
  if (cfg) {
    cfg.inputFields.forEach((f) => {
      if (inp.value[f.key] !== undefined) fields.push({ label: f.label, value: formatValueFull(inp.value[f.key]) })
    })
    if (fields.length === 0 && inp.value.tool_name != null) {
      fields.push({ label: '工具', value: String(inp.value.tool_name) })
    }
  } else {
    if (inp.value.tool_name != null) fields.push({ label: '工具', value: String(inp.value.tool_name) })
    Object.entries(inp.value).forEach(([k, v]) => {
      if (['provider_id', 'provider_name', 'provider_type', 'tool_name', 'tool_label'].includes(k)) return
      if (v === undefined || v === null || v === '') return
      fields.push({ label: k, value: formatValueFull(v) })
    })
  }
  return fields
})

const outputFields = computed(() => {
  const fields: { label: string; value: string }[] = []
  const cfg = cardConfig.value
  const hiddenOutputKeys = new Set(['files', 'json'])
  if (cfg) {
    cfg.outputFields.forEach((f) => {
      if (out.value[f.key] !== undefined) fields.push({ label: f.label, value: formatValueFull(out.value[f.key]) })
    })
    if (fields.length === 0) {
      if (out.value.text !== undefined) fields.push({ label: '结果', value: formatValueFull(out.value.text) })
      else if (out.value.result !== undefined) fields.push({ label: '结果', value: formatValueFull(out.value.result) })
    }
  } else {
    if (out.value.text !== undefined) fields.push({ label: '结果', value: formatValueFull(out.value.text) })
    else if (out.value.result !== undefined) fields.push({ label: '结果', value: formatValueFull(out.value.result) })
    if (Array.isArray(out.value.json) && out.value.json.length > 0) {
      fields.push({ label: 'JSON', value: formatValueFull(out.value.json) })
    }
    if (Array.isArray(out.value.files) && out.value.files.length > 0) {
      fields.push({ label: '文件', value: `${out.value.files.length} 个文件` })
    }
    if (fields.length === 0) {
      Object.entries(out.value).forEach(([k, v]) => {
        if (!hiddenOutputKeys.has(k)) fields.push({ label: k, value: formatValueFull(v) })
      })
    }
  }
  return fields
})
</script>

<style scoped>
.edp-tool-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.edp-tool-box {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.edp-tool-label {
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.edp-tool-row {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
}

.edp-tool-key {
  font-weight: 600;
  color: var(--panel-muted);
}

.edp-tool-value {
  margin: 0;
  font-family: ui-monospace, monospace;
  font-size: 12px;
  line-height: 1.5;
  color: var(--text-color);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 400px;
  overflow-y: auto;
  border-radius: 6px;
  background: var(--panel-bg);
  padding: 8px 10px;
}

.edp-tool-empty {
  color: var(--panel-muted);
  font-size: 13px;
}
</style>
