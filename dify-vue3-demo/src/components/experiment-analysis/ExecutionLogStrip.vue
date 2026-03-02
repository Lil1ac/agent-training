<template>
  <div class="exec-strip">
    <div class="exec-strip__head">
      <div class="exec-strip__title-group">
        <svg class="exec-strip__icon" viewBox="0 0 16 16" fill="none">
          <path d="M2 8h12M10 4l4 4-4 4" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"/>
        </svg>
        <span class="exec-strip__title">执行流</span>
      </div>
      <div class="exec-strip__head-right">
        <el-button
          v-if="flowStateLabel === '完成' && mergedNodes.length > 0"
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
      <template v-for="(node, idx) in mergedNodes" :key="node.nodeId">
        <div v-if="idx > 0" class="exec-connector" :class="connectorClass(idx)">
          <span class="exec-connector__line" />
          <span v-if="props.pausedAtNodeId && mergedNodes[idx - 1]?.nodeId === props.pausedAtNodeId" class="exec-connector__waiting-label">等待确认</span>
          <svg class="exec-connector__arrow" viewBox="0 0 8 10" fill="currentColor">
            <path d="M0 0L8 5L0 10z" />
          </svg>
        </div>

        <el-popover
          trigger="click"
          placement="top"
          :width="460"
          :offset="8"
          popper-class="exec-detail-popover"
        >
          <template #reference>
            <div
              class="exec-node"
              :class="nodeClasses(node)"
              @click="emitNodeClick(node)"
            >
              <el-icon class="exec-node__icon"><component :is="nodeIconComponent(node)" /></el-icon>
              <span class="exec-node__name">{{ nodeName(node) }}</span>
              <span class="exec-node__indicator">
                <span v-if="node.event === 'node_started'" class="indicator-pulse" />
                <template v-else-if="isNodeFailed(node)">
                  <span class="indicator-badge indicator-badge--fail">失败</span>
                </template>
                <template v-else>
                  <span class="indicator-badge indicator-badge--ok">
                    <el-icon v-if="!formatDurationSeconds(node.elapsed_time)" class="indicator-check-icon"><Check /></el-icon>
                    <template v-else>{{ formatDurationSeconds(node.elapsed_time) }}</template>
                  </span>
                </template>
              </span>
            </div>
          </template>

          <div class="exec-detail exec-detail--card-popover">
            <div class="exec-detail__card-wrap">
              <RagStepCard
                v-if="isRagNode(node)"
                :step="nodeToStep(node)"
                :step-index="0"
                :all-steps="[nodeToStep(node)]"
              />
              <AgentStepCard
                v-else-if="isAgentNode(node)"
                :step="nodeToStep(node)"
              />
              <LlmStepCard
                v-else-if="isLlmNode(node)"
                :step="nodeToStep(node)"
                :trace="nodeTrace(node) as import('@/api/types').ExecutionTrace"
                :dify-app-mode="props.difyAppMode"
              />
              <StartStepCard
                v-else-if="(node.nodeType || '').toLowerCase() === 'start'"
                :step="nodeToStep(node)"
              />
              <EndStepCard
                v-else-if="(node.nodeType || '').toLowerCase() === 'end'"
                :step="nodeToStep(node)"
              />
              <GenericStepCard
                v-else
                :step="nodeToStep(node)"
                :step-index="0"
              />
            </div>
            <div v-if="props.traceId && isNodeDone(node)" class="exec-detail__rollback-row">
              <el-button type="primary" size="small" link @click="emit('rollback-to-node', node.nodeId)">
                回溯到此
              </el-button>
            </div>
          </div>
        </el-popover>
      </template>

      <div v-if="mergedNodes.length === 0" class="exec-strip__empty">
        {{ hasWorkflowStarted ? '等待首个节点...' : '运行后查看执行流' }}
      </div>
    </div>

    <!-- 实验报告弹窗：效率 / 成本 / 实训评分 -->
    <el-dialog
      v-model="reportModalVisible"
      title="实验分析报告"
      width="420px"
      class="exec-report-dialog"
      append-to-body
      destroy-on-close
    >
      <div class="exec-report">
        <section class="exec-report__section">
          <h4 class="exec-report__title">效率分析</h4>
          <p class="exec-report__slowest" v-if="report.slowestNode">
            最耗时节点：<strong>{{ report.slowestNode.name }}</strong>
            <span class="exec-report__dur">{{ formatDurationSeconds(report.slowestNode.elapsed_time) }}</span>
          </p>
          <p v-else class="exec-report__muted">无节点耗时数据</p>
          <p class="exec-report__hint">若检索等节点耗时偏长，可考虑优化 Top-K 或重排序模型。</p>
        </section>
        <section class="exec-report__section">
          <h4 class="exec-report__title">成本核算</h4>
          <p class="exec-report__row">
            Token 总量：<strong>{{ report.totalTokens ?? '—' }}</strong>
          </p>
          <p class="exec-report__row">
            总成本：<strong>{{ report.costDisplay }}</strong>
          </p>
        </section>
        <section class="exec-report__section">
          <h4 class="exec-report__title">实训评分</h4>
          <div class="exec-report__score-wrap">
            <span class="exec-report__score" :class="report.scoreClass">{{ report.score }}</span>
            <span class="exec-report__score-label">/ 100</span>
          </div>
          <p class="exec-report__hint">{{ report.scoreNote }}</p>
        </section>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, nextTick, computed } from 'vue'
