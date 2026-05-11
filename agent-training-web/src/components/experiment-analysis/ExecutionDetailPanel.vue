<template>
  <div class="execution-detail-panel">
    <!-- 执行状态页头 -->
    <div class="edp-header">
      <div class="edp-stats">
        <span class="edp-stat">
          <span class="edp-stat-label">任务</span>
          <span class="edp-stat-value edp-task-name" :title="displayTaskName">{{ displayTaskName }}</span>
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
        <!-- 成功时：展示满意/不满意；失败/停止时隐藏（默认即不满意，用失败原因代替） -->
        <template v-if="isSuccess && trace.id">
          <el-button type="primary" link size="small" :disabled="feedbackLoading" @click="$emit('setFeedback', trace.id, 'satisfied')">满意</el-button>
          <el-button type="primary" link size="small" :disabled="feedbackLoading" @click="$emit('setFeedback', trace.id, 'unsatisfied')">不满意</el-button>
        </template>
      </div>
    </div>
    <!-- 渐进式展示：成功且点「不满意」时展示「为什么不满意」；失败/停止时直接展示「失败原因」 -->
    <div v-if="showBadCaseRow" class="edp-bad-case-row">
      <span class="edp-bad-case-label">{{ badCaseRowLabel }}</span>
      <el-select
        :model-value="trace.badCaseTag ?? ''"
        :placeholder="badCaseRowPlaceholder"
        size="small"
        clearable
        class="edp-bad-case-select"
        @update:model-value="onBadCaseTagChange"
      >
        <el-option label="逻辑幻觉" value="logic_hallucination" />
        <el-option label="检索失败" value="retrieval_fail" />
        <el-option label="格式错误" value="format_error" />
        <el-option label="超时" value="timeout" />
        <el-option label="其他" value="other" />
      </el-select>
    </div>

    <el-tabs v-model="activeTab" class="edp-tabs">
      <el-tab-pane label="步骤" name="steps">
        <div class="edp-body">
          <!-- 层级时间轴导航：顶层步骤 + 循环合并为一项 -->
      <nav v-if="timelineItems.length > 0" class="edp-timeline">
        <div
          v-for="(item, idx) in timelineItems"
          :key="idx"
          class="edp-timeline-item"
          :class="{ active: activeNodeIndex === idx, 'edp-timeline-item--loop': item.type === 'loop', 'edp-timeline-item--iteration': item.type === 'iteration' }"
          @click="scrollToNode(idx)"
        >
          <span class="edp-timeline-dot" :class="timelineItemStatusClass(item)" />
          <span class="edp-timeline-title">{{ timelineItemTitle(item) }}</span>
        </div>
      </nav>

      <!-- 节点卡片流：按层级展示，循环为一项（循环卡片 + 各轮子步骤） -->
      <div class="edp-cards">
        <template v-for="(item, idx) in timelineItems" :key="idx">
          <div
            :ref="(el) => setCardRef(el as HTMLElement | null, idx)"
            class="edp-card-section"
            :class="{ 'edp-card-section--loop': item.type === 'loop', 'edp-card-section--iteration': item.type === 'iteration' }"
          >
            <template v-if="item.type === 'step'">
              <ExecutionDetailCard
                :step="item.step"
                :step-index="idx"
                :all-steps="flatStepsForRag"
                :trace="trace"
                :dify-app-mode="difyAppMode"
              />
            </template>
            <template v-else-if="item.type === 'loop'">
              <LoopStepCard :step="item.loopStep" />
              <div v-if="item.rounds.length > 0" class="edp-loop-inner">
                <div class="edp-loop-inner-title">循环内步骤</div>
                <div class="edp-loop-tabs">
                  <button
                    v-for="(r, ri) in item.rounds"
                    :key="ri"
                    type="button"
                    class="edp-loop-tab"
                    :class="{ 'edp-loop-tab--active': getLoopSelectedRound(idx) === ri }"
                    @click="setLoopSelectedRound(idx, ri)"
                  >
                    第 {{ r.roundIndex + 1 }} 轮
                  </button>
                </div>
                <div class="edp-loop-round-content">
                  <template v-for="(innerStep, si) in (item.rounds[getLoopSelectedRound(idx)]?.steps ?? [])" :key="si">
                    <div class="edp-round-card-wrap">
                      <ExecutionDetailCard
                        :step="innerStep"
                        :step-index="si"
                        :all-steps="item.rounds[getLoopSelectedRound(idx)]?.steps ?? []"
                        :trace="trace"
                        :dify-app-mode="difyAppMode"
                      />
                    </div>
                  </template>
                </div>
              </div>
            </template>
            <template v-else-if="item.type === 'iteration'">
              <IterationStepCard :step="item.iterationStep" />
            </template>
          </div>
        </template>
      </div>
        </div>
      </el-tab-pane>
      <el-tab-pane label="节点性能" name="profiler">
        <NodeProfiler :trace="trace" />
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch, nextTick } from 'vue'
import { formatDurationMs, traceStatusLabel } from '@/utils/executionTraceFormat'
import { getSummaryFromParsedLogs, parseNodeStepsHierarchical } from '@/utils/executionTraceParse'
import type { ExecutionTrace, ParsedStep } from '@/api/types'
import type { TimelineItem } from '@/utils/executionTraceParse'
import executionTraceApi from '@/api/executionTraceApi'
import LoopStepCard from './execution-detail-cards/LoopStepCard.vue'
import IterationStepCard from './execution-detail-cards/IterationStepCard.vue'
import ExecutionDetailCard from './ExecutionDetailCard.vue'
import NodeProfiler from './NodeProfiler.vue'

