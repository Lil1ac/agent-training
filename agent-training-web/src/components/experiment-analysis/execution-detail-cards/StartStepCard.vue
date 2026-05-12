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
        <div v-if="filesSummary" class="edp-start-files">
          <span class="edp-start-files-label">附件</span>
          <span class="edp-start-files-value">{{ filesSummary }}</span>
        </div>
        <div v-if="otherKeys.length" class="edp-start-vars">
          <div v-for="key in otherKeys" :key="key" class="edp-start-var">
            <span class="edp-start-var-key">{{ key }}</span>
            <span class="edp-start-var-value">{{ formatValue((step.inputs as Record<string, unknown>)[key]) }}</span>
          </div>
        </div>
        <!-- 无用户输入时只显示友好空状态，不展示含 sys.* 等内部字段的原始 JSON -->
        <div v-if="!queryText && !filesSummary && !otherKeys.length" class="edp-start-empty">
          （无用户输入）
        </div>
      </div>
    </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import StepCardFrame from './StepCardFrame.vue'
import type { ParsedStep } from './shared'

const props = defineProps<{
  step: ParsedStep
}>()

/** 聊天工作流入参可能为 sys.query；普通工作流为 query / query_text 等 */
const queryText = computed(() => {
  const inp = props.step.inputs as Record<string, unknown> | undefined
  if (!inp) return ''
  const q =
    inp.query ??
    inp['sys.query'] ??
    inp.query_text ??
    inp.input ??
    inp.message
  return typeof q === 'string' ? q : ''
})

/** 聊天工作流 sys.files：仅展示数量，不展示原始 JSON；无附件时不显示此行 */
const filesSummary = computed(() => {
  const inp = props.step.inputs as Record<string, unknown> | undefined
  if (!inp) return ''
  const files = inp['sys.files'] ?? inp.files
  if (!Array.isArray(files) || files.length === 0) return ''
  return `已上传 ${files.length} 个文件`
})

/** 非 sys 且非 query 的键，用于普通工作流自定义变量 */
const otherKeys = computed(() => {
  const inp = props.step.inputs as Record<string, unknown> | undefined
  if (!inp) return []
  const skip = new Set(['query', 'query_text', 'input', 'message', 'files', 'sys.query', 'sys.files'])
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
  border: 1px solid var(--panel-border);
  border-radius: 8px;
  overflow: hidden;
  background: var(--panel-surface);
}

.edp-card-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 10px 14px;
  background: #f0fdf4;
  border-bottom: 1px solid var(--panel-border);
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
  color: var(--panel-text);
}

.edp-card-duration {
  margin-left: auto;
  font-variant-numeric: tabular-nums;
  color: var(--panel-muted);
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
  color: var(--panel-muted);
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
  color: var(--panel-muted);
  margin-bottom: 6px;
}

.edp-start-query-value {
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 13px;
  color: #0f172a;
}

.edp-start-files {
  padding: 8px 12px;
  background: var(--panel-bg);
  border-radius: 6px;
  font-size: 12px;
}
.edp-start-files-label {
  font-weight: 600;
  color: var(--panel-muted);
  margin-right: 8px;
}
.edp-start-files-value {
  color: var(--text-color-secondary);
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
  color: var(--panel-muted);
}

.edp-start-var-value {
  word-break: break-word;
  font-family: ui-monospace, monospace;
  color: var(--text-color);
}

.edp-start-empty {
  color: var(--panel-muted);
  font-size: 13px;
  padding: 8px 0;
}

.edp-generic-box {
  border-radius: 8px;
  background: var(--panel-bg);
  border: 1px solid var(--panel-border);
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
  color: var(--text-color);
}
</style>