import {
  CaretRight,
  SwitchButton,
  Search,
  ChatDotRound,
  Document,
  Check
} from '@element-plus/icons-vue'
import type { Component } from 'vue'
import { formatDurationSeconds, traceStatusLabel } from '@/utils/executionTraceFormat'
import type { MergedNode, ParsedStep } from '@/api/types'
import { isRagStep } from '@/composables/useRagStep'
import { isLlmStep } from './execution-detail-cards/shared'
import RagStepCard from './execution-detail-cards/RagStepCard.vue'
import AgentStepCard from './execution-detail-cards/AgentStepCard.vue'
import LlmStepCard from './execution-detail-cards/LlmStepCard.vue'
import GenericStepCard from './execution-detail-cards/GenericStepCard.vue'
import StartStepCard from './execution-detail-cards/StartStepCard.vue'
import EndStepCard from './execution-detail-cards/EndStepCard.vue'

export type LogEntry =
  | { type: 'log'; time: string; message: string; logType: string; isStream?: boolean }
  | { type: 'step'; step: Record<string, unknown> }

const props = withDefaults(
  defineProps<{
    logEntries: LogEntry[]
    activeNodeId?: string | null
    /** 调试暂停时，数据流停在此节点之后，连接线闪烁「等待确认」 */
    pausedAtNodeId?: string | null
    /** 有值时显示「回溯到此」按钮（查看历史 trace 时传 execution trace id） */
    traceId?: string | null
    /** Dify 应用模式（由工作台传入，如 advanced-chat） */
    difyAppMode?: string
  }>(),
  { logEntries: () => [], activeNodeId: null, pausedAtNodeId: null, traceId: null, difyAppMode: undefined }
)

const emit = defineEmits<{
  (e: 'node-click', nodeId: string): void
  (e: 'rollback-to-node', nodeId: string): void
}>()

const trackEl = ref<HTMLElement | null>(null)
const reportModalVisible = ref(false)

