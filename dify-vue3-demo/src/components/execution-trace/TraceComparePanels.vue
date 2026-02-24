<template>
  <div class="compare-panels-embed">
    <div class="compare-toolbar">
      <span class="compare-hint">双栏对比，差异已高亮</span>
      <el-button v-if="showExportButton" size="small" type="primary" plain @click="$emit('exportReport')">
        导出实验报告
      </el-button>
    </div>
    <div class="compare-columns">
      <div
        v-for="(trace, colIndex) in traces"
        :key="trace.id"
        class="compare-column"
        ref="colRefs"
      >
        <div class="compare-column-header">
          <span class="compare-run-id">#{{ runIdShort(trace) }}</span>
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
import type { ExecutionTrace } from '@/api/types'
import { getOutputText, getOutputTextWithoutThink, extractThinkBlock } from '@/utils/traceOutput'
import { renderMarkdown } from '@/utils/markdown'
import { compareTraceFields } from '@/utils/textDiff'

const props = withDefaults(
  defineProps<{
    traces: [ExecutionTrace, ExecutionTrace]
    /** 可选：不传则用 trace.runId/executionId/id 取前 8 位 */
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

function normalizeStatus(s: string): 'success' | 'failed' | 'running' | null {
  const u = (s || '').toUpperCase()
  if (u === 'SUCCESS' || u === 'SUCCEEDED' || u === 'COMPLETED') return 'success'
  if (u === 'FAILED' || u === 'ERROR' || u === 'STOPPED') return 'failed'
  if (u === 'RUNNING' || u === 'PROCESSING') return 'running'
  return null
}

const defaultGetStatusType = (s: string): string => {
  const k = normalizeStatus(s)
  if (k === 'success') return 'success'
  if (k === 'failed') return 'danger'
  if (k === 'running') return 'primary'
  return 'info'
}

const defaultStatusLabel = (s: string): string => {
  const k = normalizeStatus(s)
  if (k === 'success') return '成功'
  if (k === 'failed') return '失败'
  if (k === 'running') return '运行中'
  return s || '—'
}

const runIdShort = props.runIdShort ?? defaultRunIdShort
const getStatusType = props.getStatusType ?? defaultGetStatusType
const statusLabel = props.statusLabel ?? defaultStatusLabel

const INPUT_DIFF_KEYS = ['system_prompt', 'query', 'context', 'input', 'question']

const inputDiffRows = computed(() => {
  const [a, b] = props.traces
  return compareTraceFields(a, b, INPUT_DIFF_KEYS)
})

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
  --cp-bg: #fafbfc;
  --cp-surface: #ffffff;
  --cp-border: rgba(0, 0, 0, 0.08);
  --cp-border-strong: rgba(0, 0, 0, 0.12);
  --cp-muted: #64748b;
  --cp-text: #1e293b;
  --cp-accent: #0d9488;
  --cp-accent-soft: rgba(13, 148, 136, 0.12);
  --cp-diff-bg: #fef9c3;
  --cp-diff-border: #eab308;
  --cp-think-bg: rgba(13, 148, 136, 0.08);
  --cp-think-border: rgba(13, 148, 136, 0.2);
  --cp-radius: 10px;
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

.compare-run-id {
  font-family: 'JetBrains Mono', 'SF Mono', ui-monospace, monospace;
  font-size: 13px;
  font-weight: 600;
  color: var(--cp-text);
  letter-spacing: 0.02em;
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
  background: rgba(34, 197, 94, 0.14);
  color: #15803d;
}

.compare-status--danger {
  background: rgba(239, 68, 68, 0.12);
  color: #b91c1c;
}

.compare-status--primary {
  background: rgba(13, 148, 136, 0.14);
  color: #0f766e;
}

.compare-status--info {
  background: rgba(100, 116, 139, 0.14);
  color: var(--cp-muted);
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
  font-size: 11px;
  font-weight: 600;
  color: var(--cp-muted);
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
