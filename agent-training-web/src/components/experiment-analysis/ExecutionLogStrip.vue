<template>
  <div class="exec-strip">
    <div class="exec-strip__head">
      <div class="exec-strip__title-group">
        <svg class="exec-strip__icon" viewBox="0 0 16 16" fill="none">
          <path d="M2 8h12M10 4l4 4-4 4" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"/>
        </svg>
        <span class="exec-strip__title">{{ practiceGraphChanged && displayItems.length ? '上次执行 · 画布已修改' : '执行流' }}</span>
      </div>
      <div class="exec-strip__head-right">
        <PracticeReplay v-if="practice && reportStatus && displayItems.length" :items="displayItems"
          :trace="trace" :workflow-mode="workflowMode" />
        <el-button
          v-if="reportStatus"
          type="primary"
          link
          size="small"
          class="exec-strip__report-btn"
          @click="reportModalVisible = true"
        >
          查看实验分析
        </el-button>
        <span class="exec-strip__state" :class="stateClass">{{ flowStateLabel }}</span>
      </div>
    </div>
    <div ref="trackEl" class="exec-strip__track">
      <template v-for="(item, idx) in displayItems" :key="item.type + ':' + (nativeInstance(item.step.execution_metadata) ?? item.step.node_id)">
        <div v-if="idx > 0" class="exec-connector" :class="connectorClassForItem(displayItems[idx - 1])">
          <span class="exec-connector__line" />
          <span v-if="props.pausedAtNodeId && displayItems[idx - 1].step.node_id === props.pausedAtNodeId" class="exec-connector__waiting-label">等待确认</span>
          <svg class="exec-connector__arrow" viewBox="0 0 8 10" fill="currentColor">
            <path d="M0 0L8 5L0 10z" />
          </svg>
        </div>

        <el-popover trigger="click" placement="top" :width="460" :offset="8" popper-class="exec-detail-popover">
          <template #reference>
            <button
              type="button"
              class="exec-node"
              :class="{ 'exec-node--active': activeNodeId === item.step.node_id }"
              :style="{ '--step-ink': getNodeColor(item.step.node_type ?? '') }"
              @click="emit('node-click', item.step.node_id!)"
            >
              <el-icon class="exec-node__icon"><component :is="getIcon(item.step.node_type ?? '')" /></el-icon>
              <span class="exec-node__name">{{ stripItemName(item) }}</span>
              <span class="exec-node__meta">
                <span class="exec-node__outcome" :class="'outcome--' + getStatusTagType(stepStatus(item.step))">{{ item.step.execution_metadata?.reused_from_run_id ? '已复用' : traceStatusLabel(stepStatus(item.step)) }}</span>
                <span v-if="item.step.elapsed_time != null">{{ formatDurationSeconds(item.step.elapsed_time) }}</span>
              </span>
            </button>
          </template>
          <div class="exec-detail" :class="{ 'exec-detail--loop-popover': item.type !== 'step' }">
            <ExecutionDetailCard :step="item.step" :step-index="idx" :trace="trace" :workflow-mode="workflowMode" />
            <div v-if="item.rounds.length" class="exec-detail__loop-inner">
              <div class="exec-detail__loop-inner-title">{{ item.type === 'loop' ? '循环内步骤' : '迭代内步骤' }}</div>
              <div class="exec-detail__loop-tabs">
                <button
                  v-for="round in item.rounds"
                  :key="round.roundIndex"
                  type="button"
                  class="exec-detail__loop-tab"
                  :class="{ 'exec-detail__loop-tab--active': selectedRound(item) === round }"
                  @click="roundSelection[item.step.node_id!] = round.roundIndex"
                >
                  第 {{ round.roundIndex + 1 }} 轮
                </button>
              </div>
              <div class="exec-detail__loop-round-content">
                <div
                  v-for="(step, si) in selectedRound(item)?.steps"
                  :key="nativeInstance(step.execution_metadata)"
                  class="exec-detail__round-card-wrap"
                >
                  <ExecutionDetailCard
                    :step="step"
                    :step-index="si"
                    :all-steps="selectedRound(item)?.steps"
                    :trace="trace"
                    :workflow-mode="workflowMode"
                  />
                </div>
              </div>
            </div>
          </div>
        </el-popover>
      </template>

      <div v-if="displayItems.length === 0" class="exec-strip__empty">
        {{ trace ? '这条记录没有节点事件' : hasWorkflowStarted ? '等待首个节点…' : '运行后查看执行流' }}
      </div>
    </div>

    <!-- 实验报告只展示运行端实际记录的结果和用量。 -->
    <el-dialog
      v-model="reportModalVisible"
      title="实验分析报告"
      width="min(420px, 94vw)"
      class="exec-report-dialog"
      append-to-body
      destroy-on-close
    >
      <div class="exec-report">
        <section class="exec-report__section">
          <h4 class="exec-report__title">运行诊断</h4>
          <el-tag :type="reportStatus?.type" effect="light">{{ reportStatus?.label }}</el-tag>
          <p v-if="report.error" class="exec-report__hint">{{ report.error }}</p>
          <p v-if="report.failedNodeCount > 0" class="exec-report__hint">
            {{ report.failedNodeCount }} 条节点失败记录，首条来自「{{ report.firstFailedNodeName }}」。
          </p>
          <p v-else class="exec-report__hint">
            {{ report.finishedNodeCount > 0 ? `已记录 ${report.finishedNodeCount} 条节点执行结果` : '本次运行暂无节点执行结果' }}
          </p>
        </section>
        <section class="exec-report__section">
          <h4 class="exec-report__title">效率分析</h4>
          <p class="exec-report__slowest" v-if="report.slowestNode">
            最耗时节点：<strong>{{ report.slowestNode.name }}</strong>
            <span class="exec-report__dur">{{ formatDurationSeconds(report.slowestNode.elapsed_time) }}</span>
          </p>
          <p v-else class="exec-report__muted">无节点耗时数据</p>
        </section>
        <section class="exec-report__section">
          <h4 class="exec-report__title">模型用量</h4>
          <p class="exec-report__row">
            Token 总量：<strong>{{ report.totalTokens ?? '—' }}</strong>
          </p>
        </section>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, nextTick, computed } from 'vue'