const mergedNodes = computed<MergedNode[]>(() => {
  const map = new Map<string, MergedNode>()
  const order: string[] = []

  for (const entry of props.logEntries) {
    if (entry.type !== 'step') continue
    const step = entry.step
    const nodeId = String(step.node_id ?? '')
    if (!nodeId) continue

    if (!map.has(nodeId)) order.push(nodeId)

    const existing = map.get(nodeId)
    const node: MergedNode = {
      nodeId,
      title: String(step.title ?? step.node_type ?? ''),
      nodeType: String(step.node_type ?? ''),
      event: step.event as 'node_started' | 'node_finished',
      id: step.id != null ? String(step.id) : existing?.id,
      index: step.index != null ? Number(step.index) : existing?.index,
      predecessor_node_id: step.predecessor_node_id != null ? String(step.predecessor_node_id) : existing?.predecessor_node_id,
      status: step.status ? String(step.status) : existing?.status,
      elapsed_time: (step.elapsed_time != null ? Number(step.elapsed_time) : existing?.elapsed_time),
      error: step.error != null ? String(step.error) : existing?.error,
      created_at: step.created_at != null ? Number(step.created_at) : existing?.created_at,
      inputs: (step.inputs as Record<string, unknown>) ?? existing?.inputs,
      process_data: (step.process_data as Record<string, unknown>) ?? existing?.process_data,
      outputs: (step.outputs as Record<string, unknown>) ?? existing?.outputs,
      execution_metadata: (step.execution_metadata as Record<string, unknown>) ?? existing?.execution_metadata,
    }
    map.set(nodeId, node)
  }

  return order.map(id => map.get(id)!)
})

const hasWorkflowStarted = computed(() =>
  props.logEntries.some(e => {
    if (e.type !== 'log') return false
    return /开始执行|工作流启动/.test(e.message)
  })
)

const flowStateLabel = computed(() => {
  if (mergedNodes.value.length === 0) return hasWorkflowStarted.value ? '等待' : '待运行'
  const hasEnd = props.logEntries.some(e => {
    if (e.type !== 'log') return false
    return /工作流结束|执行完成/.test(e.message)
  })
  if (hasEnd) return '完成'
  if (mergedNodes.value.some(n => n.event === 'node_started')) return '执行中'
  return '执行中'
})

const stateClass = computed(() => {
  const s = flowStateLabel.value
  if (s === '完成') return 'exec-strip__state--done'
  if (s === '执行中' || s === '等待') return 'exec-strip__state--running'
  return 'exec-strip__state--idle'
})

function isMinor(node: MergedNode): boolean {
  const t = (node.nodeType || node.title || '').toLowerCase()
  return t.includes('start') || t.includes('end') || t === '开始' || t === '结束'
}

const NODE_ICON_MAP: Record<string, Component> = {
  start: CaretRight,
  end: SwitchButton,
  knowledge: Search,
  retrieval: Search,
  llm: ChatDotRound,
  agent: ChatDotRound,
  default: Document
}

function nodeIconComponent(node: MergedNode): Component {
  const t = (node.nodeType || node.title || '').toLowerCase()
  if (t.includes('start') || t === '开始') return NODE_ICON_MAP.start
  if (t.includes('end') || t === '结束') return NODE_ICON_MAP.end
  if (t.includes('knowledge') || t.includes('retrieval')) return NODE_ICON_MAP.knowledge
  if (t.includes('llm') || t.includes('agent')) return NODE_ICON_MAP.llm
  return NODE_ICON_MAP.default
}

function nodeName(node: MergedNode): string {
  const title = node.title || node.nodeType
  if (!title) return '节点'
  const lower = title.toLowerCase()
  if (lower.includes('start') || lower === '开始') return '开始'
  if (lower.includes('end') || lower === '结束') return '结束'
  if (lower.includes('llm')) return 'LLM'
  if (lower.includes('knowledge') || lower.includes('retrieval')) return '知识检索'
  if (lower.includes('agent')) return 'Agent'
  return title
}

/** 底部执行流中知识检索节点与运行记录详情使用同一套逻辑 */
function isRagNode(node: MergedNode): boolean {
  return isRagStep(node)
}

function isAgentNode(node: MergedNode): boolean {
  return (node.nodeType || '').toLowerCase() === 'agent'
}

