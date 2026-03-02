<template>
  <div class="execution-detail-panel">
    <!-- 执行状态页头 -->
    <div class="edp-header">
      <div class="edp-stats">
        <span class="edp-stat">
          <span class="edp-stat-label">执行 ID</span>
          <span class="edp-stat-value code-font">{{ runIdShort }}</span>
        </span>
        <span class="edp-stat">
          <span class="edp-stat-label">耗时</span>
          <span class="edp-stat-value">{{ durationText }}</span>
        </span>
        <span class="edp-stat">
          <span class="edp-stat-label">Token</span>
          <span class="edp-stat-value">{{ totalTokens ?? '—' }}</span>
        </span>
        <span class="edp-stat">
          <span class="edp-stat-label">状态</span>
          <el-tag :type="statusTagType" size="small" class="edp-status-tag">{{ statusLabel }}</el-tag>
        </span>
      </div>
      <div class="edp-actions">
        <el-button type="primary" link size="small" @click="$emit('fillInputsFromTrace', trace)">以此重试</el-button>
        <el-button v-if="trace.id" type="primary" link size="small" :disabled="feedbackLoading" @click="$emit('setFeedback', trace.id, 'satisfied')">满意</el-button>
        <el-button v-if="trace.id" type="primary" link size="small" :disabled="feedbackLoading" @click="$emit('setFeedback', trace.id, 'unsatisfied')">不满意</el-button>
      </div>
    </div>

    <div class="edp-body">
      <!-- 垂直时间轴导航 -->
      <nav v-if="nodeSteps.length > 0" class="edp-timeline">
        <div
          v-for="(step, idx) in nodeSteps"
          :key="idx"
          class="edp-timeline-item"
          :class="{ active: activeNodeIndex === idx }"
          @click="scrollToNode(idx)"
        >
          <span class="edp-timeline-dot" :class="stepStatusClass(step)" />
          <span class="edp-timeline-title">{{ stepTitle(step) }}</span>
        </div>
      </nav>

      <!-- 节点卡片流 -->
      <div class="edp-cards">
        <template v-for="(step, idx) in nodeSteps" :key="idx">
          <div :ref="(el) => setCardRef(el as HTMLElement | null, idx)" class="edp-card-wrap">
            <RagStepCard
              v-if="isRagStep(step)"
              :step="step"
              :step-index="idx"
              :all-steps="nodeSteps"
            />
            <AgentStepCard
              v-else-if="isAgentStep(step)"
              :step="step"
            />
            <LlmStepCard
              v-else-if="isLlmStep(step)"
              :step="step"
              :trace="trace"
              :dify-app-mode="difyAppMode"
            />
            <TemplateTransformStepCard
              v-else-if="(step.node_type || '').toLowerCase() === 'template-transform'"
              :step="step"
            />
            <StartStepCard
              v-else-if="(step.node_type || '').toLowerCase() === 'start'"
              :step="step"
            />
            <EndStepCard
              v-else-if="(step.node_type || '').toLowerCase() === 'end'"
              :step="step"
            />
            <GenericStepCard
              v-else
              :step="step"
              :step-index="idx"
            />
          </div>
        </template>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { isRagStep } from '@/composables/useRagStep'
import { formatDurationMs, traceStatusLabel } from '@/utils/executionTraceFormat'
import { getSummaryFromParsedLogs, parseNodeSteps } from '@/utils/executionTraceParse'
import type { ExecutionTrace, ParsedStep } from '@/api/types'
import { isAgentStep, isLlmStep } from './execution-detail-cards/shared'
import RagStepCard from './execution-detail-cards/RagStepCard.vue'
import AgentStepCard from './execution-detail-cards/AgentStepCard.vue'
import LlmStepCard from './execution-detail-cards/LlmStepCard.vue'
import TemplateTransformStepCard from './execution-detail-cards/TemplateTransformStepCard.vue'
import GenericStepCard from './execution-detail-cards/GenericStepCard.vue'
import StartStepCard from './execution-detail-cards/StartStepCard.vue'
import EndStepCard from './execution-detail-cards/EndStepCard.vue'