const props = withDefaults(
  defineProps<{
    trace: ExecutionTrace
    /** 任务名称，用于展示替代执行 ID */
    taskName?: string
    feedbackLoading?: boolean
    /** Dify 应用模式（如 advanced-chat），用于判定聊天工作流及 LLM 节点卡片展示分区/平铺 */
    difyAppMode?: string
  }>(),
  { taskName: undefined, feedbackLoading: false, difyAppMode: undefined }
)

const emit = defineEmits<{
  (e: 'fillInputsFromTrace', t: ExecutionTrace): void
  (e: 'setFeedback', traceId: string, feedback: 'satisfied' | 'unsatisfied'): void
  (e: 'setBadCaseTag', traceId: string, badCaseTag: string | null): void
}>()

/** 成功状态：只展示 feedback，点「不满意」后再展示 badCaseTag */
const isSuccess = computed(() => (props.trace?.status || '').toUpperCase() === 'SUCCEEDED')

/** 失败/停止：直接展示失败原因；成功且已选不满意：展示「为什么不满意」 */
const showBadCaseRow = computed(() => {
  const s = (props.trace?.status || '').toUpperCase()
  if (s === 'FAILED' || s === 'STOPPED') return true
  if (s === 'SUCCEEDED' && props.trace?.feedback === 'unsatisfied') return true
  return false
})

const badCaseRowLabel = computed(() =>
  isSuccess.value ? '为什么不满意' : '失败原因'
)
const badCaseRowPlaceholder = computed(() =>
  isSuccess.value ? '选择原因（可选）' : '选择失败原因（可选）'
)

function onBadCaseTagChange(value: string | null) {
  if (!props.trace?.id) return
  emit('setBadCaseTag', props.trace.id, value || null)
}

const activeTab = ref('steps')
const cardRefs = ref<(HTMLElement | null)[]>([])
const activeNodeIndex = ref(0)
/** 时间轴中每个循环项选中的轮次（timeline 索引 -> roundIndex） */
const loopSelectedRoundMap = ref<Record<number, number>>({})

/** 执行快照（从后端 snapshot 表获取） */
const snapshots = ref<Record<string, unknown>[]>([])

async function fetchSnapshots(traceId: string) {
  try {
    snapshots.value = await executionTraceApi.getExecutionSnapshots(traceId)
  } catch {
    snapshots.value = []
  }
}

watch(() => props.trace?.id, (id) => {
  if (id) fetchSnapshots(id)
}, { immediate: true })