/** 是否为 LLM 节点（排除 Agent，与 ExecutionDetailPanel 一致） */
function isLlmNode(node: MergedNode): boolean {
  return isLlmStep(nodeToStep(node))
}

/** 将 MergedNode 转为卡片所需的 ParsedStep 形态 */
function nodeToStep(node: MergedNode): ParsedStep {
  return {
    event: 'node_finished',
    node_id: node.nodeId,
    node_type: node.nodeType,
    title: node.title,
    inputs: node.inputs,
    process_data: node.process_data,
    outputs: node.outputs,
    execution_metadata: node.execution_metadata,
    elapsed_time: node.elapsed_time,
    status: node.status
  }
}

/** 单节点弹层下供 LlmStepCard 使用的 trace（仅 outputs） */
function nodeTrace(node: MergedNode): { outputs?: Record<string, unknown> } {
  return { outputs: node.outputs }
}

function isNodeDone(node: MergedNode): boolean {
  return node.event === 'node_finished'
}

function isNodeFailed(node: MergedNode): boolean {
  const s = (node.status || '').toUpperCase()
  return s === 'FAILED' || s === 'ERROR' || s === 'STOPPED'
}

function nodeTypeClass(node: MergedNode): string {
  const t = (node.nodeType || '').toLowerCase().replace(/_/g, '-')
  if (t.includes('start')) return 'exec-node--type-start'
  if (t.includes('end')) return 'exec-node--type-end'
  if (t.includes('knowledge') || t.includes('retrieval')) return 'exec-node--type-rag'
  if (t === 'agent') return 'exec-node--type-agent'
  if (t.includes('llm')) return 'exec-node--type-llm'
  return ''
}

function nodeClasses(node: MergedNode) {
  return [
    nodeTypeClass(node),
    {
      'exec-node--minor': isMinor(node),
      'exec-node--running': node.event === 'node_started',
      'exec-node--success': isNodeDone(node) && !isNodeFailed(node),
      'exec-node--fail': isNodeFailed(node),
      'exec-node--active': props.activeNodeId === node.nodeId,
    }
  ]
}

function connectorClass(idx: number) {
  const prev = mergedNodes.value[idx - 1]
  if (!prev) return {}
  return {
    'exec-connector--done': isNodeDone(prev) && !isNodeFailed(prev),
    'exec-connector--fail': isNodeFailed(prev),
    'exec-connector--flow': prev.event === 'node_started',
    'exec-connector--waiting': props.pausedAtNodeId && prev.nodeId === props.pausedAtNodeId,
  }
}


/** 仅从 outputs 中提取“文本类”字段，合并为一段输出文本 */
const OUTPUT_TEXT_KEYS = ['text', 'result', 'answer', 'response', 'content', 'reasoning_content']

function outputTextSummary(node: MergedNode): string {
  const outputs = node.outputs
  if (!outputs || typeof outputs !== 'object') return ''
  const parts: string[] = []
  for (const key of OUTPUT_TEXT_KEYS) {
    const v = outputs[key]
    if (v == null) continue
    if (typeof v === 'string' && v.trim() !== '') parts.push(v.trim())
    else if (Array.isArray(v) && v.length > 0) {
      const first = v[0]
      if (typeof first === 'string' && first.trim() !== '') parts.push(first.trim())
    }
  }
  return parts.length ? parts.join('\n') : ''
}

function emitNodeClick(node: MergedNode) {
  emit('node-click', node.nodeId)
}

