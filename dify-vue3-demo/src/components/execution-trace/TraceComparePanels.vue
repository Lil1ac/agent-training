<template>
  <div class="compare-panels-embed">
    <div class="compare-toolbar">
      <span class="compare-hint">双栏对比，差异已高亮</span>
      <el-button v-if="showExportButton" size="small" type="primary" plain @click="$emit('exportReport')">
        导出实验报告
      </el-button>
    </div>
    <!-- 执行链路（节点级）对比：当两条 trace 均有 node_finished 步骤时展示 -->
    <div v-if="nodeCompareRows.length > 0" class="compare-node-section">
      <h4 class="compare-section-title">执行链路对比（按节点）</h4>
      <div class="compare-node-rows">
        <div
          v-for="(row, idx) in nodeCompareRows"
          :key="idx"
          class="compare-node-row"
        >
          <div class="compare-node-index">#{{ idx + 1 }}</div>
          <div class="compare-node-cell compare-node-cell--left">
            <div class="compare-node-cell-head">
              <span class="compare-node-type">{{ nodeStepLabel(row.left) }}</span>
              <span class="compare-node-title">{{ row.left?.title || row.left?.node_type || '—' }}</span>
            </div>
            <div v-if="row.left" class="compare-node-cell-body">
              <div v-if="nodeStepInputPreview(row.left)" class="compare-node-preview">{{ nodeStepInputPreview(row.left) }}</div>
              <div v-if="row.left.elapsed_time != null" class="compare-node-meta">{{ formatDurationSeconds(row.left.elapsed_time) }}</div>
            </div>
            <div v-else class="compare-node-empty">—</div>
          </div>
          <div class="compare-node-cell compare-node-cell--right">
            <div class="compare-node-cell-head">
              <span class="compare-node-type">{{ nodeStepLabel(row.right) }}</span>
              <span class="compare-node-title">{{ row.right?.title || row.right?.node_type || '—' }}</span>
            </div>
            <div v-if="row.right" class="compare-node-cell-body">
              <div v-if="nodeStepInputPreview(row.right)" class="compare-node-preview">{{ nodeStepInputPreview(row.right) }}</div>
              <div v-if="row.right.elapsed_time != null" class="compare-node-meta">{{ formatDurationSeconds(row.right.elapsed_time) }}</div>
            </div>
            <div v-else class="compare-node-empty">—</div>
          </div>
        </div>
      </div>
    </div>
    <!-- Token / 耗时并排对比，差异高亮 -->
    <div class="compare-metrics-row">
      <div
        v-for="trace in traces"
        :key="'metrics-' + trace.id"
        class="compare-metrics-cell"
        :class="{ 'compare-metrics-cell--diff': metricDiffs.tokenDiff || metricDiffs.durationDiff }"
      >
        <span class="compare-metrics-label">Token</span>
        <span class="compare-metrics-value">{{ traceToken(trace) }}</span>
        <span class="compare-metrics-label">耗时</span>
        <span class="compare-metrics-value">{{ traceDuration(trace) }}</span>
      </div>
    </div>
    <div class="compare-columns">
      <div
        v-for="(trace, colIndex) in traces"
        :key="trace.id"
        class="compare-column"
        ref="colRefs"
      >
        <div class="compare-column-header">
          <span class="compare-run-id">{{ getTaskDisplayLabel(trace) }}</span>
          <span class="compare-status" :class="'compare-status--' + (getStatusType(trace.status) || 'info')">
            {{ statusLabel(trace.status) }}
          </span>
        </div>
        <div
          class="compare-column-body"
          :ref="(el) => setColBodyRef(el as HTMLElement | null, colIndex)"
          @scroll="onScroll(colIndex)"
        >
          <!-- 多字段输入 diff（与实验分析一致，使用 textDiff） -->
          <template v-for="row in inputDiffRows" :key="row.key">
            <div class="compare-block">
              <h4 class="compare-block-title">{{ fieldLabel(row.key) }}</h4>
              <div
                class="compare-diff-text compare-diff-cell"
                v-html="colIndex === 0 ? row.leftHtml : row.rightHtml"
              />
            </div>
          </template>
          <div v-if="thinkHtmls[colIndex]" class="compare-block">
            <h4 class="compare-block-title">思考链</h4>
            <div class="compare-content compare-think markdown-body" v-html="thinkHtmls[colIndex]" />
          </div>
          <div class="compare-block">
            <h4 class="compare-block-title">输出</h4>
            <div class="compare-content markdown-body" v-html="outputHtmls[colIndex]" />
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch, nextTick } from 'vue'
import type { ExecutionTrace, ParsedStep } from '@/api/types'
import { getOutputText, getOutputTextWithoutThink, extractThinkBlock } from '@/utils/traceOutput'
import { renderMarkdown } from '@/utils/markdown'
import { compareTraceFields } from '@/utils/textDiff'
import { getStatusTagType, traceStatusLabel, formatDurationSeconds } from '@/utils/executionTraceFormat'
import { parseNodeSteps, getSummaryFromParsedLogs } from '@/utils/executionTraceParse'