const props = withDefaults(
  defineProps<{
    trace: ExecutionTrace
    feedbackLoading?: boolean
    /** Dify 应用模式（如 advanced-chat），用于判定聊天工作流及 LLM 节点卡片展示分区/平铺 */
    difyAppMode?: string
  }>(),
  { feedbackLoading: false, difyAppMode: undefined }
)

defineEmits<{
  (e: 'fillInputsFromTrace', t: ExecutionTrace): void
  (e: 'setFeedback', traceId: string, feedback: 'satisfied' | 'unsatisfied'): void
}>()

const cardRefs = ref<(HTMLElement | null)[]>([])
const activeNodeIndex = ref(0)

function setCardRef(el: HTMLElement | null, idx: number) {
  cardRefs.value[idx] = el
}

const runIdShort = computed(() => {
  const id = props.trace.runId ?? (props.trace as unknown as { executionId?: string }).executionId ?? props.trace.id ?? ''
  return String(id).slice(0, 8) || '—'
})

const durationText = computed(() => formatDurationMs(props.trace.durationMs))

const totalTokens = computed(() => {
  const summary = getSummaryFromParsedLogs(props.trace.parsedLogs)
  const t = summary?.total_tokens
  return t != null ? String(t) : null
})

const statusLabel = computed(() => traceStatusLabel(props.trace.status))

const statusTagType = computed(() => {
  const s = (props.trace.status || '').toUpperCase()
  if (s === 'SUCCEEDED' || s === 'SUCCESS' || s === 'COMPLETED') return 'success'
  if (s === 'FAILED' || s === 'STOPPED' || s === 'ERROR') return 'danger'
  if (s === 'RUNNING' || s === 'PROCESSING') return 'primary'
  return 'info'
})

const nodeSteps = computed(() => parseNodeSteps(props.trace))

function stepTitle(step: ParsedStep): string {
  return step.title || step.node_type || step.node_id || '节点'
}

function stepStatusClass(step: ParsedStep): string {
  const s = (step.status || '').toLowerCase()
  if (s === 'succeeded' || s === 'success') return 'edp-dot--success'
  if (s === 'failed' || s === 'error') return 'edp-dot--failed'
  return 'edp-dot--default'
}

function scrollToNode(idx: number) {
  activeNodeIndex.value = idx
  const el = cardRefs.value[idx]
  if (el) el.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

watch(nodeSteps, () => { activeNodeIndex.value = 0 })
</script>

<style scoped>
.execution-detail-panel {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: var(--panel-bg);
}

.edp-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  padding: 12px 16px;
  border-bottom: 1px solid var(--panel-border);
  background: var(--panel-surface);
}

.edp-stats {
  display: flex;
  align-items: center;
  gap: 20px;
  flex-wrap: wrap;
}

.edp-stat {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.edp-stat-label {
  font-size: 11px;
  font-weight: 600;
  color: var(--panel-muted);
  text-transform: uppercase;
}

.edp-stat-value {
  font-size: 13px;
  font-variant-numeric: tabular-nums;
  color: var(--panel-text);
}

.code-font {
  font-family: ui-monospace, 'SF Mono', Menlo, monospace;
}

.edp-status-tag {
  margin-top: 2px;
}

.edp-actions {
  display: flex;
  gap: 8px;
}

.edp-body {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: 160px 1fr;
  gap: 0;
  overflow: hidden;
}

.edp-timeline {
  padding: 12px 8px;
  overflow-y: auto;
  border-right: 1px solid var(--panel-border);
  background: var(--panel-surface);
}

.edp-timeline-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 10px;
  cursor: pointer;
  border-radius: 6px;
  font-size: 12px;
  margin-bottom: 2px;
}

.edp-timeline-item:hover {
  background: var(--panel-hover);
}

.edp-timeline-item.active {
  background: var(--panel-accent-light);
}

.edp-timeline-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.edp-dot--success {
  background: var(--status-success-color);
}

.edp-dot--failed {
  background: #ef4444;
}

.edp-dot--default {
  background: var(--status-default-color);
}

.edp-timeline-title {
  color: var(--panel-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.edp-cards {
  overflow-y: auto;
  padding: 12px 16px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.edp-card-wrap {
  scroll-margin-top: 12px;
}
</style>