/** 实验报告数据：效率、成本、评分 */
const report = computed(() => {
  const nodes = mergedNodes.value.filter(n => n.event === 'node_finished')
  let slowestNode: { name: string; elapsed_time?: number } | null = null
  let maxElapsed = 0
  let totalTokens: number | null = null
  let totalPrice: number | null = null
  let hasFailed = false
  let hasOutput = false

  for (const n of nodes) {
    if (n.elapsed_time != null && n.elapsed_time > maxElapsed) {
      maxElapsed = n.elapsed_time
      slowestNode = { name: nodeName(n), elapsed_time: n.elapsed_time }
    }
    const meta = n.execution_metadata as Record<string, unknown> | undefined
    if (meta?.total_tokens != null) {
      const t = Number(meta.total_tokens)
      totalTokens = (totalTokens ?? 0) + t
    }
    if (meta?.total_price != null) totalPrice = (totalPrice ?? 0) + Number(meta.total_price)
    if (isNodeFailed(n)) hasFailed = true
    if (outputTextSummary(n)) hasOutput = true
  }

  const costDisplay =
    totalPrice != null && totalPrice > 0
      ? `¥ ${(totalPrice * 7.2).toFixed(4)}（按接口/估算）`
      : totalTokens != null
        ? `仅 Token：${totalTokens}（未返回价格）`
        : '—'

  let score = 100
  let scoreNote = '流程完整执行且无失败节点。'
  if (hasFailed) {
    score = Math.max(0, 50)
    scoreNote = '存在失败节点，请检查输入或节点配置。'
  } else if (!hasOutput && nodes.length > 0) {
    score = 70
    scoreNote = '执行完成但无文本输出，可检查结束节点或 LLM 输出。'
  }

  return {
    slowestNode,
    totalTokens: totalTokens != null ? totalTokens : null,
    totalPrice,
    costDisplay,
    score,
    scoreClass: score >= 80 ? 'exec-report__score--high' : score >= 60 ? 'exec-report__score--mid' : 'exec-report__score--low',
    scoreNote
  }
})

watch(
  () => mergedNodes.value.length,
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
  background: #fafbfc;
  border-top: 1px solid #e5e9f0;
  font-family: 'DM Sans', 'Segoe UI', system-ui, -apple-system, sans-serif;
}

.exec-strip__head {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 18px;
  border-bottom: 1px solid #eef1f6;
  background: #fff;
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
  color: #64748b;
}

.exec-strip__title {
  font-size: 12px;
  font-weight: 700;
  color: #1e293b;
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
  background: #f1f5f9;
  color: #94a3b8;
}

.exec-strip__state--running {
  background: #dbeafe;
  color: #1d4ed8;
  animation: state-pulse 1.5s ease-in-out infinite;
}

@keyframes state-pulse {
  50% { opacity: 0.78; }
}

.exec-strip__state--done {
  background: #d1fae5;
  color: #047857;
}

.exec-strip__track {
  flex: 1;
  display: flex;
  align-items: center;
  padding: 14px 20px;
  overflow-x: auto;
  overflow-y: hidden;
  gap: 0;
}

/* ── Connector ── */
.exec-connector {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  width: 36px;
  color: #cbd5e1;
  transition: color 0.3s ease;
}

