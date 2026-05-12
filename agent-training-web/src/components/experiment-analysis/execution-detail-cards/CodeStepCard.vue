<template>
  <StepCardFrame
    :step="step"
    type-label="代码执行"
    :title="step.title || '代码执行'"
    card-class="edp-card--code"
  >
    <div class="edp-code-section">
      <!-- 输入（除 code/language 外的其他入参） -->
      <div v-if="inputFields.length" class="edp-code-block">
        <span class="edp-code-label">输入</span>
        <div class="edp-code-box">
          <div v-for="(f, i) in inputFields" :key="'in-' + i" class="edp-code-row">
            <span class="edp-code-key">{{ f.label }}</span>
            <div class="edp-code-value-wrap">
              <span v-if="f.expandable && !expandedSet.has(f.expandId)" class="edp-code-preview">
                {{ f.preview }}
                <button type="button" class="edp-code-expand-btn" @click="toggleExpand(f.expandId)">展开</button>
              </span>
              <pre v-else class="edp-code-value">{{ f.value }}</pre>
            </div>
          </div>
        </div>
      </div>

      <!-- 输出 -->
      <div v-if="outputFields.length" class="edp-code-block">
        <span class="edp-code-label">输出</span>
        <div class="edp-code-box">
          <div v-for="(f, i) in outputFields" :key="'out-' + i" class="edp-code-row">
            <span class="edp-code-key">{{ f.label }}</span>
            <div class="edp-code-value-wrap">
              <span v-if="f.expandable && !expandedSet.has(f.expandId)" class="edp-code-preview">
                {{ f.preview }}
                <button type="button" class="edp-code-expand-btn" @click="toggleExpand(f.expandId)">展开</button>
              </span>
              <pre v-else class="edp-code-value">{{ f.value }}</pre>
            </div>
          </div>
        </div>
      </div>

      <!-- 运行中 -->
      <div v-if="isRunning" class="edp-code-running">执行中…</div>

      <!-- 无数据 -->
      <div v-if="!inputFields.length && !outputFields.length && !isRunning" class="edp-code-empty">(无输入输出)</div>
    </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import StepCardFrame from './StepCardFrame.vue'
import { formatValueFull } from './shared'
import type { ParsedStep } from './shared'

const TRUNCATE_LEN = 80

const props = defineProps<{
  step: ParsedStep
}>()

const expandedSet = ref(new Set<string>())
function toggleExpand(id: string) {
  expandedSet.value = new Set(expandedSet.value).add(id)
}

const inp = computed(() => (props.step.inputs || {}) as Record<string, unknown>)
const out = computed(() => (props.step.outputs || {}) as Record<string, unknown>)

/** 输入中忽略的键（代码/语言字段不再在「输入」里展示） */
const INPUT_SKIP_KEYS = new Set(['code', 'code_content', 'script', 'language', 'code_language'])

const inputFields = computed(() => {
  return Object.entries(inp.value)
    .filter(([k]) => !INPUT_SKIP_KEYS.has(k))
    .map(([k, v]) => toDisplayField(k, formatValueFull(v), 'in'))
})

/** 展示所有输出变量（支持多个，与代码节点 data.outputs 配置一致） */
const outputFields = computed(() => {
  return Object.entries(out.value).map(([k, v]) => toDisplayField(k, formatValueFull(v), 'out'))
})

function toDisplayField(label: string, value: string, prefix: 'in' | 'out') {
  const expandId = `${prefix}-${label}`
  const str = value
  const expandable = str.length > TRUNCATE_LEN
  const preview = expandable ? str.slice(0, TRUNCATE_LEN) + '…' : str
  return { label, value, preview, expandable, expandId }
}

/** 运行中：无输出且有输入或为 node_started */
const isRunning = computed(() => {
  if (props.step.event === 'node_started') return true
  const hasOut = Object.keys(out.value).length > 0
  const hasIn = Object.keys(inp.value).length > 0
  return hasIn && !hasOut
})
</script>

<style scoped>
.edp-code-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.edp-code-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.edp-code-label {
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.edp-code-box {
  border-radius: 8px;
  background: var(--panel-bg);
  border: 1px solid var(--panel-border);
  padding: 10px 12px;
}

.edp-code-row {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-bottom: 10px;
  font-size: 12px;
}

.edp-code-row:last-child {
  margin-bottom: 0;
}

.edp-code-key {
  font-weight: 600;
  color: var(--text-color-secondary);
  font-family: ui-monospace, monospace;
}

.edp-code-value-wrap {
  min-height: 0;
}

.edp-code-preview {
  display: inline;
  white-space: pre-wrap;
  word-break: break-word;
}

.edp-code-expand-btn {
  margin-left: 6px;
  padding: 2px 8px;
  font-size: 11px;
  color: var(--text-color-secondary);
  background: var(--el-fill-color-light);
  border: none;
  border-radius: 4px;
  cursor: pointer;
}

.edp-code-expand-btn:hover {
  background: var(--el-fill-color);
  color: var(--text-color-secondary);
}

.edp-code-value {
  margin: 0;
  font-family: ui-monospace, monospace;
  font-size: 12px;
  line-height: 1.5;
  color: var(--text-color);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 320px;
  overflow-y: auto;
}

.edp-code-running {
  font-size: 12px;
  color: var(--panel-muted);
  font-style: italic;
}

.edp-code-empty {
  color: var(--panel-muted);
  font-size: 13px;
}
</style>