const props = withDefaults(
  defineProps<{
    traces: [ExecutionTrace, ExecutionTrace]
    /** 可选：用于展示任务名替代 Run ID；不传则用 runIdShort */
    getTaskDisplayName?: (t: ExecutionTrace) => string
    /** 可选：不传则用 trace.runId/executionId/id 取前 8 位（当 getTaskDisplayName 未传时） */
    runIdShort?: (t: ExecutionTrace) => string
    /** 可选：不传则返回 success|danger|primary|info */
    getStatusType?: (s: string) => string
    /** 可选：不传则返回 成功/失败/运行中/- */
    statusLabel?: (s: string) => string
    showExportButton?: boolean
  }>(),
  {
    showExportButton: true
  }
)

defineEmits<{
  (e: 'exportReport'): void
}>()

const defaultRunIdShort = (t: ExecutionTrace) => {
  const id = t.runId ?? (t as unknown as { executionId?: string }).executionId ?? t.id ?? ''
  return String(id).slice(0, 8) || 'N/A'
}

const runIdShort = props.runIdShort ?? defaultRunIdShort

/** 表头展示：优先任务名，否则短 ID */
function getTaskDisplayLabel(trace: ExecutionTrace): string {
  if (props.getTaskDisplayName) return props.getTaskDisplayName(trace)
  return '#' + runIdShort(trace)
}
const getStatusType = props.getStatusType ?? getStatusTagType
const statusLabel = props.statusLabel ?? traceStatusLabel

const INPUT_DIFF_KEYS = ['system_prompt', 'query', 'context', 'input', 'question']

const inputDiffRows = computed(() => {
  const [a, b] = props.traces
  return compareTraceFields(a, b, INPUT_DIFF_KEYS)
})

function traceToken(t: ExecutionTrace): string {
  const summary = getSummaryFromParsedLogs(t.parsedLogs)
  const n = summary?.total_tokens
  return n != null ? String(n) : '—'
}

function traceDuration(t: ExecutionTrace): string {
  if (t.durationMs != null && t.durationMs > 0) return formatDurationSeconds(t.durationMs / 1000)
  return '—'
}

const metricDiffs = computed(() => {
  const [a, b] = props.traces
  const tokenA = getSummaryFromParsedLogs(a?.parsedLogs)?.total_tokens as number | undefined
  const tokenB = getSummaryFromParsedLogs(b?.parsedLogs)?.total_tokens as number | undefined
  const tokenDiff = tokenA != null && tokenB != null && tokenA !== tokenB
  const durationDiff = (a?.durationMs ?? 0) !== (b?.durationMs ?? 0) && (a?.durationMs != null || b?.durationMs != null)
  return { tokenDiff, durationDiff }
})

const nodeCompareRows = computed(() => {
  const [a, b] = props.traces
  const leftSteps = parseNodeSteps(a)
  const rightSteps = parseNodeSteps(b)
  if (leftSteps.length === 0 && rightSteps.length === 0) return []
  const maxLen = Math.max(leftSteps.length, rightSteps.length)
  const rows: { left: ParsedStep | null; right: ParsedStep | null }[] = []
  for (let i = 0; i < maxLen; i++) {
    rows.push({
      left: leftSteps[i] ?? null,
      right: rightSteps[i] ?? null
    })
  }
  return rows
})