import { getNodeColor, getIcon, getNodeTypeLabel } from '@/components/workflow/nodes'
import { buildTimelineFromSteps, nativeInstance, getWorkflowErrorFromTrace, type TimelineItem } from '@/utils/executionTraceParse'
import { formatDurationSeconds, getStatusTagType, traceStatusLabel } from '@/utils/executionTraceFormat'
import { workflowErrorToChinese } from '@/utils/workflowErrorI18n'
import type { ParsedStep } from '@/api/types'
import ExecutionDetailCard from './ExecutionDetailCard.vue'
import PracticeReplay from '@/views/practice/PracticeReplay.vue'

type LogEntry =
  | { type: 'log'; time: string; message: string; logType: string; isStream?: boolean }
  | { type: 'step'; step: Record<string, unknown> }

const props = withDefaults(
  defineProps<{
    practice?: boolean
    practiceGraphChanged?: boolean
    logEntries: LogEntry[]
    activeNodeId?: string | null
    /** 调试暂停时，数据流停在此节点之后，连接线闪烁「等待确认」 */
    pausedAtNodeId?: string | null
    trace?: import('@/api/types').ExecutionTrace | null
    /** 工作流模式（由工作台传入，如 chat） */
    workflowMode?: string
  }>(),
  { logEntries: () => [], activeNodeId: null, pausedAtNodeId: null, trace: null, workflowMode: undefined }
)

const emit = defineEmits<{
  (e: 'node-click', nodeId: string): void
}>()

const trackEl = ref<HTMLElement | null>(null)
const reportModalVisible = ref(false)
const displayItems = computed(() => buildTimelineFromSteps(
  props.logEntries.flatMap(entry => entry.type === 'step' ? [entry.step as ParsedStep] : []),
  Boolean(props.trace || workflowFinishedStep.value)
))

// 并行分支可能先返回后面的轮次。选中的轮次用真实序号保存，前面插入新轮次时保持不变。
const roundSelection = ref<Record<string, number>>({})
function selectedRound(item: TimelineItem) {
  const index = roundSelection.value[item.step.node_id!]
  return item.rounds.find(r => r.roundIndex === index) ?? item.rounds[0]
}

