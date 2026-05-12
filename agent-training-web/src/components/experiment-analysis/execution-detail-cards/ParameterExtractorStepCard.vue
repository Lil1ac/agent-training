<template>
  <StepCardFrame
    :step="step"
    type-label="参数提取器"
    :title="step.title || '参数提取器'"
    card-class="edp-card--parameter-extractor"
  >
    <div class="edp-pe-section">
      <!-- 有结构化数据：分块展示 输入 → 参数定义 → 输出 → 用量 -->
      <template v-if="hasStructuredData">
        <div v-if="queryValue" class="edp-pe-block">
          <span class="edp-pe-label">输入</span>
          <pre class="edp-pe-value-block">{{ queryValue }}</pre>
        </div>

        <div v-if="parametersList.length" class="edp-pe-block">
          <span class="edp-pe-label">参数定义</span>
          <div class="edp-pe-params">
            <div
              v-for="(p, i) in parametersList"
              :key="i"
              class="edp-pe-param"
            >
              <span class="edp-pe-param-name">{{ p.name ?? '—' }}</span>
              <span class="edp-pe-param-type">({{ p.type ?? 'string' }})</span>
              <span v-if="p.required" class="edp-pe-param-required">必填</span>
            </div>
          </div>
        </div>

        <div v-if="extractedEntries.length" class="edp-pe-block">
          <span class="edp-pe-label">输出</span>
          <div class="edp-pe-outputs">
            <div
              v-for="(e, i) in extractedEntries"
              :key="i"
              class="edp-pe-output-row"
            >
              <span class="edp-pe-output-key">{{ e.key }}</span>
              <div class="edp-pe-output-val">{{ e.displayValue }}</div>
            </div>
          </div>
        </div>
        <div v-else-if="resultValue" class="edp-pe-block">
          <span class="edp-pe-label">输出</span>
          <pre class="edp-pe-value-block">{{ resultValue }}</pre>
        </div>

        <div v-if="usageSummary" class="edp-pe-block edp-pe-usage-wrap">
          <span class="edp-pe-label">用量</span>
          <span class="edp-pe-usage">{{ usageSummary }}</span>
        </div>
      </template>

      <!-- 无结构化数据：简单 query / result -->
      <template v-else>
        <div v-if="queryValue" class="edp-pe-block">
          <span class="edp-pe-label">query</span>
          <pre class="edp-pe-value-block">{{ queryValue }}</pre>
        </div>
        <div v-if="resultValue" class="edp-pe-block">
          <span class="edp-pe-label">result</span>
          <pre class="edp-pe-value-block">{{ resultValue }}</pre>
        </div>
        <div v-if="!queryValue && !resultValue" class="edp-pe-empty">(无输入输出)</div>
      </template>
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

const queryValue = computed(() =>
  inp.value.query !== undefined ? formatValueFull(inp.value.query) : ''
)

/** inputs.parameters: [{ name, description, type, required, options }] */
interface ParamDef {
  name?: string
  description?: string
  type?: string
  required?: boolean
  options?: unknown
}
const parametersList = computed((): ParamDef[] => {
  const raw = inp.value.parameters
  if (!Array.isArray(raw)) return []
  return raw as ParamDef[]
})

/** outputs 中排除 __ 开头的内部字段，得到提取出的参数键值 */
const extractedEntries = computed(() => {
  const o = out.value
  if (!o || typeof o !== 'object') return []
  return Object.entries(o)
    .filter(([key]) => !key.startsWith('__'))
    .map(([key, value]) => ({
      key,
      displayValue: formatValueFull(value)
    }))
})

const hasStructuredData = computed(
  () => queryValue.value !== '' || parametersList.value.length > 0 || extractedEntries.value.length > 0
)

/** 兼容：outputs.result 或单一输出 */
const resultValue = computed(() => {
  if (out.value.result !== undefined) return formatValueFull(out.value.result)
  if (extractedEntries.value.length > 0) return ''
  const keys = Object.keys(out.value).filter((k) => !k.startsWith('__'))
  if (keys.length === 1) return formatValueFull(out.value[keys[0]])
  return ''
})

/** 用量摘要：outputs.__usage */
const usageSummary = computed(() => {
  const usage = out.value.__usage as Record<string, unknown> | undefined
  if (!usage || typeof usage !== 'object') return ''
  const tokens = usage.total_tokens ?? usage.completion_tokens
  const price = usage.total_price
  const parts: string[] = []
  if (tokens != null) parts.push(`Token: ${tokens}`)
  if (price != null) parts.push(`费用: ${price}`)
  return parts.length ? parts.join(' · ') : ''
})
</script>

<style scoped>
.edp-pe-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.edp-pe-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.edp-pe-label {
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.edp-pe-value-block {
  margin: 0;
  font-family: ui-monospace, monospace;
  font-size: 12px;
  line-height: 1.5;
  color: var(--text-color);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 280px;
  overflow-y: auto;
  border-radius: 8px;
  background: var(--panel-bg);
  border: 1px solid var(--panel-border);
  padding: 10px 12px;
}

.edp-pe-params {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.edp-pe-param {
  display: flex;
  align-items: center;
  gap: 6px 10px;
  flex-wrap: wrap;
  padding: 6px 10px;
  font-size: 12px;
  background: var(--panel-bg);
  border-radius: 6px;
  border: 1px solid var(--panel-border);
}

.edp-pe-param-name {
  font-weight: 600;
  font-family: ui-monospace, monospace;
  color: var(--text-color-secondary);
}

.edp-pe-param-type {
  color: var(--text-color-secondary);
  font-size: 11px;
}

.edp-pe-param-required {
  font-size: 10px;
  font-weight: 600;
  color: #b45309;
  background: #fef3c7;
  padding: 2px 6px;
  border-radius: 4px;
  margin-left: auto;
}

.edp-pe-outputs {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.edp-pe-output-row {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 8px 10px;
  background: var(--panel-bg);
  border-radius: 6px;
  border: 1px solid var(--panel-border);
}

.edp-pe-output-key {
  font-weight: 600;
  font-family: ui-monospace, monospace;
  color: var(--text-color-secondary);
  font-size: 12px;
}

.edp-pe-output-val {
  font-size: 12px;
  line-height: 1.5;
  color: var(--text-color);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 200px;
  overflow-y: auto;
}

.edp-pe-usage-wrap {
  flex-direction: row;
  align-items: center;
  gap: 10px;
}

.edp-pe-usage {
  font-size: 12px;
  color: var(--panel-muted);
}

.edp-pe-empty {
  color: var(--panel-muted);
  font-size: 13px;
}
</style>