function setCardRef(el: HTMLElement | null, idx: number) {
  cardRefs.value[idx] = el
}

function getLoopSelectedRound(timelineIndex: number): number {
  return loopSelectedRoundMap.value[timelineIndex] ?? 0
}

function setLoopSelectedRound(timelineIndex: number, roundIndex: number) {
  loopSelectedRoundMap.value = { ...loopSelectedRoundMap.value, [timelineIndex]: roundIndex }
}

/** 页头展示：优先任务名，不展示具体 ID */
const displayTaskName = computed(() => props.taskName?.trim() || '未知任务')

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

const timelineItems = computed((): TimelineItem[] => {
  // 优先使用 snapshot API 数据，降级用 parsedLogs
  if (snapshots.value.length > 0) {
    const steps: ParsedStep[] = snapshots.value.map((s) => s.snapshotData as ParsedStep)
    return buildTimelineFromSteps(steps)
  }
  return parseNodeStepsHierarchical(props.trace)
})

/** 从步骤数组构建层级时间轴（snapshot 路径复用，与 parseNodeStepsHierarchical 逻辑一致） */
function buildTimelineFromSteps(steps: ParsedStep[]): TimelineItem[] {
  if (steps.length === 0) return []
  const items: TimelineItem[] = []
  let i = 0

  while (i < steps.length) {
    const step = steps[i]
    const loopId = step.loop_id != null ? String(step.loop_id) : undefined
    const iterationId = step.iteration_id != null ? String(step.iteration_id) : (step.execution_metadata as Record<string, unknown>)?.iteration_id != null ? String((step.execution_metadata as Record<string, unknown>).iteration_id) : undefined

    if (loopId) {
      const block: ParsedStep[] = []
      while (i < steps.length) {
        const s = steps[i]
        const inLoop = s.loop_id != null && String(s.loop_id) === loopId
        const isLoopStep = (s.node_type || '').toLowerCase() === 'loop' && s.node_id === loopId
        if (inLoop || isLoopStep) { block.push(s); i++ } else break
      }
      const loopStep = block.find((s) => (s.node_type || '').toLowerCase() === 'loop' && s.node_id === loopId)
      const bodySteps = block.filter((s) => !((s.node_type || '').toLowerCase() === 'loop' && s.node_id === loopId))
      const roundsMap = new Map<number, ParsedStep[]>()
      for (const s of bodySteps) {
        const idx = s.loop_index !== undefined ? Number(s.loop_index) : ((s.execution_metadata as Record<string, unknown>)?.loop_index != null ? Number((s.execution_metadata as Record<string, unknown>).loop_index) : 0)
        const list = roundsMap.get(idx) ?? []; list.push(s); roundsMap.set(idx, list)
      }
      const rounds = Array.from(roundsMap.keys()).sort((a, b) => a - b).map((roundIndex) => ({ roundIndex, steps: roundsMap.get(roundIndex)! }))
      const fallbackLoopStep: ParsedStep = loopStep ?? { ...bodySteps[0], node_id: loopId, node_type: 'loop', title: '循环' }
      items.push({ type: 'loop', loopStep: loopStep ?? fallbackLoopStep, rounds })
      continue
    }

    if (iterationId != null) {
      const block: ParsedStep[] = []
      while (i < steps.length) {
        const s = steps[i]
        const sIterId = s.iteration_id != null ? String(s.iteration_id) : (s.execution_metadata as Record<string, unknown>)?.iteration_id != null ? String((s.execution_metadata as Record<string, unknown>).iteration_id) : undefined
        const isIterStep = (s.node_type || '').toLowerCase() === 'iteration' && s.node_id === iterationId
        if (sIterId === iterationId || isIterStep) { block.push(s); i++ } else break
      }
      const iterationStep = block.find((s) => (s.node_type || '').toLowerCase() === 'iteration' && s.node_id === iterationId)
      const bodySteps = block.filter((s) => !((s.node_type || '').toLowerCase() === 'iteration' && s.node_id === iterationId))
      const roundsMap = new Map<number, ParsedStep[]>()
      for (const s of bodySteps) {
        const idx = s.iteration_index !== undefined ? Number(s.iteration_index) : ((s.execution_metadata as Record<string, unknown>)?.iteration_index != null ? Number((s.execution_metadata as Record<string, unknown>).iteration_index) : 0)
        const list = roundsMap.get(idx) ?? []; list.push(s); roundsMap.set(idx, list)
      }
      const rounds = Array.from(roundsMap.keys()).sort((a, b) => a - b).map((roundIndex) => ({ roundIndex, steps: roundsMap.get(roundIndex)! }))
      const fallbackIterationStep: ParsedStep = iterationStep ?? { ...bodySteps[0], node_id: iterationId, node_type: 'iteration', title: '迭代' }
      items.push({ type: 'iteration', iterationStep: iterationStep ?? fallbackIterationStep, rounds })
      continue
    }

    items.push({ type: 'step', step })
    i++
  }

  return items
}

