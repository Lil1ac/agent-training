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
          <span class="edp-status-tag" :class="'edp-status-tag--' + statusTagType">{{ statusLabel }}</span>
        </span>
      </div>

    </div>
    <el-tabs v-model="activeTab" class="edp-tabs">
      <el-tab-pane label="步骤" name="steps">
        <div v-if="timelineItems.length" class="edp-body">
          <!-- 层级时间轴导航：顶层步骤 + 循环合并为一项 -->
      <nav v-if="timelineItems.length > 0" class="edp-timeline" aria-label="执行步骤">
        <button type="button"
          v-for="(item, idx) in timelineItems"
          :key="idx"
          class="edp-timeline-item"
          :class="{ active: activeNodeIndex === idx, 'edp-timeline-item--loop': item.type === 'loop', 'edp-timeline-item--iteration': item.type === 'iteration' }"
          :aria-current="activeNodeIndex === idx ? 'step' : undefined"
          @click="scrollToNode(idx)"
        >
          <span class="edp-timeline-dot" :class="timelineItemStatusClass(item)">{{ idx + 1 }}</span>
          <span class="edp-timeline-title">{{ timelineItemTitle(item) }}</span>
        </button>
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
            <template v-else>
              <LoopStepCard v-if="item.type === 'loop'" :step="item.loopStep" />
              <IterationStepCard v-else :step="item.iterationStep" />
              <div v-if="item.rounds.length > 0" class="edp-loop-inner">
                <div class="edp-loop-inner-title">{{ item.type === 'loop' ? '循环内步骤' : '迭代内步骤' }}</div>
                <div class="edp-loop-tabs">
                  <button
                    v-for="(r, ri) in item.rounds"
                    :key="ri"
                    type="button"
                    class="edp-loop-tab"
                    :aria-pressed="getSelectedRound(idx) === ri"
                    :class="{ 'edp-loop-tab--active': getSelectedRound(idx) === ri }"
                    @click="setSelectedRound(idx, ri)"
                  >
                    第 {{ r.roundIndex + 1 }} 轮
                  </button>
                </div>
                <div class="edp-loop-round-content">
                  <template v-for="(innerStep, si) in (item.rounds[getSelectedRound(idx)]?.steps ?? [])" :key="si">
                    <div class="edp-round-card-wrap">
                      <ExecutionDetailCard
                        :step="innerStep"
                        :step-index="si"
                        :all-steps="item.rounds[getSelectedRound(idx)]?.steps ?? []"
                        :trace="trace"
                        :dify-app-mode="difyAppMode"
                      />
                    </div>
                  </template>
                </div>
              </div>
            </template>
          </div>
        </template>
      </div>
        </div>
        <el-empty v-else-if="!loadingSnapshots" description="暂无节点轨迹" :image-size="84" />
      </el-tab-pane>
      <el-tab-pane label="节点性能" name="profiler">
        <NodeProfiler :trace="trace" />
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch, nextTick } from 'vue'
import { formatDurationMs, traceStatusLabel, getStatusTagType } from '@/utils/executionTraceFormat'
import { buildTimelineFromSteps, getSummaryFromParsedLogs, parseNodeStepsHierarchical } from '@/utils/executionTraceParse'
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
    /** Dify 应用模式（如 advanced-chat），用于判定聊天工作流及 LLM 节点卡片展示分区/平铺 */
    difyAppMode?: string
    /** 待投递的交卷轨迹尚无可供 Execution 查询的节点快照。 */
    fetchMissingSnapshots?: boolean
  }>(),
  { fetchMissingSnapshots: true }
)

const activeTab = ref('steps')
const cardRefs = ref<(HTMLElement | null)[]>([])
const activeNodeIndex = ref(0)
/** 时间轴中每个循环项选中的轮次（timeline 索引 -> roundIndex） */
const selectedRoundMap = ref<Record<number, number>>({})

/** 执行快照（从后端 snapshot 表获取） */
const snapshots = ref<Record<string, unknown>[]>([])
const loadingSnapshots = ref(false)
let snapshotRequestSequence = 0

function setCardRef(el: HTMLElement | null, idx: number) {
  cardRefs.value[idx] = el
}

function getSelectedRound(timelineIndex: number): number {
  return selectedRoundMap.value[timelineIndex] ?? 0
}

