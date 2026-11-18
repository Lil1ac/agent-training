<template>
  <div class="trace-detail-fallback">
    <div class="eaw-detail-board-header">
      <div class="eaw-detail-stats">
        <span v-if="taskName" class="eaw-detail-stat eaw-task-name" :title="taskName">{{ taskName }}</span>
        <span class="eaw-detail-stat">Token: {{ detailTokenCount ?? '—' }}</span>
        <span class="eaw-detail-stat">成本: {{ detailCost ?? '—' }}</span>
        <span class="eaw-trace-dot eaw-dot--inline" :class="`eaw-dot--${(trace.status || '').toLowerCase()}`" :title="traceStatusLabel(trace.status)" />
      </div>
      <div class="eaw-detail-actions">
      </div>
    </div>
    <div class="eaw-waterfall">
      <section class="eaw-waterfall-block eaw-waterfall-input">
        <h4 class="eaw-waterfall-title">输入</h4>
        <div class="eaw-detail-inputs">
          <template v-for="(val, key) in (trace.inputs || {})" :key="String(key)">
            <div v-show="key !== 'system_prompt'" class="eaw-detail-var">
              <span class="eaw-detail-var-key">{{ key }}</span>
              <span class="eaw-detail-var-val">{{ formatJsonSafe(val) }}</span>
            </div>
          </template>
          <div v-if="systemPromptFromTrace" class="eaw-detail-var eaw-detail-var--block">
            <span class="eaw-detail-var-key">system_prompt</span>
            <span class="eaw-detail-var-val eaw-detail-var-block">{{ systemPromptFromTrace }}</span>
          </div>
          <div v-if="(!trace.inputs || Object.keys(trace.inputs).length === 0) && !systemPromptFromTrace" class="eaw-detail-empty">暂无输入</div>
        </div>
      </section>
      <section v-if="detailThinkHtml" class="eaw-waterfall-block eaw-waterfall-think">
        <h4 class="eaw-waterfall-title">思考链</h4>
        <div class="eaw-detail-think markdown-body" v-html="detailThinkHtml" />
      </section>
      <section class="eaw-waterfall-block eaw-waterfall-output">
        <h4 class="eaw-waterfall-title">输出</h4>
        <div class="eaw-detail-output markdown-body" v-html="detailOutputHtml" />
      </section>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { renderMarkdown } from '@/utils/markdown'
import { getOutputText, getOutputTextWithoutThink, extractThinkBlock } from '@/utils/traceOutput'
import { traceStatusLabel, formatJsonSafe } from '@/utils/executionTraceFormat'
import { getSummaryFromParsedLogs, getSystemPromptFromParsedLogs } from '@/utils/executionTraceParse'
import type { ExecutionTrace } from '@/api/types'

const props = defineProps<{
  trace: ExecutionTrace
  /** 任务名称，用于展示 */
  taskName?: string
}>()

const systemPromptFromTrace = computed(() => {
  const t = props.trace
  if (!t?.inputs || typeof t.inputs !== 'object') return ''
  const sp = (t.inputs as Record<string, unknown>).system_prompt
  if (typeof sp === 'string') return sp
  return getSystemPromptFromParsedLogs(t.parsedLogs)
})

const detailThinkHtml = computed(() => {
  const t = props.trace
  if (!t) return ''
  const text = extractThinkBlock(getOutputText(t))
  return text ? renderMarkdown(text) : ''
})

const detailOutputHtml = computed(() => {
  const t = props.trace
  if (!t) return ''
  const text = getOutputTextWithoutThink(t)
  return text ? renderMarkdown(text) : ''
})

const detailTokenCount = computed(() => {
  const summary = getSummaryFromParsedLogs(props.trace?.parsedLogs)
  if (!summary) return null
  const t = summary.total_tokens
  return t != null ? String(t) : null
})

const detailCost = computed(() => {
  const summary = getSummaryFromParsedLogs(props.trace?.parsedLogs)
  if (!summary) return null
  const c = summary.cost ?? (summary as Record<string, unknown>).cost
  return c != null ? String(c) : null
})
</script>

<style scoped>
/* 实训系统风格：与 ExecutionDetailPanel 一致 */
.trace-detail-fallback {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--panel-bg);
}

.eaw-detail-board-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  padding: 12px 16px;
  border-bottom: 1px solid var(--panel-border);
  background: var(--panel-surface);
  border-left: 3px solid var(--panel-accent);
}

.eaw-detail-stats {
  display: flex;
  align-items: center;
  gap: 14px;
  font-size: 13px;
  color: var(--panel-text);
}

.eaw-detail-stat {
  font-variant-numeric: tabular-nums;
}

.eaw-task-name {
  font-weight: 500;
  max-width: 200px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.eaw-detail-actions {
  display: flex;
  align-items: center;
  gap: 6px;
}

.eaw-waterfall {
  flex: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 14px 16px;
}

.eaw-waterfall-block {
  padding: 14px 16px;
  background: var(--panel-surface);
  border: 1px solid var(--panel-border);
  border-radius: var(--panel-radius-sm);
  border-left: 3px solid var(--panel-accent);
}

.eaw-waterfall-title {
  margin: 0 0 10px;
  font-size: 12px;
  font-weight: 600;
  color: var(--panel-text);
  letter-spacing: 0.03em;
}

.eaw-waterfall-think .eaw-detail-think {
  max-height: 200px;
  overflow-y: auto;
  padding: 12px 14px;
  background: var(--think-bg);
  border-radius: var(--panel-radius-sm);
  border-left: 3px solid var(--think-border);
}

.eaw-detail-var {
  margin-bottom: 10px;
  font-size: 12px;
}

.eaw-detail-var:last-child {
  margin-bottom: 0;
}

.eaw-detail-var-key {
  display: block;
  font-weight: 600;
  color: var(--panel-muted);
  margin-bottom: 4px;
  font-size: 11px;
  letter-spacing: 0.02em;
}

.eaw-detail-var-val {
  word-break: break-word;
  white-space: pre-wrap;
  color: var(--panel-text);
  line-height: 1.5;
}

.eaw-detail-var--block .eaw-detail-var-val {
  display: block;
  max-height: 120px;
  overflow-y: auto;
}

.eaw-detail-empty {
  color: var(--panel-muted);
  font-size: 12px;
}

.eaw-trace-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.eaw-trace-dot.eaw-dot--inline {
  margin-left: 4px;
}

.eaw-dot--succeeded {
  background: var(--status-success-color);
}

.eaw-dot--failed {
  background: var(--status-fail-color);
}

.eaw-dot--stopped {
  background: var(--status-default-color);
}

.eaw-dot--running {
  background: var(--status-running-color);
}
</style>