function nodeStepLabel(step: ParsedStep | null): string {
  if (!step) return '—'
  const t = (step.node_type || '').toLowerCase()
  const title = (step.title || '').toLowerCase()
  if (t.includes('knowledge') || t.includes('retrieval') || title.includes('知识') || title.includes('检索')) return 'RAG'
  if (t.includes('llm') || t.includes('agent') || title.includes('llm') || title.includes('大模型')) return 'LLM'
  if (t === 'start') return '开始'
  if (t === 'end') return '结束'
  return step.node_type || '节点'
}

function nodeStepInputPreview(step: ParsedStep): string {
  if (!step?.inputs) return ''
  const inp = step.inputs
  const q = inp.query ?? inp.query_text ?? inp.input ?? inp.message
  if (typeof q === 'string') return q.length > 80 ? q.slice(0, 80) + '…' : q
  try {
    const s = JSON.stringify(inp)
    return s.length > 80 ? s.slice(0, 80) + '…' : s
  } catch {
    return ''
  }
}

function fieldLabel(key: string): string {
  const labels: Record<string, string> = {
    system_prompt: 'System Prompt',
    query: '查询',
    context: '上下文',
    input: '输入',
    question: '问题'
  }
  return labels[key] || key
}

const thinkHtmls = computed(() =>
  props.traces.map((t) => {
    const text = extractThinkBlock(getOutputText(t))
    return text ? renderMarkdown(text) : ''
  })
)

const outputHtmls = computed(() =>
  props.traces.map((t) => renderMarkdown(getOutputTextWithoutThink(t) || '(无)'))
)

const colBodyRefs = ref<(HTMLElement | null)[]>([null, null])
let scrollLock = false

function setColBodyRef(el: HTMLElement | null, index: number) {
  colBodyRefs.value[index] = el
}

function onScroll(colIndex: number) {
  if (scrollLock) return
  const otherIndex = colIndex === 0 ? 1 : 0
  const el = colBodyRefs.value[colIndex]
  const other = colBodyRefs.value[otherIndex]
  if (!el || !other) return
  scrollLock = true
  const ratio = el.scrollTop / Math.max(el.scrollHeight - el.clientHeight, 1)
  other.scrollTop = ratio * Math.max(other.scrollHeight - other.clientHeight, 0)
  nextTick(() => {
    scrollLock = false
  })
}

watch(
  () => props.traces,
  () => {
    nextTick(() => {
      colBodyRefs.value.forEach((el) => {
        if (el) el.scrollTop = 0
      })
    })
  },
  { deep: true }
)
</script>

<style scoped>
.compare-panels-embed {
  --cp-bg: var(--panel-bg);
  --cp-surface: var(--panel-surface);
  --cp-border: var(--panel-border);
  --cp-border-strong: rgba(0, 0, 0, 0.12);
  --cp-muted: var(--panel-muted);
  --cp-text: var(--panel-text);
  --cp-accent: var(--think-icon-color);
  --cp-accent-soft: var(--think-bg);
  --cp-diff-bg: #fef9c3;
  --cp-diff-border: #eab308;
  --cp-think-bg: var(--think-bg);
  --cp-think-border: var(--think-border);
  --cp-radius: var(--panel-radius);
  --cp-radius-sm: 6px;
  --cp-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
  --cp-shadow-card: 0 2px 8px rgba(0, 0, 0, 0.06);
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

.compare-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 10px 0 12px;
  margin-bottom: 12px;
  border-bottom: 1px solid var(--cp-border);
}

.compare-hint {
  font-size: 12px;
  color: var(--cp-muted);
  letter-spacing: 0.02em;
}

.compare-node-section {
  margin-bottom: 20px;
  padding: 14px;
  background: var(--cp-bg);
  border: 1px solid var(--cp-border);
  border-radius: var(--cp-radius);
}

