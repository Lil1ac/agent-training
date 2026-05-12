<template>
  <StepCardFrame
    :step="step"
    type-label="变量赋值"
    :title="step.title || '变量赋值'"
    card-class="edp-card--assigner"
  >
    <div class="edp-assigner-section">
      <!-- 赋值规则：inputs.items -->
      <div v-if="assignmentRules.length" class="edp-assigner-block">
        <span class="edp-assigner-label">赋值规则</span>
        <div class="edp-assigner-rules">
          <div
            v-for="(rule, i) in assignmentRules"
            :key="i"
            class="edp-assigner-rule"
          >
            <span class="edp-assigner-rule-var">{{ rule.variableName }}</span>
            <span class="edp-assigner-rule-op">{{ rule.operationLabel }}</span>
            <span class="edp-assigner-rule-val">{{ rule.valueDisplay }}</span>
          </div>
        </div>
      </div>

      <!-- 执行结果：process_data.__updated_variables 或 process_data -->
      <div v-if="updatedVariables.length" class="edp-assigner-block">
        <span class="edp-assigner-label">执行结果</span>
        <div class="edp-assigner-results">
          <div
            v-for="(uv, i) in updatedVariables"
            :key="i"
            class="edp-assigner-result-row"
          >
            <span class="edp-assigner-result-name">{{ uv.name }}</span>
            <span class="edp-assigner-result-type">({{ uv.value_type || 'any' }})</span>
            <div class="edp-assigner-result-value">
              <span v-if="uv.expandable && !expandedSet.has(uv.name)" class="edp-assigner-result-preview">
                {{ uv.preview }}
                <button type="button" class="edp-assigner-expand-btn" @click="toggleExpand(uv.name)">展开</button>
              </span>
              <template v-else>
                {{ uv.formatted }}
              </template>
            </div>
          </div>
        </div>
      </div>

      <!-- 运行中无结果 -->
      <div v-if="isRunning && assignmentRules.length" class="edp-assigner-running">
        执行中…
      </div>

      <!-- 无任何数据 -->
      <div v-if="!assignmentRules.length && !updatedVariables.length && !isRunning" class="edp-assigner-empty">
        (无输入输出)
      </div>
    </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import StepCardFrame from './StepCardFrame.vue'
import { formatValueFull } from './shared'
import type { ParsedStep } from './shared'

const props = defineProps<{
  step: ParsedStep
}>()

/** 已展开的长文本变量名集合 */
const expandedSet = ref(new Set<string>())
function toggleExpand(name: string) {
  expandedSet.value = new Set(expandedSet.value).add(name)
}

const inp = computed(() => (props.step.inputs || {}) as Record<string, unknown>)
const processData = computed(() => (props.step.process_data || {}) as Record<string, unknown>)
/** 运行中：无 process_data 且有赋值规则时视为执行中 */
const isRunning = computed(() => {
  if (props.step.event === 'node_started') return true
  const hasRules = assignmentRules.value.length > 0
  const hasResult = Object.keys(processData.value).length > 0
  return hasRules && !hasResult
})

/** 赋值规则：从 inputs.items 解析为展示用数组 */
const assignmentRules = computed(() => {
  const items = inp.value.items
  if (!Array.isArray(items) || items.length === 0) return []
  return items.map((item: Record<string, unknown>) => {
    const selector = item.variable_selector
    const variableName = Array.isArray(selector) && selector.length > 0
      ? String(selector[selector.length - 1])
      : (selector != null ? String(selector) : '—')
    const op = item.operation as string
    const operationLabel = op === 'over-write' ? '=' : op || '='
    const inputType = item.input_type as string
    const val = item.value
    let valueDisplay: string
    if (inputType === 'constant') {
      valueDisplay = formatValueFull(val)
    } else if (inputType === 'variable' && Array.isArray(val) && val.length > 0) {
      valueDisplay = `来自变量 ${val[val.length - 1]}`
    } else {
      valueDisplay = formatValueFull(val)
    }
    return { variableName, operationLabel, valueDisplay }
  })
})

const TRUNCATE_LEN = 80

/** 执行结果：优先用 __updated_variables，否则用 process_data 中非 __ 开头的键 */
const updatedVariables = computed(() => {
  const pd = processData.value
  const updated = pd?.__updated_variables
  if (Array.isArray(updated) && updated.length > 0) {
    return updated.map((u: Record<string, unknown>) => {
      const name = String(u.name ?? '—')
      const valueType = (u.value_type as string) || 'any'
      const newVal = u.new_value
      const formatted = formatValueFull(newVal)
      const str = typeof newVal === 'string' ? newVal : formatted
      const expandable = str.length > TRUNCATE_LEN
      const preview = expandable ? str.slice(0, TRUNCATE_LEN) + '…' : str
      return {
        name,
        value_type: valueType,
        formatted,
        preview,
        expandable
      }
    })
  }
  const entries = Object.entries(pd).filter(([k]) => !k.startsWith('__'))
  if (entries.length === 0) return []
  return entries.map(([name, newVal]) => {
    const formatted = formatValueFull(newVal)
    const str = typeof newVal === 'string' ? newVal : formatted
    const expandable = str.length > TRUNCATE_LEN
    const preview = expandable ? str.slice(0, TRUNCATE_LEN) + '…' : str
    return {
      name,
      value_type: 'any',
      formatted,
      preview,
      expandable
    }
  })
})
</script>

<style scoped>
.edp-assigner-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.edp-assigner-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.edp-assigner-label {
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.edp-assigner-rules {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.edp-assigner-rule {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto minmax(0, 2fr);
  align-items: baseline;
  gap: 10px;
  font-size: 12px;
  padding: 6px 10px;
  background: var(--panel-bg);
  border-radius: 6px;
  border: 1px solid var(--panel-border);
}

.edp-assigner-rule-var {
  font-weight: 600;
  color: var(--text-color-secondary);
  font-family: ui-monospace, monospace;
}

.edp-assigner-rule-op {
  color: var(--text-color-secondary);
  font-weight: 600;
}

.edp-assigner-rule-val {
  color: var(--text-color);
  word-break: break-word;
  white-space: pre-wrap;
}

.edp-assigner-results {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.edp-assigner-result-row {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 6px 10px;
  padding: 8px 10px;
  background: var(--panel-bg);
  border-radius: 6px;
  border: 1px solid var(--panel-border);
}

.edp-assigner-result-name {
  font-weight: 600;
  font-family: ui-monospace, monospace;
  color: var(--text-color-secondary);
  font-size: 12px;
}

.edp-assigner-result-type {
  font-size: 11px;
  color: var(--panel-muted);
}

.edp-assigner-result-value {
  width: 100%;
  font-size: 12px;
  line-height: 1.5;
  color: var(--text-color);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 320px;
  overflow-y: auto;
}

.edp-assigner-result-preview {
  display: inline;
}

.edp-assigner-expand-btn {
  margin-left: 6px;
  padding: 2px 8px;
  font-size: 11px;
  color: var(--text-color-secondary);
  background: var(--el-fill-color-light);
  border: none;
  border-radius: 4px;
  cursor: pointer;
}

.edp-assigner-expand-btn:hover {
  background: var(--el-fill-color);
  color: var(--text-color-secondary);
}

.edp-assigner-running {
  font-size: 12px;
  color: var(--panel-muted);
  font-style: italic;
}

.edp-assigner-empty {
  color: var(--panel-muted);
  font-size: 13px;
}
</style>