function stepName(step: ParsedStep): string {
  return step.title?.trim() || getNodeTypeLabel(step.node_type ?? '') || '节点'
}

function stripItemName(item: TimelineItem) {
  const title = stepName(item.step)
  if (item.type === 'step') return title
  const current = item.rounds.find(round => round.steps.some(step => step.event === 'node_started'))
  return stepStatus(item.step) === 'RUNNING' && current
    ? `${title} · 第 ${current.roundIndex + 1} 轮`
    : `${title} · ${item.rounds.length} 轮`
}

const hasWorkflowStarted = computed(() =>
  props.logEntries.some(e => e.type === 'step' && e.step.event === 'workflow_started')
)

const workflowFinishedStep = computed(() => [...props.logEntries].reverse().find(e =>
  e.type === 'step' && e.step.event === 'workflow_finished'
))

const flowStateLabel = computed(() => {
  // 以结构化终态为准，且优先于节点数量；首节点前停止也不能显示成等待/执行中。
  if (props.trace?.status) {
    const label = traceStatusLabel(props.trace.status)
    return label === '成功' ? '完成' : label
  }
  const finished = workflowFinishedStep.value
  if (finished?.type === 'step') {
    const status = String(finished.step.status ?? '').toUpperCase()
    if (status === 'STOPPED') return '已停止'
    if (status === 'FAILED') return '失败'
    if (status === 'SUCCEEDED') return '完成'
    return '待核对'
  }
  const lastReceipt = [...props.logEntries].reverse().find(e => e.type === 'step' && e.step?.event === 'run_receipt')
  // 等待超时没有 workflow_finished；此时以运行单终态结束“排队中”的展示。
  if (lastReceipt?.type === 'step') {
    const status = String(lastReceipt.step.status).toUpperCase()
    if (!hasWorkflowStarted.value && (status === 'QUEUED' || status === 'CLAIMED')) return '排队中'
    if (status === 'FAILED') return '失败'
    if (status === 'STOPPED') return '已停止'
    if (status === 'SUCCEEDED') return '完成'
    if (status === 'UNKNOWN') return '待核对'
  }
  if (displayItems.value.length === 0) return hasWorkflowStarted.value ? '等待' : '待运行'
  return '执行中'
})

const stateClass = computed(() => {
  const s = flowStateLabel.value
  if (s === '完成') return 'exec-strip__state--done'
  if (s === '失败') return 'exec-strip__state--failed'
  if (s === '运行中' || s === '执行中' || s === '等待' || s === '排队中') return 'exec-strip__state--running'
  return 'exec-strip__state--idle'
})

function stepStatus(step: ParsedStep) {
  return step.status?.toUpperCase() ?? (step.event === 'node_started' ? 'RUNNING' : 'UNKNOWN')
}

function connectorClassForItem(prev: TimelineItem) {
  const status = stepStatus(prev.step)
  return {
    'exec-connector--done': status === 'SUCCEEDED',
    'exec-connector--fail': status === 'FAILED',
    'exec-connector--flow': status === 'RUNNING',
    'exec-connector--waiting': props.pausedAtNodeId && prev.step.node_id === props.pausedAtNodeId,
  }
}
const reportStatuses: Partial<Record<string, { label: string; type: 'success' | 'danger' | 'info' | 'warning' }>> = {
  完成: { label: '执行完成', type: 'success' },
  失败: { label: '执行失败', type: 'danger' },
  已停止: { label: '已停止', type: 'info' },
  待核对: { label: '执行结果待核对', type: 'warning' }
}

const reportStatus = computed(() => reportStatuses[flowStateLabel.value])

