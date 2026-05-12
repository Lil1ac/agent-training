<template>
  <StepCardFrame
    :step="step"
    type-label="变量聚合器"
    :title="step.title || '变量聚合器'"
    card-class="edp-card--variable-aggregator"
  >
    <div class="edp-varagg-section">
      <div v-if="hasAggregatedList" class="edp-varagg-block edp-varagg-teaching">
        <p class="edp-varagg-hint">变量聚合器将上游多个节点的输出合并为一个列表，供后续节点使用。每条内容来自上一级节点（可能是知识库检索、代码、LLM 等），此处按顺序展示。</p>

        <!-- 输入：待聚合项 -->
        <div v-if="inputItems.length" class="edp-varagg-group">
          <span class="edp-varagg-label">输入（待聚合项）</span>
          <span class="edp-varagg-count">共 {{ inputItems.length }} 条</span>
          <div class="edp-varagg-list">
            <div
              v-for="(item, idx) in inputItems"
              :key="idx"
              class="edp-varagg-item"
            >
              <span class="edp-varagg-item-index">{{ idx + 1 }}</span>
              <div class="edp-varagg-item-body">
                <div v-if="isItemPlainText(item)" class="edp-varagg-item-content">{{ itemDisplayText(item) }}</div>
                <pre v-else class="edp-varagg-item-pre">{{ itemDisplayText(item) }}</pre>
                <div v-if="itemMetaText(item)" class="edp-varagg-item-meta">{{ itemMetaText(item) }}</div>
              </div>
            </div>
          </div>
        </div>

        <!-- 输出：聚合结果 -->
        <div v-if="outputItems.length" class="edp-varagg-group">
          <span class="edp-varagg-label">输出（聚合结果）</span>
          <span class="edp-varagg-count">共 {{ outputItems.length }} 条</span>
          <div class="edp-varagg-list">
            <div
              v-for="(item, idx) in outputItems"
              :key="idx"
              class="edp-varagg-item edp-varagg-item--output"
            >
              <span class="edp-varagg-item-index">{{ idx + 1 }}</span>
              <div class="edp-varagg-item-body">
                <div v-if="isItemPlainText(item)" class="edp-varagg-item-content">{{ itemDisplayText(item) }}</div>
                <pre v-else class="edp-varagg-item-pre">{{ itemDisplayText(item) }}</pre>
                <div v-if="itemMetaText(item)" class="edp-varagg-item-meta">{{ itemMetaText(item) }}</div>
              </div>
            </div>
          </div>
        </div>
      </div>

      <!-- 无聚合列表时回退：原始 variables / result / output -->
      <template v-else>
        <div v-if="variablesValue" class="edp-varagg-block">
          <span class="edp-varagg-label">变量</span>
          <pre class="edp-varagg-value">{{ variablesValue }}</pre>
        </div>
        <div v-if="resultValue" class="edp-varagg-block">
          <span class="edp-varagg-label">result</span>
          <pre class="edp-varagg-value">{{ resultValue }}</pre>
        </div>
        <div v-if="outputOnlyValue" class="edp-varagg-block">
          <span class="edp-varagg-label">output</span>
          <pre class="edp-varagg-value">{{ outputOnlyValue }}</pre>
        </div>
      </template>
      <div v-if="!hasAggregatedList && !variablesValue && !resultValue && !outputOnlyValue" class="edp-varagg-empty">(无输入输出)</div>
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

/** 输入：inputs.result 数组（上游节点输出列表） */
const inputItems = computed((): unknown[] => {
  const raw = inp.value.result
  return Array.isArray(raw) ? raw : []
})

/** 输出：outputs.output 数组 */
const outputItems = computed((): unknown[] => {
  const raw = out.value.output
  return Array.isArray(raw) ? raw : []
})

const hasAggregatedList = computed(() => inputItems.value.length > 0 || outputItems.value.length > 0)

/** 单条是否为“纯文本”（字符串或可单行展示），用 div 展示；否则用 pre */
function isItemPlainText(item: unknown): boolean {
  if (typeof item === 'string') return true
  if (typeof item === 'number' || typeof item === 'boolean') return true
  if (item != null && typeof item === 'object' && !Array.isArray(item)) {
    const o = item as Record<string, unknown>
    if (o.content != null && typeof o.content === 'string' && (o.text == null || o.text === '')) return true
    if (o.text != null && typeof o.text === 'string' && (o.content == null || o.content === '')) return true
  }
  return false
}