function setSelectedRound(timelineIndex: number, roundIndex: number) {
  selectedRoundMap.value = { ...selectedRoundMap.value, [timelineIndex]: roundIndex }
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

const statusTagType = computed(() => getStatusTagType(props.trace.status))

// 原始审计日志保留事件顺序。引擎可能为多个节点返回相同 index，
// 同批落库快照的 createdAt 也相同，按这两个字段排序会把结束节点放到前面。
const orderedTimeline = computed(() => parseNodeStepsHierarchical(props.trace))

watch([() => props.trace.id, () => props.fetchMissingSnapshots, orderedTimeline], async ([id, fetchMissing, timeline]) => {
  const requestSequence = ++snapshotRequestSequence
  snapshots.value = []
  loadingSnapshots.value = Boolean(id && fetchMissing && !timeline.length)
  if (!loadingSnapshots.value) return

  try {
    const result = await executionTraceApi.getExecutionSnapshots(id)
    // 快速切换记录时，旧请求即使后返回，也不能覆盖当前记录的详情。
    if (requestSequence === snapshotRequestSequence) snapshots.value = result
  } catch {
    if (requestSequence === snapshotRequestSequence) snapshots.value = []
  } finally {
    if (requestSequence === snapshotRequestSequence) loadingSnapshots.value = false
  }
}, { immediate: true })

const timelineItems = computed((): TimelineItem[] => {
  if (orderedTimeline.value.length > 0) return orderedTimeline.value
  // 兼容仅有快照、缺少原始节点事件的历史记录。
  if (snapshots.value.length > 0) {
    const steps: ParsedStep[] = snapshots.value.map((s) => s.snapshotData as ParsedStep)
    return buildTimelineFromSteps(steps)
  }
  return []
})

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
        top: el.getBoundingClientRect().top - cardsContainer.getBoundingClientRect().top + cardsContainer.scrollTop - 14,
        behavior: 'smooth'
      })
    }
  })
}

watch(timelineItems, () => { activeNodeIndex.value = 0 })
watch(() => props.trace?.id, () => { selectedRoundMap.value = {} })
</script>

<style scoped>
/* 实训系统风格：暖色中性 + 深青绿强调，与 StudentLayout / 实验进展一致 */
.execution-detail-panel {
  container: trace-detail / inline-size;
  --edp-bg: var(--panel-bg);
  --edp-surface: var(--panel-surface);
  --edp-border: var(--panel-border);
  --edp-text: var(--panel-text);
  --edp-muted: var(--panel-muted);
  --edp-accent: var(--panel-accent);
  --edp-accent-light: var(--panel-accent-light);
  --edp-hover: var(--panel-hover);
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

}

.edp-stats {
  display: flex;
  align-items: center;
  width: 100%;
  gap: 12px 24px;
  flex-wrap: wrap;
}

.edp-stat {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.edp-stat:first-child { flex: 1; min-width: 110px; }
.edp-stat-label {
  font-size: 12px;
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
  font-size: 16px;
  font-weight: 650;
  max-width: 200px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.edp-status-tag {
  align-self: flex-start; white-space: nowrap; padding: 2px 7px; border-radius: 5px; font-size: 12px;
  background: var(--status-default-bg); color: var(--student-muted);
}
.edp-status-tag--success { color: var(--status-success-color); background: var(--status-success-bg); }
.edp-status-tag--danger { color: var(--status-fail-color); background: var(--status-fail-bg); }
.edp-status-tag--primary { color: var(--status-running-color); background: var(--status-running-bg); }

.edp-actions {
  display: flex;
  gap: 6px;
}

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
  grid-template-columns: clamp(106px, 13vw, 150px) minmax(0, 1fr);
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
  width: 100%; border: 0; background: transparent; color: var(--student-text); font: inherit; text-align: start;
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
  display: grid; place-items: center; width: 22px; height: 22px; border-radius: 6px; flex: none;
  background: var(--status-default-bg); color: var(--student-muted); font-size: 11px; font-variant-numeric: tabular-nums;
}
.edp-dot--success { background: var(--status-success-bg); color: var(--status-success-color); }
.edp-dot--failed { background: var(--status-fail-bg); color: var(--status-fail-color); }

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
  color: var(--el-color-white);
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
@container trace-detail (max-width: 520px) {
  .edp-header { padding: 10px 12px; }
  .edp-stats { display: grid; grid-template-columns: minmax(0, 1fr) auto auto; gap: 6px 14px; }
  .edp-stat:first-child { grid-column: span 2; }
  .edp-stat:last-child { grid-row: 1; grid-column: 3; align-items: end; }
  .edp-stat:last-child .edp-stat-label { display: none; }
  .edp-stat:nth-child(2), .edp-stat:nth-child(3) { flex-direction: row; align-items: baseline; gap: 5px; }
  .edp-body { grid-template-columns: minmax(0, 1fr); grid-template-rows: auto minmax(0, 1fr); }
  .edp-timeline { display: flex; overflow-x: auto; padding: 5px; border: 0; border-bottom: 1px solid var(--student-border); }
  .edp-timeline-item { width: auto; flex: none; max-width: 155px; padding: 5px 7px; }
  .edp-cards { padding: 8px; }
}
</style>
