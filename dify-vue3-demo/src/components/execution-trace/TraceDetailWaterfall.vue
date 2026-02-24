<template>
  <div v-if="trace" class="trace-waterfall">
    <!-- Input -->
    <section class="waterfall-section">
      <div class="section-title">Input（输入）</div>
      <div class="section-content input-structured">
        <div class="input-row">
          <span class="input-label">Variables</span>
          <div class="input-vars">
            <div v-for="(val, key) in (trace.inputs || {})" :key="String(key)" class="var-row">
              <span class="var-key">{{ key }}</span>
              <span class="var-value">{{ formatJsonSafe(val) }}</span>
            </div>
            <div v-if="!trace.inputs || !Object.keys(trace.inputs).length" class="var-empty">(无)</div>
          </div>
        </div>
        <div class="input-row">
          <span class="input-label">User Message</span>
          <div class="input-body">{{ inputPreviewFull(trace) || '(无)' }}</div>
        </div>
        <div class="input-row">
          <span class="input-label">System Prompt</span>
          <div class="input-body">{{ systemPromptFromTrace(trace) }}</div>
        </div>
      </div>
    </section>

    <!-- Thought -->
    <section v-if="thinkingText" class="waterfall-section">
      <div class="section-title thought-title">
        <el-icon class="thought-icon"><Reading /></el-icon>
        Thought（思考）
      </div>
      <el-collapse>
        <el-collapse-item name="think">
          <div class="section-content thought-content markdown-body" v-html="thinkingHtml"></div>
        </el-collapse-item>
      </el-collapse>
    </section>

    <!-- Action (节点/工具步骤) -->
    <section v-if="stepsForAction.length" class="waterfall-section">
      <div class="section-title">Action（工具/节点调用）</div>
      <div class="section-content action-steps">
        <div
          v-for="(step, idx) in stepsForAction"
          :key="idx"
          class="action-step"
          :class="stepEventClass(step)"
        >
          <div class="action-step-header">
            <span class="action-event-badge">{{ stepEventLabel(step) }}</span>
            <span v-if="step.title" class="action-title">{{ step.title }}</span>
            <el-tag v-if="step.status" :type="getStatusType(step.status)" size="small">{{ statusLabel(step.status) }}</el-tag>
            <span v-if="step.elapsed_time != null" class="action-duration">{{ formatStepDuration(step.elapsed_time) }}</span>
          </div>
          <div v-if="step.inputs && Object.keys(step.inputs).length" class="action-arg">
            <span class="action-arg-label">Argument</span>
            <pre class="action-pre">{{ formatJsonSafe(step.inputs) }}</pre>
          </div>
          <div v-if="step.outputs && Object.keys(step.outputs).length" class="action-obs">
            <span class="action-arg-label">Observation</span>
            <pre class="action-pre">{{ formatJsonSafe(step.outputs) }}</pre>
          </div>
        </div>
      </div>
    </section>

    <!-- Output -->
    <section class="waterfall-section">
      <div class="section-title">Output（输出）</div>
      <div class="section-content output-content markdown-body output-large" v-html="outputHtml"></div>
    </section>

    <!-- Error (if failed) -->
    <section v-if="detailErrorText(trace)" class="waterfall-section error-section">
      <div class="section-title">错误信息</div>
      <div class="section-content error-content">{{ detailErrorText(trace) }}</div>
    </section>

    <!-- Feedback & actions -->
    <div class="waterfall-feedback">
      <span class="feedback-label">结果评价</span>
      <el-button-group>
        <el-button :type="trace.feedback === 'satisfied' ? 'primary' : 'default'" size="small" :loading="feedbackLoading" @click="$emit('setFeedback', 'satisfied')">满意</el-button>
        <el-button :type="trace.feedback === 'unsatisfied' ? 'danger' : 'default'" size="small" :loading="feedbackLoading" @click="$emit('setFeedback', 'unsatisfied')">不满意</el-button>
      </el-button-group>
    </div>
    <div class="waterfall-footer">
      <el-button size="small" @click="$emit('copyRunId')">复制 Run ID</el-button>
      <el-button size="small" @click="$emit('reRunTrace')">以此重试</el-button>
      <el-button type="primary" size="small" @click="$emit('goToTraining')">去该任务实训</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { Reading } from '@element-plus/icons-vue'