/** 扁平步骤列表（用于 RagStepCard 的 all-steps 等） */
const flatStepsForRag = computed(() => {
  const out: ParsedStep[] = []
  for (const item of timelineItems.value) {
    if (item.type === 'step') out.push(item.step)
    else if (item.type === 'loop') {
      out.push(item.loopStep)
      for (const r of item.rounds) out.push(...r.steps)
    } else {
      out.push(item.iterationStep)
      for (const r of item.rounds) out.push(...r.steps)
    }
  }
  return out
})

function timelineItemTitle(item: TimelineItem): string {
  if (item.type === 'step') return stepTitle(item.step)
  const n = item.rounds.length
  if (item.type === 'loop') return `${item.loopStep.title || '循环'} (${n} 轮)`
  return `${item.iterationStep.title || '迭代'} (${n} 轮)`
}

function stepTitle(step: ParsedStep): string {
  return step.title || step.node_type || step.node_id || '节点'
}

function timelineItemStatusClass(item: TimelineItem): string {
  const step = item.type === 'step' ? item.step : item.type === 'loop' ? item.loopStep : item.iterationStep
  const s = (step.status || '').toLowerCase()
  if (s === 'succeeded' || s === 'success') return 'edp-dot--success'
  if (s === 'failed' || s === 'error') return 'edp-dot--failed'
  return 'edp-dot--default'
}

function scrollToNode(idx: number) {
  activeNodeIndex.value = idx
  nextTick(() => {
    const el = cardRefs.value[idx]
    if (!el) return
    const cardsContainer = el.closest('.edp-cards')
    if (cardsContainer) {
      cardsContainer.scrollTo({
        top: (el as HTMLElement).offsetTop - (cardsContainer as HTMLElement).offsetTop + cardsContainer.scrollTop - 14,
        behavior: 'smooth'
      })
    }
  })
}

watch(timelineItems, () => { activeNodeIndex.value = 0 })
watch(() => props.trace?.id, () => { loopSelectedRoundMap.value = {} })
</script>