/** 单条主内容展示：兼容字符串、数字、带 content/text 的对象、任意对象 */
function itemDisplayText(item: unknown): string {
  if (item == null) return '—'
  if (typeof item === 'string') return item.trim() || '—'
  if (typeof item === 'number' || typeof item === 'boolean') return String(item)
  if (Array.isArray(item)) return formatValueFull(item)
  if (typeof item === 'object') {
    const o = item as Record<string, unknown>
    const content = o.content ?? o.text
    if (content != null && String(content).trim() !== '') return String(content).trim()
    return formatValueFull(item)
  }
  return String(item)
}

/** 单条可选附加信息（如来源、相关度），仅当存在时显示，不限定知识库 */
function itemMetaText(item: unknown): string {
  if (item == null || typeof item !== 'object' || Array.isArray(item)) return ''
  const o = item as Record<string, unknown>
  const meta = o.metadata as Record<string, unknown> | undefined
  const parts: string[] = []
  const title = o.title ?? meta?.document_name ?? meta?.dataset_name
  if (title != null && String(title).trim() !== '') parts.push(String(title).trim())
  const score = meta?.score ?? o.score
  if (typeof score === 'number' && !Number.isNaN(score)) parts.push(`相关度 ${Math.round(score * 100) / 100}`)
  return parts.join(' · ')
}

/** 兼容：无列表时显示原始 JSON */
const variablesValue = computed(() =>
  inp.value.variables !== undefined ? formatValueFull(inp.value.variables) : ''
)
const resultValue = computed(() =>
  out.value.result !== undefined && !Array.isArray(out.value.result) ? formatValueFull(out.value.result) : ''
)
const outputOnlyValue = computed(() =>
  out.value.output !== undefined && !Array.isArray(out.value.output) ? formatValueFull(out.value.output) : ''
)
</script>

<style scoped>
.edp-varagg-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.edp-varagg-block {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.edp-varagg-label {
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.edp-varagg-value {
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

.edp-varagg-empty {
  color: var(--panel-muted);
  font-size: 13px;
}

/* 教学用：列表展示 */
.edp-varagg-teaching {
  background: linear-gradient(180deg, var(--panel-bg) 0%, var(--panel-bg) 100%);
  border: 1px solid var(--card-border);
  border-radius: 12px;
  padding: 14px 16px;
  box-shadow: var(--card-shadow);
}

.edp-varagg-hint {
  margin: 0 0 12px 0;
  font-size: 12px;
  color: var(--text-color-secondary);
  line-height: 1.5;
}

.edp-varagg-group {
  margin-top: 12px;
}

.edp-varagg-group:first-of-type {
  margin-top: 0;
}

.edp-varagg-count {
  font-size: 11px;
  color: var(--panel-muted);
  margin-left: 8px;
}

.edp-varagg-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 8px;
}

.edp-varagg-item {
  display: flex;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #fff;
  border: 1px solid var(--card-border);
}

.edp-varagg-item--output {
  border-color: #c7d2fe;
  background: #eef2ff;
}

.edp-varagg-item-index {
  flex-shrink: 0;
  width: 22px;
  height: 22px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 700;
  color: #4f46e5;
  background: #e0e7ff;
  border-radius: 50%;
}

.edp-varagg-item--output .edp-varagg-item-index {
  color: #4338ca;
  background: #c7d2fe;
}

.edp-varagg-item-body {
  flex: 1;
  min-width: 0;
}

.edp-varagg-item-content {
  font-size: 13px;
  color: var(--text-color);
  line-height: 1.5;
  word-break: break-word;
  max-height: 120px;
  overflow-y: auto;
}

.edp-varagg-item-pre {
  margin: 0;
  font-size: 12px;
  font-family: ui-monospace, monospace;
  color: var(--text-color);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 120px;
  overflow-y: auto;
  line-height: 1.45;
}

.edp-varagg-item-meta {
  margin-top: 6px;
  font-size: 11px;
  color: var(--text-color-secondary);
}
</style>