import type { ExecutionTrace } from '@/api/types'
import { getOutputText, getOutputTextWithoutThink, extractThinkBlock } from '@/utils/traceOutput'
import { renderMarkdown } from '@/utils/markdown'

const props = defineProps<{
  trace: ExecutionTrace | null
  taskName: string
  feedbackLoading?: boolean
}>()

defineEmits<{
  (e: 'setFeedback', v: 'satisfied' | 'unsatisfied'): void
  (e: 'copyRunId'): void
  (e: 'reRunTrace'): void
  (e: 'goToTraining'): void
}>()

function inputPreviewFull(trace: ExecutionTrace): string {
  const inp = trace.inputs
  if (!inp || typeof inp !== 'object') return ''
  const q = (inp as Record<string, unknown>).query
  if (typeof q === 'string') return (q as string).trim()
  for (const v of Object.values(inp as object)) {
    if (typeof v === 'string') return (v as string).trim()
  }
  return ''
}

function formatJsonSafe(data: unknown): string {
  if (data == null) return 'None'
  try {
    const obj = typeof data === 'string' ? JSON.parse(data) : data
    return JSON.stringify(obj, null, 2)
  } catch {
    return typeof data === 'string' ? data : String(data)
  }
}

function systemPromptFromTrace(t: ExecutionTrace): string {
  const inp = t.inputs
  if (inp && typeof inp === 'object' && typeof (inp as Record<string, unknown>).system_prompt === 'string') {
    return (inp as Record<string, string>).system_prompt
  }
  const raw = t.parsedLogs
  if (raw) {
    try {
      const obj = typeof raw === 'string' ? JSON.parse(raw) : raw
      const steps = (obj as { steps?: Array<{ inputs?: { system_prompt?: string } }> })?.steps
      if (Array.isArray(steps)) {
        for (const s of steps) {
          if (s?.inputs?.system_prompt) return s.inputs.system_prompt
        }
      }
    } catch {
      /* ignore */
    }
  }
  return '未记录'
}

function detailErrorText(trace: ExecutionTrace): string {
  const raw = trace.parsedLogs
  if (raw) {
    try {
      const obj = typeof raw === 'string' ? JSON.parse(raw) : raw
      const err = (obj as { summary?: { workflow_error?: string } })?.summary?.workflow_error
      if (typeof err === 'string') return err
    } catch {
      /* ignore */
    }
  }
  return (trace.outputs as { error?: string } | undefined)?.error ?? ''
}

function normalizeStatus(status: string): 'success' | 'failed' | 'running' | null {
  const s = status?.toUpperCase()
  if (s === 'SUCCESS' || s === 'SUCCEEDED' || s === 'COMPLETED') return 'success'
  if (s === 'FAILED' || s === 'ERROR') return 'failed'
  if (s === 'RUNNING' || s === 'PROCESSING') return 'running'
  return null
}

function getStatusType(status: string): 'success' | 'danger' | 'primary' | 'info' {
  const kind = normalizeStatus(status)
  if (kind === 'success') return 'success'
  if (kind === 'failed') return 'danger'
  if (kind === 'running') return 'primary'
  return 'info'
}

function statusLabel(status: string): string {
  const kind = normalizeStatus(status)
  if (kind === 'success') return '成功'
  if (kind === 'failed') return '失败'
  if (kind === 'running') return '运行中'
  return status || '-'
}

function stepEventLabel(step: Record<string, unknown>): string {
  const e = step.event
  if (e === 'node_started') return '节点开始'
  if (e === 'node_finished') return '节点结束'
  if (e === 'workflow_finished') return '工作流结束'
  if (e === 'error') return '错误'
  return (e as string) || '-'
}

function stepEventClass(step: Record<string, unknown>): string {
  const e = step.event
  if (e === 'error') return 'event-error'
  if (e === 'node_finished' && step.status) {
    const k = normalizeStatus(step.status as string)
    if (k === 'failed') return 'event-failed'
    if (k === 'success') return 'event-success'
  }
  if (e === 'workflow_finished') return 'event-workflow'
  return ''
}