.compare-section-title {
  margin: 0 0 12px;
  font-size: var(--section-title-font-size);
  font-weight: 600;
  color: var(--section-title-color);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.compare-node-rows {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.compare-node-row {
  display: grid;
  grid-template-columns: 36px 1fr 1fr;
  gap: 12px;
  align-items: start;
  padding: 10px 12px;
  background: var(--cp-surface);
  border: 1px solid var(--cp-border);
  border-radius: var(--cp-radius-sm);
}

.compare-node-index {
  font-size: 11px;
  font-weight: 600;
  color: var(--cp-muted);
  padding-top: 2px;
}

.compare-node-cell {
  min-width: 0;
  font-size: 12px;
}

.compare-node-cell-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 4px;
}

.compare-node-type {
  font-size: 10px;
  font-weight: 600;
  text-transform: uppercase;
  color: var(--cp-muted);
  padding: 2px 6px;
  background: var(--cp-bg);
  border-radius: 4px;
}

.compare-node-title {
  font-weight: 500;
  color: var(--cp-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.compare-node-cell-body {
  padding-left: 0;
}

.compare-node-preview {
  color: var(--cp-text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}

.compare-node-meta {
  font-size: 11px;
  color: var(--cp-muted);
  margin-top: 4px;
}

.compare-node-empty {
  color: var(--cp-muted);
  font-size: 12px;
}

.compare-columns {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
  flex: 1;
  min-height: 0;
}

.compare-column {
  display: flex;
  flex-direction: column;
  min-height: 0;
  background: var(--cp-surface);
  border: 1px solid var(--cp-border);
  border-radius: var(--cp-radius);
  overflow: hidden;
  box-shadow: var(--cp-shadow-card);
}

.compare-column-header {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  background: var(--cp-bg);
  border-bottom: 1px solid var(--cp-border);
  flex-shrink: 0;
}

.compare-metrics-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
  padding: 10px 14px;
  background: var(--cp-bg);
  border-bottom: 1px solid var(--cp-border);
  flex-shrink: 0;
}

.compare-metrics-cell {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 12px;
  color: var(--cp-text);
}

.compare-metrics-cell--diff {
  background: var(--cp-diff-bg);
  padding: 6px 10px;
  border-radius: var(--cp-radius-sm);
  border: 1px solid var(--cp-diff-border);
}

.compare-metrics-label {
  color: var(--cp-muted);
  margin-right: 2px;
}

.compare-metrics-value {
  font-family: 'JetBrains Mono', ui-monospace, monospace;
  font-weight: 600;
  margin-right: 12px;
}

.compare-run-id {
  font-size: 13px;
  font-weight: 600;
  color: var(--cp-text);
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.compare-status {
  font-size: 11px;
  font-weight: 600;
  text-transform: uppercase;
  letter-spacing: 0.06em;
  padding: 2px 8px;
  border-radius: 999px;
}

.compare-status--success {
  background: var(--status-success-bg);
  color: var(--status-success-color);
}

.compare-status--danger {
  background: var(--status-fail-bg);
  color: var(--status-fail-color);
}

.compare-status--primary {
  background: var(--think-bg);
  color: var(--think-title-color);
}

.compare-status--info {
  background: var(--status-default-bg);
  color: var(--status-default-color);
}

.compare-column-body {
  flex: 1;
  overflow-y: auto;
  padding: 14px;
}

.compare-block {
  margin-bottom: 18px;
}

.compare-block:last-child {
  margin-bottom: 0;
}

.compare-block-title {
  margin: 0 0 8px;
  font-size: var(--section-title-font-size);
  font-weight: 600;
  color: var(--section-title-color);
  text-transform: uppercase;
  letter-spacing: 0.06em;
}

.compare-diff-cell,
.compare-content {
  font-size: 13px;
  line-height: 1.55;
  word-break: break-word;
  white-space: pre-wrap;
  background: var(--cp-bg);
  padding: 12px 14px;
  border-radius: var(--cp-radius-sm);
  border: 1px solid var(--cp-border);
}

.compare-content.compare-think {
  background: var(--cp-think-bg);
  border-color: var(--cp-think-border);
}

/* 与 textDiff 输出的 class 一致 */
:deep(.eaw-diff-highlight) {
  background: var(--cp-diff-bg);
  color: #854d0e;
  padding: 1px 3px;
  border-radius: 3px;
  border-bottom: 1px solid var(--cp-diff-border);
}
</style>
