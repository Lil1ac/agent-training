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
        <el-button type="primary" link size="small" @click="$emit('fillInputsFromTrace', trace)">以此重试</el-button>
        <!-- 成功时展示满意/不满意；失败/停止时隐藏 -->
        <template v-if="isSuccess && trace.id">
          <el-button type="primary" link size="small" :disabled="feedbackLoading" @click="$emit('setFeedback', trace.id, 'satisfied')">满意</el-button>
          <el-button type="primary" link size="small" :disabled="feedbackLoading" @click="$emit('setFeedback', trace.id, 'unsatisfied')">不满意</el-button>
        </template>
      </div>
    </div>
    <!-- 失败/停止：直接展示失败原因；成功且已选不满意：展示「为什么不满意」 -->
    <div v-if="showBadCaseRow" class="eaw-bad-case-row">
      <span class="eaw-bad-case-label">{{ badCaseRowLabel }}</span>
      <el-select
        :model-value="trace.badCaseTag ?? ''"
        :placeholder="badCaseRowPlaceholder"
        size="small"
        clearable
        class="eaw-bad-case-select"
        @update:model-value="(v: string | null) => $emit('setBadCaseTag', trace.id, v || null)"
      >
        <el-option label="逻辑幻觉" value="logic_hallucination" />
        <el-option label="检索失败" value="retrieval_fail" />
        <el-option label="格式错误" value="format_error" />
        <el-option label="超时" value="timeout" />
        <el-option label="其他" value="other" />
      </el-select>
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
        <h4 class="eaw-waterfall-title">
          <span class="eaw-think-icon" title="模型推理">🧠</span>
          思考链
        </h4>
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
import { getSummaryFromParsedLogs } from '@/utils/executionTraceParse'
import type { ExecutionTrace } from '@/api/types'

const props = defineProps<{
  trace: ExecutionTrace
  /** 任务名称，用于展示 */
  taskName?: string
  feedbackLoading?: boolean
}>()

defineEmits<{
  (e: 'fillInputsFromTrace', trace: ExecutionTrace): void
  (e: 'setFeedback', traceId: string, feedback: 'satisfied' | 'unsatisfied'): void
  (e: 'setBadCaseTag', traceId: string, badCaseTag: string | null): void
}>()

const isSuccess = computed(() => (props.trace?.status || '').toUpperCase() === 'SUCCEEDED')

const showBadCaseRow = computed(() => {
  const s = (props.trace?.status || '').toUpperCase()
  if (s === 'FAILED' || s === 'STOPPED') return true
  if (s === 'SUCCEEDED' && props.trace?.feedback === 'unsatisfied') return true
  return false
})

const badCaseRowLabel = computed(() => (isSuccess.value ? '为什么不满意' : '失败原因'))
const badCaseRowPlaceholder = computed(() => (isSuccess.value ? '选择原因（可选）' : '选择失败原因（可选）'))

const systemPromptFromTrace = computed(() => {
  const t = props.trace
  if (!t?.inputs || typeof t.inputs !== 'object') return ''
  const sp = (t.inputs as Record<string, unknown>).system_prompt
  if (typeof sp === 'string') return sp
  const raw = t.parsedLogs
  if (raw) {
    try {
      const obj = typeof raw === 'string' ? JSON.parse(raw) : raw
      const steps = obj?.steps
      if (Array.isArray(steps)) {
        for (const s of steps) {
          if (s?.inputs?.system_prompt) return s.inputs.system_prompt
        }
      }
    } catch {
      /* ignore */
    }
  }
  return ''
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
.trace-detail-fallback {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.eaw-detail-board-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--panel-border);
  margin-bottom: 12px;
}

.eaw-bad-case-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 0;
  margin-bottom: 12px;
  border-bottom: 1px solid var(--panel-border);
}
.eaw-bad-case-label { font-size: 12px; color: var(--panel-muted); }
.eaw-bad-case-select { min-width: 140px; }

.eaw-detail-stats {
  display: flex;
  align-items: center;
  gap: 16px;
  font-size: 13px;
  color: var(--panel-text);
}

.eaw-detail-stat {
  font-variant-numeric: tabular-nums;
}

.eaw-task-name {
  font-weight: 500;
  max-width: 180px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.eaw-detail-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.eaw-waterfall {
  flex: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.eaw-waterfall-block {
  padding: 12px 14px;
  background: var(--panel-hover);
  border: 1px solid var(--panel-border);
  border-radius: var(--panel-radius-sm);
}

.eaw-waterfall-title {
  margin: 0 0 10px;
  font-size: var(--section-title-font-size);
  font-weight: 600;
  color: var(--section-title-color);
  text-transform: uppercase;
  letter-spacing: 0.03em;
}

.eaw-waterfall-think .eaw-detail-think {
  max-height: 200px;
  overflow-y: auto;
  padding: 12px 14px;
  background: var(--think-bg);
  border-radius: 6px;
  border-left: 4px solid var(--think-border);
}

.eaw-detail-var {
  margin-bottom: 8px;
  font-size: 12px;
}

.eaw-detail-var-key {
  display: block;
  font-weight: 600;
  color: var(--panel-muted);
  margin-bottom: 4px;
}

.eaw-detail-var-val {
  word-break: break-word;
  white-space: pre-wrap;
  color: var(--panel-text);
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

.eaw-dot--failed,
.eaw-dot--stopped {
  background: #ef4444;
}

.eaw-dot--running {
  background: var(--status-running-color);
}
</style>