function formatStepDuration(seconds: number): string {
  if (seconds == null) return ''
  if (seconds < 1) return `${(seconds * 1000).toFixed(0)} ms`
  return `${seconds.toFixed(2)} s`
}

const thinkingText = computed(() => (props.trace ? extractThinkBlock(getOutputText(props.trace)) : ''))

const thinkingHtml = computed(() => renderMarkdown(thinkingText.value || '(无)'))

const outputHtml = computed(() => {
  if (!props.trace) return ''
  const text = getOutputTextWithoutThink(props.trace) || '(无)'
  return renderMarkdown(text)
})

const parsedLogsWithSteps = computed(() => {
  const raw = props.trace?.parsedLogs
  if (!raw) return null
  try {
    const obj = typeof raw === 'string' ? JSON.parse(raw) : raw
    const steps = (obj as { steps?: unknown[] })?.steps
    if (Array.isArray(steps) && steps.length > 0) return { steps, summary: (obj as { summary?: unknown }).summary }
  } catch {
    /* ignore */
  }
  return null
})

const stepsForAction = computed(() => {
  const p = parsedLogsWithSteps.value
  if (!p || !Array.isArray(p.steps)) return []
  return p.steps.filter((s: Record<string, unknown>) => s.event === 'node_finished' || s.event === 'node_started')
})
</script>

<style scoped>
.trace-waterfall {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding: 0 4px;
}

.waterfall-section {
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  overflow: hidden;
}

.section-title {
  font-size: 12px;
  font-weight: 600;
  color: #64748b;
  padding: 8px 12px;
  background: #f8fafc;
  border-bottom: 1px solid #e2e8f0;
}

.section-title.thought-title {
  display: flex;
  align-items: center;
  gap: 6px;
}

.thought-icon {
  color: #3b82f6;
  font-size: 14px;
}

.section-content {
  padding: 12px;
  font-size: 13px;
  background: #fff;
}

.input-structured .input-row {
  margin-bottom: 12px;
}

.input-structured .input-row:last-child {
  margin-bottom: 0;
}

.input-label {
  display: block;
  font-size: 11px;
  font-weight: 600;
  color: #64748b;
  margin-bottom: 4px;
}

.input-vars .var-row,
.input-body,
.var-empty {
  word-break: break-word;
  white-space: pre-wrap;
}

.var-key {
  color: #475569;
  margin-right: 8px;
}

.thought-content {
  max-height: 280px;
  overflow-y: auto;
}

.action-steps {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.action-step {
  background: #f8fafc;
  border-radius: 6px;
  padding: 10px;
  border: 1px solid #e2e8f0;
}

.action-step-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}

.action-event-badge {
  font-size: 11px;
  font-weight: 600;
  color: #64748b;
  background: #e2e8f0;
  padding: 2px 6px;
  border-radius: 4px;
}

.action-title {
  font-weight: 500;
  color: #0f172a;
}

.action-duration {
  font-size: 12px;
  color: #64748b;
  font-family: ui-monospace, monospace;
  margin-left: auto;
}

.action-arg,
.action-obs {
  margin-top: 6px;
}

.action-arg-label {
  font-size: 11px;
  color: #64748b;
  margin-right: 6px;
}

.action-pre {
  margin: 4px 0 0;
  padding: 8px;
  background: #1e293b;
  color: #e2e8f0;
  border-radius: 4px;
  font-size: 12px;
  overflow-x: auto;
  max-height: 120px;
  overflow-y: auto;
}

.output-content.output-large {
  font-size: 15px;
  line-height: 1.6;
}

.output-large :deep(h1) { font-size: 1.25rem; }
.output-large :deep(h2) { font-size: 1.1rem; }
.output-large :deep(pre), .output-large :deep(code) { background: #f1f5f9; border-radius: 4px; }

.error-section .error-content {
  color: #dc2626;
  font-size: 13px;
}

.waterfall-feedback {
  padding-top: 12px;
  border-top: 1px solid #eef0f5;
}

.waterfall-feedback .feedback-label {
  display: block;
  font-size: 12px;
  color: #64748b;
  margin-bottom: 8px;
}

.waterfall-footer {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
</style>
