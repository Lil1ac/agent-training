<template>
  <StepCardFrame
    :step="step"
    type-label="结束"
    :title="step.title || '输出'"
    card-class="edp-card--end"
  >
    <div class="edp-end-section">
      <span class="edp-end-section__label">最终输出</span>
      <div class="edp-end-box">
        <div
          v-for="key in outputKeys"
          :key="key"
          class="edp-end-var"
        >
          <span class="edp-end-var-key">{{ key }}</span>
          <div
            v-if="hasMarkdownContent(key)"
            class="edp-end-var-value edp-end-var-value--md markdown-body"
            v-html="outputHtml(key)"
          />
          <span
            v-else
            class="edp-end-var-value"
          >{{ formatValue((step.outputs as Record<string, unknown>)[key]) }}</span>
        </div>
        <div v-if="!outputKeys.length" class="edp-end-empty">（无输出）</div>
      </div>
    </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { renderMarkdown } from '@/utils/markdown'
import StepCardFrame from './StepCardFrame.vue'
import type { ParsedStep } from './shared'

const props = defineProps<{
  step: ParsedStep
}>()

/** 用于展示的 output 键：不包含 json（内部结构），仅展示用户关心的字段 */
const outputKeys = computed(() => {
  const out = props.step.outputs as Record<string, unknown> | undefined
  if (!out || typeof out !== 'object') return []
  return Object.keys(out).filter((k) => k !== 'json')
})

/** 字符串或字符串数组时用 Markdown 渲染 */
function hasMarkdownContent(key: string): boolean {
  const v = (props.step.outputs as Record<string, unknown>)?.[key]
  if (typeof v === 'string') return !!v.trim()
  if (Array.isArray(v) && v.length > 0) return v.some((item) => typeof item === 'string' && item.trim())
  return false
}

function outputHtml(key: string): string {
  const v = (props.step.outputs as Record<string, unknown>)?.[key]
  if (typeof v === 'string') {
    if (!v.trim()) return ''
    return renderMarkdown(v)
  }
  if (Array.isArray(v)) {
    const parts = v
      .filter((item): item is string => typeof item === 'string')
      .map((s) => s.trim())
      .filter(Boolean)
    if (!parts.length) return ''
    return renderMarkdown(parts.join('\n\n'))
  }
  return ''
}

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
  background: #fef3c7;
  border-bottom: 1px solid var(--panel-border);
  font-size: 13px;
}

.edp-card-type {
  font-size: 11px;
  font-weight: 600;
  color: #92400e;
  text-transform: uppercase;
  padding: 2px 6px;
  background: #fde68a;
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

.edp-end-section__label {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 8px;
}

.edp-end-box {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.edp-end-var {
  display: flex;
  gap: 10px;
  align-items: flex-start;
  font-size: 12px;
}

.edp-end-var-key {
  flex-shrink: 0;
  font-weight: 600;
  color: var(--panel-muted);
}

.edp-end-var-value {
  word-break: break-word;
  white-space: pre-wrap;
  font-family: ui-monospace, monospace;
  color: var(--text-color);
}

.edp-end-var-value--md {
  font-family: inherit;
  white-space: normal;
  line-height: 1.6;
}

.edp-end-var-value--md :deep(pre),
.edp-end-var-value--md :deep(code) {
  background: var(--markdown-code-bg);
  border-radius: var(--markdown-code-radius);
}

.edp-end-empty {
  color: var(--panel-muted);
  font-size: 13px;
  padding: 8px 0;
}
</style>