/** 运行诊断只使用运行终态和节点事件，输出内容由使用者检查。 */
const report = computed(() => {
  const nodes = displayItems.value.flatMap(item => [
    item.step, ...item.rounds.flatMap(round => round.steps)
  ]).filter(step => step.event === 'node_finished')
  let slowestNode: { name: string; elapsed_time?: number } | null = null
  let maxElapsed = 0
  const failedNodes = nodes.filter(n => stepStatus(n) === 'FAILED')
  const finished = workflowFinishedStep.value
  const error = finished?.type === 'step' && typeof finished.step.error === 'string'
    ? finished.step.error.trim()
    : getWorkflowErrorFromTrace(props.trace)

  for (const n of nodes) {
    if (n.elapsed_time != null && n.elapsed_time > maxElapsed) {
      maxElapsed = n.elapsed_time
      slowestNode = { name: stepName(n), elapsed_time: n.elapsed_time }
    }
  }

  const usage = finished?.type === 'step' ? finished.step.total_tokens : null
  const totalTokens = props.trace?.totalTokens ?? (typeof usage === 'number' ? usage : null)

  return {
    slowestNode,
    totalTokens,
    error: flowStateLabel.value === '失败' && error ? workflowErrorToChinese(error) : '',
    finishedNodeCount: nodes.length,
    failedNodeCount: failedNodes.length,
    firstFailedNodeName: failedNodes[0] ? stepName(failedNodes[0]) : ''
  }
})

watch(
  () => displayItems.value.length,
  () => {
    nextTick(() => {
      if (trackEl.value) trackEl.value.scrollLeft = trackEl.value.scrollWidth
    })
  }
)
</script>

<style scoped>
.exec-strip {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: var(--panel-bg);
  border-top: 1px solid var(--card-border);
  font-family: 'DM Sans', 'Segoe UI', system-ui, -apple-system, sans-serif;
}

.exec-strip__head {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 18px;
  border-bottom: 1px solid var(--card-border);
  background: var(--card-bg);
}

.exec-strip__head-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.exec-strip__report-btn {
  font-size: 12px;
  font-weight: 600;
}

.exec-strip__title-group {
  display: flex;
  align-items: center;
  gap: 7px;
}

.exec-strip__icon {
  width: 14px;
  height: 14px;
  color: var(--text-color-secondary);
}

.exec-strip__title {
  font-size: 12px;
  font-weight: 700;
  color: var(--text-color);
  letter-spacing: 0.02em;
}

.exec-strip__state {
  font-size: 10px;
  font-weight: 600;
  padding: 3px 10px;
  border-radius: 999px;
  letter-spacing: 0.04em;
  text-transform: uppercase;
}

.exec-strip__state--idle {
  background: var(--panel-bg);
  color: var(--text-color-secondary);
}

.exec-strip__state--running {
  background: var(--status-running-bg);
  color: var(--status-running-color);
  animation: state-pulse 1.5s ease-in-out infinite;
}

@keyframes state-pulse {
  50% { opacity: 0.78; }
}

.exec-strip__state--done {
  background: var(--status-success-bg);
  color: var(--status-success-color);
}

.exec-strip__state--failed {
  background: var(--status-fail-bg);
  color: var(--status-fail-color);
}

.exec-strip__track {
  flex: 1;
  display: flex;
  align-items: center;
  padding: 6px 16px;
  overflow-x: auto;
  overflow-y: hidden;
  gap: 0;
}

/* ── Connector ── */
.exec-connector {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  width: 24px;
  color: var(--text-color-secondary);
  transition: color 0.3s ease;
}

.exec-connector--done { color: var(--status-success-border); }
.exec-connector--fail { color: var(--status-fail-border); }

.exec-connector--flow {
  color: var(--status-running-color);
  animation: connector-flow 1.2s ease-in-out infinite;
}

.exec-connector--waiting {
  color: var(--el-color-warning);
  animation: connector-flow 0.8s ease-in-out infinite;
}

.exec-connector__waiting-label {
  font-size: 10px;
  color: var(--el-color-warning);
  white-space: nowrap;
  margin-right: 4px;
  animation: connector-flow 0.8s ease-in-out infinite;
}

@keyframes connector-flow {
  0%, 100% { opacity: 0.4; }
  50% { opacity: 1; }
}

.exec-connector__line {
  flex: 1;
  height: 2px;
  background: currentColor;
  border-radius: 1px;
}

.exec-connector__arrow {
  width: 7px;
  height: 9px;
  margin-left: -1px;
  flex-shrink: 0;
}