<style scoped>
/* 实训系统风格：暖色中性 + 深青绿强调，与 StudentLayout / 实验进展一致 */
.execution-detail-panel {
  --edp-bg: var(--panel-bg, #f5f2ed);
  --edp-surface: var(--panel-surface, #fdfcfa);
  --edp-border: var(--panel-border, #e8e4dd);
  --edp-text: var(--panel-text, #1c1917);
  --edp-muted: var(--panel-muted, #57534e);
  --edp-accent: var(--panel-accent, #0d5c54);
  --edp-accent-light: var(--panel-accent-light, rgba(13, 92, 84, 0.12));
  --edp-hover: var(--panel-hover, #ebe7e0);
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: var(--edp-bg);
}

.edp-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  padding: 12px 16px;
  border-bottom: 1px solid var(--edp-border);
  background: var(--edp-surface);
  border-left: 3px solid var(--edp-accent);
}

.edp-stats {
  display: flex;
  align-items: center;
  gap: 18px;
  flex-wrap: wrap;
}

.edp-stat {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.edp-stat-label {
  font-size: 10px;
  font-weight: 600;
  color: var(--edp-muted);
  text-transform: uppercase;
  letter-spacing: 0.04em;
}

.edp-stat-value {
  font-size: 13px;
  font-variant-numeric: tabular-nums;
  color: var(--edp-text);
}

.edp-task-name {
  font-weight: 500;
  max-width: 200px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.edp-status-tag {
  margin-top: 2px;
}

.edp-actions {
  display: flex;
  gap: 6px;
}

.edp-bad-case-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 16px;
  background: var(--edp-surface);
  border-bottom: 1px solid var(--edp-border);
}
.edp-bad-case-label { font-size: 12px; color: var(--edp-muted); }
.edp-bad-case-select { min-width: 140px; }

.edp-tabs {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.edp-tabs :deep(.el-tabs__header) {
  margin: 0 16px;
  border-bottom: 1px solid var(--edp-border);
}

.edp-tabs :deep(.el-tabs__item) {
  font-size: 13px;
  color: var(--edp-muted);
}

.edp-tabs :deep(.el-tabs__item.is-active) {
  color: var(--edp-accent);
  font-weight: 600;
}

.edp-tabs :deep(.el-tabs__active-bar) {
  background: var(--edp-accent);
}

.edp-tabs :deep(.el-tabs__content) {
  flex: 1;
  overflow: hidden;
  min-height: 0;
}

.edp-tabs :deep(.el-tabs__body) {
  height: 100%;
}

.edp-tabs :deep(.el-tab-pane) {
  height: 100%;
  display: flex;
  flex-direction: column;
  min-height: 0;
}

.edp-body {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: 160px 1fr;
  grid-template-rows: 1fr;
  gap: 0;
  overflow: hidden;
  height: 100%;
}

/* 左侧步骤列表：独立滚动，不与右侧联动 */
.edp-timeline {
  padding: 10px 8px;
  overflow-y: auto;
  overflow-x: hidden;
  min-height: 0;
  border-right: 1px solid var(--edp-border);
  background: var(--edp-surface);
}

.edp-timeline-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  cursor: pointer;
  border-radius: 8px;
  font-size: 12px;
  margin-bottom: 2px;
  transition: background 0.15s ease;
}

.edp-timeline-item:hover {
  background: var(--edp-hover);
}

.edp-timeline-item.active {
  background: var(--edp-accent-light);
}

.edp-timeline-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.edp-dot--success {
  background: var(--edp-accent);
}

.edp-dot--failed {
  background: var(--status-fail-color);
}

.edp-dot--default {
  background: var(--edp-muted);
}

.edp-timeline-title {
  color: var(--edp-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 右侧详情：独立滚动，点击左侧时仅此区域滚动跳转 */
.edp-cards {
  overflow-y: auto;
  overflow-x: hidden;
  min-height: 0;
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 14px;
  background: var(--edp-bg);
}

.edp-card-section {
  scroll-margin-top: 14px;
}

.edp-card-section--loop {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.edp-loop-inner {
  margin-top: 6px;
  padding-top: 14px;
  border-top: 1px dashed var(--edp-border);
}

.edp-loop-inner-title {
  font-size: 11px;
  font-weight: 600;
  color: var(--edp-muted);
  text-transform: uppercase;
  letter-spacing: 0.04em;
  margin-bottom: 10px;
}

.edp-loop-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 12px;
}

.edp-loop-tab {
  padding: 6px 12px;
  font-size: 12px;
  font-weight: 500;
  color: var(--edp-muted);
  background: var(--edp-surface);
  border: 1px solid var(--edp-border);
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.15s ease, border-color 0.15s ease, color 0.15s ease;
}

.edp-loop-tab:hover {
  background: var(--edp-hover);
  color: var(--edp-text);
}

.edp-loop-tab--active {
  background: var(--edp-accent);
  border-color: var(--edp-accent);
  color: #fff;
}

.edp-loop-round-content {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.edp-round-card-wrap {
  margin-left: 0;
}

.edp-timeline-item--loop .edp-timeline-title {
  font-weight: 500;
}
</style>