.exec-connector--done { color: #6ee7b7; }
.exec-connector--fail { color: #fca5a5; }

.exec-connector--flow {
  color: #93c5fd;
  animation: connector-flow 1.2s ease-in-out infinite;
}

.exec-connector--waiting {
  color: #f59e0b;
  animation: connector-flow 0.8s ease-in-out infinite;
}

.exec-connector__waiting-label {
  font-size: 10px;
  color: #f59e0b;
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
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 14px;
  background: var(--node-card-bg);
  border: 1.5px solid var(--node-card-border);
  border-radius: var(--node-card-radius);
  cursor: pointer;
  transition: all 0.25s cubic-bezier(0.4, 0, 0.2, 1);
  white-space: nowrap;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
  animation: node-appear 0.35s ease-out both;
}

@keyframes node-appear {
  from { opacity: 0; transform: translateY(6px) scale(0.96); }
  to   { opacity: 1; transform: translateY(0) scale(1); }
}

.exec-node:hover {
  border-color: var(--node-type-generic);
  box-shadow: 0 3px 10px rgba(0, 0, 0, 0.08);
  transform: translateY(-1px);
}

.exec-node--minor {
  padding: 6px 12px;
}

.exec-node--running {
  border-color: #93c5fd;
  background: linear-gradient(135deg, #eff6ff 0%, #dbeafe 100%);
  box-shadow: 0 0 0 3px rgba(59, 130, 246, 0.1);
}

.exec-node--success {
  border-color: var(--status-success-border);
}

.exec-node--fail {
  border-color: var(--status-fail-border);
  border-left: 3px solid #ef4444;
}

.exec-node--active {
  border-color: #60a5fa;
  box-shadow: 0 0 0 3px rgba(59, 130, 246, 0.18), 0 2px 8px rgba(59, 130, 246, 0.08);
}

/* 按节点类型区分左边框颜色 */
.exec-node--type-start { border-left: 3px solid var(--node-type-start); }
.exec-node--type-end { border-left: 3px solid var(--node-type-end); }
.exec-node--type-llm { border-left: 3px solid var(--node-type-llm); }
.exec-node--type-agent { border-left: 3px solid var(--node-type-agent); }
.exec-node--type-rag { border-left: 3px solid var(--node-type-rag); }

.exec-node--type-start .exec-node__icon { color: var(--node-type-start); }
.exec-node--type-end .exec-node__icon { color: var(--node-type-end); }
.exec-node--type-llm .exec-node__icon { color: var(--node-type-llm); }
.exec-node--type-agent .exec-node__icon { color: var(--node-type-agent); }
.exec-node--type-rag .exec-node__icon { color: var(--node-type-rag); }

.exec-node__icon {
  font-size: 14px;
  line-height: 1;
  color: inherit;
  flex-shrink: 0;
}
.exec-node--minor .exec-node__icon { font-size: 12px; }
.indicator-badge--ok .indicator-check-icon {
  font-size: 10px;
  vertical-align: -0.1em;
}

.exec-node__name {
  font-size: 13px;
  font-weight: 600;
  color: var(--panel-text);
}

.exec-node--minor .exec-node__name {
  font-size: 11px;
  font-weight: 500;
  color: var(--panel-muted);
}

.exec-node__indicator {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-left: 4px;
}

.indicator-pulse {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #3b82f6;
  animation: dot-pulse 1s ease-in-out infinite;
}

@keyframes dot-pulse {
  0%, 100% { transform: scale(0.8); opacity: 0.5; }
  50% { transform: scale(1.25); opacity: 1; }
}

.indicator-badge {
  font-size: 10px;
  font-weight: 600;
  padding: 2px 7px;
  border-radius: 4px;
  font-variant-numeric: tabular-nums;
}

.indicator-badge--ok {
  background: #ecfdf5;
  color: #047857;
}

.indicator-badge--fail {
  background: #fef2f2;
  color: #dc2626;
}

.exec-strip__empty {
  color: #94a3b8;
  font-size: 12px;
  padding: 0 12px;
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
  color: #64748b;
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin: 0 0 8px;
}

.exec-report__slowest,
.exec-report__row {
  margin: 4px 0;
  font-size: 13px;
  color: #334155;
}

.exec-report__dur {
  margin-left: 8px;
  font-variant-numeric: tabular-nums;
  color: #0ea5e9;
  font-weight: 600;
}

.exec-report__muted { color: #94a3b8; font-size: 12px; margin: 4px 0; }

.exec-report__hint {
  font-size: 11px;
  color: #94a3b8;
  margin: 6px 0 0;
  line-height: 1.4;
}

.exec-report__score-wrap {
  display: flex;
  align-items: baseline;
  gap: 4px;
  margin: 6px 0;
}

.exec-report__score {
  font-size: 28px;
  font-weight: 800;
  font-variant-numeric: tabular-nums;
}

.exec-report__score--high { color: #10b981; }
.exec-report__score--mid { color: #f59e0b; }
.exec-report__score--low { color: #ef4444; }

.exec-report__score-label {
  font-size: 14px;
  color: #94a3b8;
  font-weight: 500;
}
</style>

<style>
.exec-detail-popover {
  border-radius: 12px !important;
  box-shadow: 0 10px 40px rgba(0, 0, 0, 0.13) !important;
  border: 1px solid #e5e9f0 !important;
  padding: 16px !important;
}

.exec-detail {
  font-family: 'DM Sans', 'Segoe UI', system-ui, sans-serif;
}

.exec-detail__header {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-bottom: 10px;
  border-bottom: 1px solid #f1f5f9;
  margin-bottom: 10px;
}

.exec-detail__icon {
  font-size: 17px;
}

.exec-detail__title {
  flex: 1;
  font-size: 14px;
  font-weight: 700;
  color: #1e293b;
}

.exec-detail__dur {
  font-size: 12px;
  color: #64748b;
  font-variant-numeric: tabular-nums;
  background: #f1f5f9;
  padding: 2px 8px;
  border-radius: 4px;
}

.exec-detail__card-wrap {
  max-height: 420px;
  overflow-y: auto;
}

.exec-detail__rollback-row {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px solid #eef1f6;
}

.exec-detail--card-popover .exec-detail__card-wrap :deep(.edp-card) {
  border-radius: 8px;
  box-shadow: none;
}

.exec-detail--card-popover .exec-detail__card-wrap :deep(.edp-card-head) {
  padding: 8px 12px;
  font-size: 12px;
}

.exec-detail--card-popover .exec-detail__card-wrap :deep(.edp-card-body) {
  padding: 10px 12px;
  font-size: 12px;
}

.exec-detail__block {
  margin-bottom: 10px;
}

.exec-detail__label {
  display: block;
  font-size: 11px;
  font-weight: 600;
  color: #64748b;
  letter-spacing: 0.02em;
  margin-bottom: 6px;
}

.exec-detail__content {
  margin: 0;
  padding: 10px 12px;
  background: #f8fafc;
  border: 1px solid #eef2f7;
  border-radius: 8px;
  font-size: 12px;
  line-height: 1.55;
  color: #334155;
  max-height: 140px;
  overflow-y: auto;
  overflow-x: hidden;
  white-space: pre-wrap;
  word-break: break-word;
  overflow-wrap: break-word;
  box-sizing: border-box;
}

.exec-detail__block--error .exec-detail__content {
  background: #fef2f2;
  border-color: #fecaca;
  color: #b91c1c;
}

/* LLM 节点弹层：输入 / 推理链 / 输出（与执行记录一致） */
.exec-detail--llm .exec-detail__llm-prompt { display: flex; flex-direction: column; gap: 8px; }
.exec-detail__prompt-row { display: flex; flex-direction: column; gap: 4px; }
.exec-detail__prompt-tag {
  font-size: 10px; font-weight: 600; color: #64748b; text-transform: uppercase; letter-spacing: 0.04em;
}
.exec-detail__prompt--system .exec-detail__content { background: #f5f3ff; border-color: #ddd6fe; }
.exec-detail__prompt--context .exec-detail__content { background: #eff6ff; border-color: #bfdbfe; }
.exec-detail__prompt--user .exec-detail__content { background: #f0fdf4; border-color: #bbf7d0; }
.exec-detail__content--think { background: #eff6ff; border-left: 4px solid #0ea5e9; }
.exec-detail__content--output { min-height: 40px; }
.exec-detail__meta { margin-top: 6px; font-size: 11px; color: #64748b; }
.exec-detail__muted { color: #94a3b8; font-size: 12px; margin: 0; }
.exec-detail-popover .var-placeholder {
  background: rgba(14, 165, 233, 0.2); padding: 0 4px; border-radius: 4px; border: 1px solid #0ea5e9; font-weight: 500;
}
.exec-detail-popover .markdown-body { font-size: 12px; line-height: 1.5; }
.exec-detail-popover .markdown-body pre,
.exec-detail-popover .markdown-body code { background: var(--markdown-code-bg); border-radius: var(--markdown-code-radius); }
</style>