/* ── Node card ── */
.exec-node {
  display: grid; flex: none; grid-template-columns: 30px minmax(0, auto);
  grid-template-rows: auto auto; align-items: center; gap: 2px 8px; max-width: 224px;
  padding: 6px 10px; border: 1px solid var(--workbench-node-border); border-radius: 9px;
  background: var(--student-surface); color: var(--student-text); cursor: pointer;
  text-align: start; font-family: inherit;
}
.exec-node:hover, .exec-node:focus-visible, .exec-node--active { border-color: var(--student-accent); box-shadow: var(--workbench-control-shadow); }
.exec-node__icon {
  grid-row: span 2; width: 30px; height: 30px; border-radius: 8px; font-size: 16px;
  color: color-mix(in srgb, var(--step-ink) 70%, var(--student-text));
  background: color-mix(in srgb, var(--step-ink) 13%, var(--student-surface));
}
.exec-node__name { font-size: 13px; line-height: 1.4; font-weight: 650; overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
.exec-node__meta { display: flex; gap: 7px; align-items: center; font-size: 11px; color: var(--student-muted); font-variant-numeric: tabular-nums; }
.outcome--success { color: var(--status-success-color); }
.outcome--danger { color: var(--status-fail-color); }
.outcome--primary { color: var(--status-running-color); }
.exec-strip__empty {
  color: var(--student-muted);
  font-size: 12px;
  padding: 0;
}

/* 实验报告弹窗 */
.exec-report { font-family: 'DM Sans', 'Segoe UI', system-ui, sans-serif; }

.exec-report__section {
  margin-bottom: 18px;
}

.exec-report__section:last-child { margin-bottom: 0; }

.exec-report__title {
  font-size: 11px;
  font-weight: 700;
  color: var(--text-color-secondary);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin: 0 0 8px;
}

.exec-report__slowest,
.exec-report__row {
  margin: 4px 0;
  font-size: 13px;
  color: var(--text-color);
}

.exec-report__dur {
  margin-left: 8px;
  font-variant-numeric: tabular-nums;
  color: var(--panel-accent);
  font-weight: 600;
}

.exec-report__muted { color: var(--text-color-secondary); font-size: 12px; margin: 4px 0; }

.exec-report__hint {
  font-size: 11px;
  color: var(--text-color-secondary);
  margin: 6px 0 0;
  line-height: 1.4;
}
</style>

<style>
.exec-detail-popover {
  border-radius: 12px !important;
  box-shadow: 0 10px 40px rgba(0, 0, 0, 0.13) !important;
  border: 1px solid var(--card-border) !important;
  max-width: calc(100vw - 24px);
  max-height: min(64vh, 540px);
  overflow-y: auto;
  padding: 8px !important;
}

.exec-detail {
  font-family: 'DM Sans', 'Segoe UI', system-ui, sans-serif;
}

.exec-detail--loop-popover {
  max-height: 70vh;
  overflow-y: auto;
}

.exec-detail__loop-inner {
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px solid var(--card-border);
}

.exec-detail__loop-inner-title {
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 10px;
}

.exec-detail__loop-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 12px;
}

.exec-detail__loop-tab {
  padding: 6px 12px;
  font-size: 12px;
  font-weight: 500;
  color: var(--text-color-secondary);
  background: var(--panel-bg);
  border: 1px solid var(--card-border);
  border-radius: 6px;
  cursor: pointer;
  transition: background 0.15s, border-color 0.15s, color 0.15s;
}

.exec-detail__loop-tab:hover {
  background: var(--card-border);
  color: var(--text-color-secondary);
}

.exec-detail__loop-tab--active {
  background: var(--el-color-primary);
  border-color: var(--el-color-primary);
  color: #fff;
}

.exec-detail__loop-round-content {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.exec-detail__round-card-wrap :deep(.edp-card) {
  border-radius: 8px;
  box-shadow: none;
}

.exec-detail__round-card-wrap :deep(.edp-card-head) {
  padding: 8px 12px;
  font-size: 12px;
}

.exec-detail__round-card-wrap :deep(.edp-card-body) {
  padding: 10px 12px;
  font-size: 12px;
}

</style>
