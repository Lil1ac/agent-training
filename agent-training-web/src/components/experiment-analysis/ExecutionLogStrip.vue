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
          v-if="flowStateLabel === '完成' && displayItems.length > 0"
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
      <template v-for="(item, idx) in displayItems" :key="getStripItemKey(item)">
        <div v-if="idx > 0" class="exec-connector" :class="connectorClassForItem(displayItems[idx - 1])">
          <span class="exec-connector__line" />
          <span v-if="props.pausedAtNodeId && getStripItemNodeId(displayItems[idx - 1]) === props.pausedAtNodeId" class="exec-connector__waiting-label">等待确认</span>
          <svg class="exec-connector__arrow" viewBox="0 0 8 10" fill="currentColor">
            <path d="M0 0L8 5L0 10z" />
          </svg>
        </div>

        <!-- 普通节点 -->
        <el-popover
          v-if="item.type === 'node'"
          trigger="click"
          placement="top"
          :width="460"
          :offset="8"
          popper-class="exec-detail-popover"
        >
          <template #reference>
            <div
              class="exec-node"
              :class="nodeClasses(item.node)"
              @click="emitNodeClick(item.node)"
            >
              <el-icon class="exec-node__icon"><component :is="nodeIconComponent(item.node)" /></el-icon>
              <span class="exec-node__name">{{ nodeName(item.node) }}</span>
              <span class="exec-node__indicator">
                <span v-if="item.node.event === 'node_started' || item.node.event === 'loop_started'" class="indicator-pulse" />
                <template v-else-if="isNodeFailed(item.node)">
                  <span class="indicator-badge indicator-badge--fail">失败</span>
                </template>
                <template v-else>
                  <span class="indicator-badge indicator-badge--ok">
                    <el-icon v-if="!formatDurationSeconds(item.node.elapsed_time)" class="indicator-check-icon"><Check /></el-icon>
                    <template v-else>{{ formatDurationSeconds(item.node.elapsed_time) }}</template>
                  </span>
                </template>
              </span>
            </div>
          </template>
          <div class="exec-detail exec-detail--card-popover">
            <div class="exec-detail__card-wrap">
              <RagStepCard
                v-if="isRagNode(item.node)"
                :step="nodeToStep(item.node)"
                :step-index="0"
                :all-steps="[nodeToStep(item.node)]"
              />
              <AgentStepCard v-else-if="isAgentNode(item.node)" :step="nodeToStep(item.node)" />
              <LlmStepCard
                v-else-if="isLlmNode(item.node)"
                :step="nodeToStep(item.node)"
                :trace="nodeTrace(item.node) as import('@/api/types').ExecutionTrace"
                :dify-app-mode="props.difyAppMode"
              />
              <StartStepCard v-else-if="(item.node.nodeType || '').toLowerCase() === 'start'" :step="nodeToStep(item.node)" />
              <EndStepCard v-else-if="(item.node.nodeType || '').toLowerCase() === 'end'" :step="nodeToStep(item.node)" />
              <LoopStepCard v-else-if="(item.node.nodeType || '').toLowerCase() === 'loop'" :step="nodeToStep(item.node)" />
              <CodeStepCard
                v-else-if="isCodeStep(nodeToStep(item.node))"
                :step="nodeToStep(item.node)"
                :trace="trace"
                :node-config="(nodeConfigByNodeId && item.node.nodeId) ? nodeConfigByNodeId[item.node.nodeId] : undefined"
              />
              <AssignerStepCard v-else-if="isAssignerStep(nodeToStep(item.node))" :step="nodeToStep(item.node)" />
              <VariableAggregatorStepCard v-else-if="isVariableAggregatorStep(nodeToStep(item.node))" :step="nodeToStep(item.node)" />
              <HttpRequestStepCard v-else-if="isHttpRequestStep(nodeToStep(item.node))" :step="nodeToStep(item.node)" />
              <IfElseStepCard v-else-if="isIfElseStep(nodeToStep(item.node))" :step="nodeToStep(item.node)" />
              <QuestionClassifierStepCard v-else-if="isQuestionClassifierStep(nodeToStep(item.node))" :step="nodeToStep(item.node)" />
              <ToolStepCard v-else-if="isToolStep(nodeToStep(item.node))" :step="nodeToStep(item.node)" />
              <ParameterExtractorStepCard v-else-if="isParameterExtractorStep(nodeToStep(item.node))" :step="nodeToStep(item.node)" />
              <DocumentExtractorStepCard v-else-if="isDocumentExtractorStep(nodeToStep(item.node))" :step="nodeToStep(item.node)" />
              <ListOperatorStepCard v-else-if="isListOperatorStep(nodeToStep(item.node))" :step="nodeToStep(item.node)" />
              <IterationStepCard v-else-if="isIterationStep(nodeToStep(item.node))" :step="nodeToStep(item.node)" />
              <AnswerStepCard v-else-if="isAnswerStep(nodeToStep(item.node))" :step="nodeToStep(item.node)" />
              <GenericStepCard v-else :step="nodeToStep(item.node)" :step-index="0" />
            </div>
            <div v-if="props.traceId && props.showRollback !== false && isNodeDone(item.node)" class="exec-detail__rollback-row">
              <el-button type="primary" size="small" link @click="emit('rollback-to-node', item.node.nodeId)">回溯到此</el-button>
            </div>
          </div>
        </el-popover>

        <!-- 循环合并项 -->
        <el-popover
          v-else-if="item.type === 'loop'"
          trigger="click"
          placement="top"
          :width="460"
          :offset="8"
          popper-class="exec-detail-popover"
        >
          <template #reference>
            <div
              class="exec-node exec-node--loop"
              :class="{
                'exec-node--running': item.isRunning,
                'exec-node--success': isStripItemDone(item),
                'exec-node--fail': isStripItemFailed(item),
                'exec-node--active': props.activeNodeId === item.loopId
              }"
              @click="emit('node-click', item.loopId)"
            >
              <el-icon class="exec-node__icon"><RefreshRight /></el-icon>
              <span class="exec-node__name">{{ loopItemTitle(item) }}</span>
              <span class="exec-node__indicator">
                <span v-if="item.isRunning" class="indicator-pulse" />
                <template v-else-if="isStripItemFailed(item)">
                  <span class="indicator-badge indicator-badge--fail">失败</span>
                </template>
                <template v-else>
                  <span class="indicator-badge indicator-badge--ok">
                    <el-icon v-if="!item.loopStep?.elapsed_time" class="indicator-check-icon"><Check /></el-icon>
                    <template v-else>{{ formatDurationSeconds(item.loopStep!.elapsed_time) }}</template>
                  </span>
                </template>
              </span>
            </div>
          </template>
          <div class="exec-detail exec-detail--card-popover exec-detail--loop-popover">
            <div class="exec-detail__card-wrap">
              <LoopStepCard :step="stripItemLoopStepForCard(item)" />
            </div>
            <div v-if="item.rounds.length > 0" class="exec-detail__loop-inner">
              <div class="exec-detail__loop-inner-title">循环内步骤</div>
              <div class="exec-detail__loop-tabs">
                <button
                  v-for="(_, ri) in item.rounds"
                  :key="ri"
                  type="button"
                  class="exec-detail__loop-tab"
                  :class="{ 'exec-detail__loop-tab--active': getLoopSelectedRound(item.loopId) === ri }"
                  @click="setLoopSelectedRound(item.loopId, ri)"
                >
                  第 {{ ri + 1 }} 轮
                </button>
              </div>
              <div class="exec-detail__loop-round-content">
                <template v-for="(innerNode, si) in (item.rounds[getLoopSelectedRound(item.loopId)] ?? [])" :key="si">
                  <div class="exec-detail__round-card-wrap exec-detail__round-card-wrap--inner-step">
                    <ExecutionDetailCard
                      :step="nodeToStep(innerNode)"
                      :step-index="si"
                      :all-steps="(item.rounds[getLoopSelectedRound(item.loopId)] ?? []).map(nodeToStep)"
                      :trace="nodeTrace(innerNode) as import('@/api/types').ExecutionTrace"
                      :node-config-by-node-id="nodeConfigByNodeId"
                      :dify-app-mode="props.difyAppMode"
                    />
                  </div>
                </template>
              </div>
            </div>
            <div v-if="props.traceId && props.showRollback !== false && isStripItemDone(item)" class="exec-detail__rollback-row">
              <el-button type="primary" size="small" link @click="emit('rollback-to-node', item.loopId)">回溯到此</el-button>
            </div>
          </div>
        </el-popover>

        <!-- 迭代合并项 -->
        <el-popover
          v-else-if="item.type === 'iteration'"
          trigger="click"
          placement="top"
          :width="460"
          :offset="8"
          popper-class="exec-detail-popover"
        >
          <template #reference>
            <div
              class="exec-node exec-node--loop exec-node--iteration"
              :class="{
                'exec-node--running': item.isRunning,
                'exec-node--success': isStripItemDone(item),
                'exec-node--fail': isStripItemFailed(item),
                'exec-node--active': props.activeNodeId === item.iterationId
              }"
              @click="emit('node-click', item.iterationId)"
            >
              <el-icon class="exec-node__icon"><RefreshRight /></el-icon>
              <span class="exec-node__name">{{ iterationItemTitle(item) }}</span>
              <span class="exec-node__indicator">
                <span v-if="item.isRunning" class="indicator-pulse" />
                <template v-else-if="isStripItemFailed(item)">
                  <span class="indicator-badge indicator-badge--fail">失败</span>
                </template>
                <template v-else>
                  <span class="indicator-badge indicator-badge--ok">
                    <el-icon v-if="!item.iterationStep?.elapsed_time" class="indicator-check-icon"><Check /></el-icon>
                    <template v-else>{{ formatDurationSeconds(item.iterationStep!.elapsed_time) }}</template>
                  </span>
                </template>
              </span>
            </div>
          </template>
          <div class="exec-detail exec-detail--card-popover exec-detail--loop-popover">
            <div class="exec-detail__card-wrap">
              <IterationStepCard :step="stripItemIterationStepForCard(item)" />
            </div>
            <div v-if="item.rounds.length > 0" class="exec-detail__loop-inner">
              <div class="exec-detail__loop-inner-title">迭代内步骤</div>
              <div class="exec-detail__loop-tabs">
                <button
                  v-for="(_, ri) in item.rounds"
                  :key="ri"
                  type="button"
                  class="exec-detail__loop-tab"
                  :class="{ 'exec-detail__loop-tab--active': getIterationSelectedRound(item.iterationId) === ri }"
                  @click="setIterationSelectedRound(item.iterationId, ri)"
                >
                  第 {{ ri + 1 }} 轮
                </button>
              </div>
              <div class="exec-detail__loop-round-content">
                <template v-for="(innerNode, si) in (item.rounds[getIterationSelectedRound(item.iterationId)] ?? [])" :key="si">
                  <div class="exec-detail__round-card-wrap exec-detail__round-card-wrap--inner-step">
                    <ExecutionDetailCard
                      :step="nodeToStep(innerNode)"
                      :step-index="si"
                      :all-steps="(item.rounds[getIterationSelectedRound(item.iterationId)] ?? []).map(nodeToStep)"
                      :trace="nodeTrace(innerNode) as import('@/api/types').ExecutionTrace"
                      :node-config-by-node-id="nodeConfigByNodeId"
                      :dify-app-mode="props.difyAppMode"
                    />
                  </div>
                </template>
              </div>
            </div>
            <div v-if="props.traceId && props.showRollback !== false && isStripItemDone(item)" class="exec-detail__rollback-row">
              <el-button type="primary" size="small" link @click="emit('rollback-to-node', item.iterationId)">回溯到此</el-button>
            </div>
          </div>
        </el-popover>
      </template>

      <div v-if="displayItems.length === 0" class="exec-strip__empty">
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
  Check,
  RefreshRight
} from '@element-plus/icons-vue'
import type { Component } from 'vue'
import { formatDurationSeconds } from '@/utils/executionTraceFormat'
import type { MergedNode, ParsedStep } from '@/api/types'
import { isRagStep } from '@/composables/useRagStep'
import {
  isLlmStep,
  isCodeStep,
  isAssignerStep,
  isVariableAggregatorStep,
  isHttpRequestStep,
  isIfElseStep,
  isQuestionClassifierStep,
  isToolStep,
  isParameterExtractorStep,
  isDocumentExtractorStep,
  isListOperatorStep,
  isIterationStep,
  isAnswerStep
} from './execution-detail-cards/shared'
import RagStepCard from './execution-detail-cards/RagStepCard.vue'
import AgentStepCard from './execution-detail-cards/AgentStepCard.vue'
import LlmStepCard from './execution-detail-cards/LlmStepCard.vue'
import StartStepCard from './execution-detail-cards/StartStepCard.vue'
import EndStepCard from './execution-detail-cards/EndStepCard.vue'
import LoopStepCard from './execution-detail-cards/LoopStepCard.vue'
import CodeStepCard from './execution-detail-cards/CodeStepCard.vue'
import AssignerStepCard from './execution-detail-cards/AssignerStepCard.vue'
import VariableAggregatorStepCard from './execution-detail-cards/VariableAggregatorStepCard.vue'
import HttpRequestStepCard from './execution-detail-cards/HttpRequestStepCard.vue'
import IfElseStepCard from './execution-detail-cards/IfElseStepCard.vue'
import QuestionClassifierStepCard from './execution-detail-cards/QuestionClassifierStepCard.vue'
import ToolStepCard from './execution-detail-cards/ToolStepCard.vue'
import ParameterExtractorStepCard from './execution-detail-cards/ParameterExtractorStepCard.vue'
import DocumentExtractorStepCard from './execution-detail-cards/DocumentExtractorStepCard.vue'
import ListOperatorStepCard from './execution-detail-cards/ListOperatorStepCard.vue'
import IterationStepCard from './execution-detail-cards/IterationStepCard.vue'
import AnswerStepCard from './execution-detail-cards/AnswerStepCard.vue'
import GenericStepCard from './execution-detail-cards/GenericStepCard.vue'
import ExecutionDetailCard from './ExecutionDetailCard.vue'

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
    /** 为 false 时隐藏「回溯到此」按钮（标准演练回溯功能已关闭时使用） */
    showRollback?: boolean
    /** 执行记录（含 inputs）：代码节点需从 trace.inputs 取代码，SSE 不返回 */
    trace?: import('@/api/types').ExecutionTrace | null
    /** 按 nodeId 的代码节点配置（画布节点 data），用于展示代码，SSE 不返回代码时从此取 */
    nodeConfigByNodeId?: Record<string, { code?: string; code_language?: string }>
    /** Dify 应用模式（由工作台传入，如 advanced-chat） */
    difyAppMode?: string
  }>(),
  { logEntries: () => [], activeNodeId: null, pausedAtNodeId: null, traceId: null, showRollback: true, trace: null, nodeConfigByNodeId: undefined, difyAppMode: undefined }
)

const emit = defineEmits<{
  (e: 'node-click', nodeId: string): void
  (e: 'rollback-to-node', nodeId: string): void
}>()

const trackEl = ref<HTMLElement | null>(null)
const reportModalVisible = ref(false)
/** 每个循环在 popover 中选中的轮次（loopId -> roundIndex） */
const loopSelectedRoundMap = ref<Record<string, number>>({})
/** 每个迭代在 popover 中选中的轮次（iterationId -> roundIndex） */
const iterationSelectedRoundMap = ref<Record<string, number>>({})

function getLoopSelectedRound(loopId: string): number {
  return loopSelectedRoundMap.value[loopId] ?? 0
}

function setLoopSelectedRound(loopId: string, roundIndex: number) {
  loopSelectedRoundMap.value = { ...loopSelectedRoundMap.value, [loopId]: roundIndex }
}

function getIterationSelectedRound(iterationId: string): number {
  return iterationSelectedRoundMap.value[iterationId] ?? 0
}

function setIterationSelectedRound(iterationId: string, roundIndex: number) {
  iterationSelectedRoundMap.value = { ...iterationSelectedRoundMap.value, [iterationId]: roundIndex }
}

/** 生成执行流条目的唯一 key：同节点在循环/迭代不同轮次为不同条目；循环内 node_started 用 r，node_finished 用具体轮次；迭代同理。可传入 overrideIterIndex 以支持缺失时自动分配轮次。 */
function stepKey(step: Record<string, unknown>, overrideIterIndex?: number): string {
  const nodeId = String(step.node_id ?? '')
  const loopId = step.loop_id != null ? String(step.loop_id) : ''
  const loopIndex = step.loop_index !== undefined ? step.loop_index : (step.execution_metadata as Record<string, unknown>)?.loop_index
  if (loopId) {
    const idx = loopIndex !== undefined ? String(loopIndex) : (step.event === 'node_started' || step.event === 'loop_started' ? 'r' : 'r')
    return `${nodeId}_L_${loopId}_${idx}`
  }
  const iterId = step.iteration_id != null ? String(step.iteration_id) : (step.execution_metadata as Record<string, unknown>)?.iteration_id != null ? String((step.execution_metadata as Record<string, unknown>).iteration_id) : ''
  const iterIndex = overrideIterIndex !== undefined ? overrideIterIndex : (step.iteration_index !== undefined ? step.iteration_index : (step.execution_metadata as Record<string, unknown>)?.iteration_index)
  if (iterId) {
    const idx = iterIndex !== undefined ? String(iterIndex) : (step.event === 'node_started' ? 'r' : 'r')
    return `${nodeId}_I_${iterId}_${idx}`
  }
  return nodeId
}

const mergedNodes = computed<MergedNode[]>(() => {
  const map = new Map<string, MergedNode>()
  const order: string[] = []
  /** 迭代步骤缺少 iteration_index 时，按 (nodeId, iterId) 出现顺序自动分配轮次，避免多轮被合并成一轮 */
  const iterIndexAuto = new Map<string, number>()
  /** 每个迭代已见的最大 iteration_index，用于为 node_started 推断当前轮，使执行流标题能实时显示「第 X 轮」 */
  const lastSeenIterIndexByIterId = new Map<string, number>()
  /** 按事件顺序推断迭代 body：在 iteration_started 与迭代容器 node_finished 之间的步骤视为该迭代内部（与循环一致，避免运行完成后多出独立节点） */
  let currentIterationId: string | null = null

  for (const entry of props.logEntries) {
    if (entry.type !== 'step') continue
    const step = entry.step
    const nodeId = String(step.node_id ?? '')
    if (!nodeId) continue

    const loopId = step.loop_id != null ? String(step.loop_id) : undefined
    const loopIndex = step.loop_index !== undefined ? Number(step.loop_index) : (step.execution_metadata as Record<string, unknown>)?.loop_index != null ? Number((step.execution_metadata as Record<string, unknown>).loop_index) : undefined
    const loopRound = step.loop_round != null ? Number(step.loop_round) : (step.outputs as Record<string, unknown>)?.loop_round != null ? Number((step.outputs as Record<string, unknown>).loop_round) : undefined
    const execMeta = step.execution_metadata as Record<string, unknown> | undefined
    let iterId = step.iteration_id != null ? String(step.iteration_id) : (execMeta?.iteration_id != null ? String(execMeta.iteration_id) : undefined)
    // 无 iteration_id 时：若当前处于某次迭代区间内且本步不是迭代容器本身，则推断为该迭代的 body
    const stepNodeType = String(step.node_type ?? '').toLowerCase()
    const isIterationStart = step.event === 'iteration_started' || (step.event === 'node_started' && stepNodeType === 'iteration' && !iterId)
    const isIterationContainerFinish = step.event === 'node_finished' && stepNodeType === 'iteration' && nodeId === currentIterationId
    if (isIterationStart) {
      currentIterationId = nodeId
      lastSeenIterIndexByIterId.set(nodeId, 0)
    }
    if (iterId == null && currentIterationId != null && (nodeId !== currentIterationId || stepNodeType !== 'iteration')) iterId = currentIterationId

    let iterIndex = step.iteration_index !== undefined ? Number(step.iteration_index) : (execMeta?.iteration_index != null ? Number(execMeta.iteration_index) : undefined)
    if (iterId != null && iterIndex === undefined && step.event === 'node_finished') {
      const autoKey = `${nodeId}_${iterId}`
      const next = iterIndexAuto.get(autoKey) ?? 0
      iterIndex = next
      iterIndexAuto.set(autoKey, next + 1)
    }
    if (iterId != null && iterIndex === undefined && step.event === 'node_started') {
      iterIndex = lastSeenIterIndexByIterId.get(iterId) ?? 0
    }
    if (iterId != null && iterIndex !== undefined) {
      lastSeenIterIndexByIterId.set(iterId, iterIndex)
    }

    let key = stepKey(step, iterIndex)
    const isFinishedInLoop = step.event === 'node_finished' && loopId && loopIndex !== undefined
    const runningKey = loopId ? `${nodeId}_L_${loopId}_r` : ''
    const isFinishedInIteration = step.event === 'node_finished' && iterId != null && iterIndex !== undefined
    const runningKeyIteration = iterId != null ? `${nodeId}_I_${iterId}_r` : ''

    if (isFinishedInLoop && runningKey && map.has(runningKey)) {
      const idxInOrder = order.indexOf(runningKey)
      if (idxInOrder !== -1) {
        order[idxInOrder] = key
        map.delete(runningKey)
      }
    }
    if (isFinishedInIteration && runningKeyIteration && map.has(runningKeyIteration)) {
      const idxInOrder = order.indexOf(runningKeyIteration)
      if (idxInOrder !== -1) {
        order[idxInOrder] = key
        map.delete(runningKeyIteration)
      }
    }

    if (!map.has(key)) order.push(key)

    const existing = map.get(key)
    const node: MergedNode = {
      nodeId,
      title: String(step.title ?? step.node_type ?? ''),
      nodeType: String(step.node_type ?? ''),
      event: (step.event === 'loop_started' ? 'loop_started' : step.event === 'iteration_started' ? 'node_started' : step.event) as MergedNode['event'],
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
      loop_id: loopId ?? existing?.loop_id,
      loop_index: loopIndex ?? existing?.loop_index,
      loop_round: loopRound ?? existing?.loop_round,
      iteration_id: iterId ?? existing?.iteration_id,
      iteration_index: iterIndex ?? existing?.iteration_index
    }
    map.set(key, node)
    if (isIterationContainerFinish) currentIterationId = null
  }

  return order.map(id => map.get(id)!)
})

/** 执行流条目的稳定 key（用于 v-for 与循环/迭代多轮去重） */
function getNodeKey(node: MergedNode): string {
  if (node.loop_id) {
    const idx = node.loop_index !== undefined ? String(node.loop_index) : 'r'
    return `${node.nodeId}_L_${node.loop_id}_${idx}`
  }
  if (node.iteration_id) {
    const idx = node.iteration_index !== undefined ? String(node.iteration_index) : 'r'
    return `${node.nodeId}_I_${node.iteration_id}_${idx}`
  }
  return node.nodeId
}

/** 同一轮内按 nodeKey 去重，避免循环/迭代内节点重复显示 */
function dedupeRoundNodes(roundNodes: MergedNode[]): MergedNode[] {
  const seen = new Set<string>()
  return roundNodes.filter((n) => {
    const key = getNodeKey(n)
    if (seen.has(key)) return false
    seen.add(key)
    return true
  })
}

/** 底部 strip 展示项：普通节点、合并后的循环、或合并后的迭代 */
export type StripItem =
  | { type: 'node'; node: MergedNode }
  | { type: 'loop'; loopId: string; loopStep: MergedNode | null; rounds: MergedNode[][]; isRunning: boolean }
  | { type: 'iteration'; iterationId: string; iterationStep: MergedNode | null; rounds: MergedNode[][]; isRunning: boolean }

/** 将 mergedNodes 中同一 loop_id / iteration 的连续节点合并为一项，用于 strip 展示 */
const displayItems = computed<StripItem[]>(() => {
  const nodes = mergedNodes.value
  if (nodes.length === 0) return []
  const items: StripItem[] = []
  let i = 0
  while (i < nodes.length) {
    const node = nodes[i]
    const loopId = node.loop_id != null ? String(node.loop_id) : undefined
    // 循环容器节点先出现时也合并为一项，避免 strip 出现两个循环节点（概括 + 内部）
    const isLoopContainerFirst = (node.nodeType || '').toLowerCase() === 'loop' && (node.loop_id == null || node.loop_id === '') && (node.iteration_id == null || node.iteration_id === '')
    if (isLoopContainerFirst && i + 1 < nodes.length && String(nodes[i + 1].loop_id ?? '') === node.nodeId) {
      const firstLoopId = node.nodeId
      const group: MergedNode[] = [node]
      i++
      while (i < nodes.length && (nodes[i].loop_id != null && String(nodes[i].loop_id) === firstLoopId || ((nodes[i].nodeType || '').toLowerCase() === 'loop' && nodes[i].nodeId === firstLoopId))) {
        group.push(nodes[i])
        i++
      }
      const loopStep = group.find((n) => (n.nodeType || '').toLowerCase() === 'loop' && n.nodeId === firstLoopId) ?? null
      const bodyNodes = group.filter((n) => !((n.nodeType || '').toLowerCase() === 'loop' && n.nodeId === firstLoopId))
      const roundsMap = new Map<number, MergedNode[]>()
      for (const n of bodyNodes) {
        const idx = n.loop_index ?? 0
        const list = roundsMap.get(idx) ?? []
        list.push(n)
        roundsMap.set(idx, list)
      }
      const rounds = Array.from(roundsMap.keys()).sort((a, b) => a - b).map((k) => dedupeRoundNodes(roundsMap.get(k)!))
      const isRunning = group.some((n) => n.event === 'node_started' || n.event === 'loop_started')
      items.push({ type: 'loop', loopId: firstLoopId, loopStep, rounds, isRunning })
      continue
    }
    if (loopId) {
      const group: MergedNode[] = []
      while (i < nodes.length && (nodes[i].loop_id != null && String(nodes[i].loop_id) === loopId || ((nodes[i].nodeType || '').toLowerCase() === 'loop' && nodes[i].nodeId === loopId))) {
        group.push(nodes[i])
        i++
      }
      const loopStep = group.find((n) => (n.nodeType || '').toLowerCase() === 'loop' && n.nodeId === loopId) ?? null
      const bodyNodes = group.filter((n) => !((n.nodeType || '').toLowerCase() === 'loop' && n.nodeId === loopId))
      const roundsMap = new Map<number, MergedNode[]>()
      for (const n of bodyNodes) {
        const idx = n.loop_index ?? 0
        const list = roundsMap.get(idx) ?? []
        list.push(n)
        roundsMap.set(idx, list)
      }
      const rounds = Array.from(roundsMap.keys()).sort((a, b) => a - b).map((k) => dedupeRoundNodes(roundsMap.get(k)!))
      const isRunning = group.some((n) => n.event === 'node_started' || n.event === 'loop_started')
      items.push({ type: 'loop', loopId, loopStep, rounds, isRunning })
      continue
    }
    const isIterationContainer = (node.nodeType || '').toLowerCase() === 'iteration' && (node.iteration_id == null || node.iteration_id === '')
    const isIterationBody = node.iteration_id != null && String(node.iteration_id) !== ''
    if (isIterationContainer) {
      const iterationId = node.nodeId
      const group: MergedNode[] = [node]
      i++
      while (i < nodes.length && String(nodes[i].iteration_id ?? '') === String(iterationId)) {
        group.push(nodes[i])
        i++
      }
      const iterationStep = group.find((n) => (n.nodeType || '').toLowerCase() === 'iteration' && n.nodeId === iterationId) ?? null
      const bodyNodes = group.filter((n) => !((n.nodeType || '').toLowerCase() === 'iteration' && n.nodeId === iterationId))
      const roundsMap = new Map<number, MergedNode[]>()
      for (const n of bodyNodes) {
        const idx = n.iteration_index ?? 0
        const list = roundsMap.get(idx) ?? []
        list.push(n)
        roundsMap.set(idx, list)
      }
      const rounds = Array.from(roundsMap.keys()).sort((a, b) => a - b).map((k) => dedupeRoundNodes(roundsMap.get(k)!))
      const isRunning = group.some((n) => n.event === 'node_started')
      items.push({ type: 'iteration', iterationId, iterationStep, rounds, isRunning })
      continue
    }
    // 仅有迭代内节点（无先出现的容器节点）时也合并为迭代项，避免运行完成后迭代卡片消失
    if (isIterationBody) {
      const iterationId = String(node.iteration_id)
      const group: MergedNode[] = []
      while (i < nodes.length) {
        const n = nodes[i]
        const inBody = String(n.iteration_id ?? '') === iterationId
        const isContainer = (n.nodeType || '').toLowerCase() === 'iteration' && n.nodeId === iterationId
        if (inBody || isContainer) {
          group.push(n)
          i++
        } else break
      }
      const iterationStep = group.find((n) => (n.nodeType || '').toLowerCase() === 'iteration' && n.nodeId === iterationId) ?? null
      const bodyNodes = group.filter((n) => !((n.nodeType || '').toLowerCase() === 'iteration' && n.nodeId === iterationId))
      const roundsMap = new Map<number, MergedNode[]>()
      for (const n of bodyNodes) {
        const idx = n.iteration_index ?? 0
        const list = roundsMap.get(idx) ?? []
        list.push(n)
        roundsMap.set(idx, list)
      }
      const rounds = Array.from(roundsMap.keys()).sort((a, b) => a - b).map((k) => dedupeRoundNodes(roundsMap.get(k)!))
      const isRunning = group.some((n) => n.event === 'node_started')
      items.push({ type: 'iteration', iterationId, iterationStep, rounds, isRunning })
      continue
    }
    items.push({ type: 'node', node })
    i++
  }
  return items
})

// 运行中时自动选中当前执行轮，保证迭代卡片内容实时显示且不始终停在第一轮
watch(
  displayItems,
  (items) => {
    for (const item of items) {
      if (item.type !== 'iteration' || !item.isRunning || item.rounds.length === 0) continue
      const runningRound = item.rounds.findIndex((r) => r.some((node) => node.event === 'node_started'))
      const roundIndex = runningRound >= 0 ? runningRound : Math.max(0, item.rounds.length - 1)
      if (getIterationSelectedRound(item.iterationId) !== roundIndex) {
        setIterationSelectedRound(item.iterationId, roundIndex)
      }
    }
  },
  { deep: true }
)

function getStripItemKey(item: StripItem): string {
  if (item.type === 'node') return getNodeKey(item.node)
  if (item.type === 'loop') return `loop_${item.loopId}`
  return `iteration_${item.iterationId}`
}

function isStripItemDone(item: StripItem): boolean {
  if (item.type === 'node') return isNodeDone(item.node)
  if (item.type === 'loop') return item.loopStep != null && isNodeDone(item.loopStep)
  if (item.iterationStep != null && isNodeDone(item.iterationStep)) return true
  // 仅有迭代内节点无容器 step 时：所有轮次都完成则视为完成
  if (item.iterationStep == null && item.rounds.length > 0) {
    return item.rounds.every((r) => r.every(isNodeDone))
  }
  return false
}

function isStripItemFailed(item: StripItem): boolean {
  if (item.type === 'node') return isNodeFailed(item.node)
  if (item.type === 'loop') {
    if (item.loopStep != null && isNodeFailed(item.loopStep)) return true
    return item.rounds.some((r) => r.some(isNodeFailed))
  }
  if (item.iterationStep != null && isNodeFailed(item.iterationStep)) return true
  return item.rounds.some((r) => r.some(isNodeFailed))
}

function isStripItemRunning(item: StripItem): boolean {
  if (item.type === 'node') return item.node.event === 'node_started' || item.node.event === 'loop_started'
  return item.isRunning
}

function stripItemLoopStepForCard(item: StripItem & { type: 'loop' }): ParsedStep {
  if (item.loopStep) return nodeToStep(item.loopStep)
  const first = item.rounds[0]?.[0]
  return nodeToStep(first ?? { nodeId: item.loopId, nodeType: 'loop', title: '循环', event: 'node_finished' })
}

function stripItemIterationStepForCard(item: StripItem & { type: 'iteration' }): ParsedStep {
  if (item.iterationStep) return nodeToStep(item.iterationStep)
  const first = item.rounds[0]?.[0]
  // 无容器 step 时用「迭代」作为类型与标题，避免显示成内部节点类型（如 LLM 2）
  const base = { nodeId: item.iterationId, nodeType: 'iteration', title: '迭代', event: 'node_finished' as const }
  if (first) {
    return nodeToStep({
      ...first,
      nodeId: item.iterationId,
      nodeType: 'iteration',
      title: '迭代'
    })
  }
  return nodeToStep(base)
}

function loopItemTitle(item: StripItem & { type: 'loop' }): string {
  const n = item.rounds.length
  if (item.isRunning) {
    const runningRound = item.rounds.findIndex((r) => r.some((node) => node.event === 'node_started' || node.event === 'loop_started'))
    if (runningRound >= 0) return `循环 (第 ${runningRound + 1} 轮)`
    return `循环 (${n} 轮)`
  }
  return `循环 (${n} 轮)`
}

function iterationItemTitle(item: StripItem & { type: 'iteration' }): string {
  const n = item.rounds.length
  if (item.isRunning) {
    const runningRound = item.rounds.findIndex((r) => r.some((node) => node.event === 'node_started'))
    if (runningRound >= 0) return `迭代 (第 ${runningRound + 1} 轮)`
    return `迭代 (${n} 轮)`
  }
  return `迭代 (${n} 轮)`
}

const hasWorkflowStarted = computed(() =>
  props.logEntries.some(e => {
    if (e.type !== 'log') return false
    return /开始执行|工作流启动/.test(e.message)
  })
)

const flowStateLabel = computed(() => {
  if (displayItems.value.length === 0) return hasWorkflowStarted.value ? '等待' : '待运行'
  const hasFailed = props.logEntries.some(e => {
    if (e.type !== 'step' || !('step' in e)) return false
    const step = (e as { step: { event?: string; status?: string } }).step
    return step?.event === 'workflow_finished' && (step?.status ?? '').toUpperCase() === 'FAILED'
  })
  if (hasFailed) return '失败'
  const hasEnd = props.logEntries.some(e => {
    if (e.type !== 'log') return false
    return /工作流结束|执行完成/.test(e.message)
  })
  if (hasEnd) return '完成'
  if (displayItems.value.some(isStripItemRunning)) return '执行中'
  return '执行中'
})

const stateClass = computed(() => {
  const s = flowStateLabel.value
  if (s === '完成') return 'exec-strip__state--done'
  if (s === '失败') return 'exec-strip__state--failed'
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
  loop: RefreshRight,
  default: Document
}

function nodeIconComponent(node: MergedNode): Component {
  const t = (node.nodeType || node.title || '').toLowerCase()
  if (t.includes('start') || t === '开始') return NODE_ICON_MAP.start
  if (t.includes('end') || t === '结束') return NODE_ICON_MAP.end
  if (t.includes('knowledge') || t.includes('retrieval')) return NODE_ICON_MAP.knowledge
  if (t.includes('llm') || t.includes('agent')) return NODE_ICON_MAP.llm
  if (t === 'loop' || t === '循环') return NODE_ICON_MAP.loop
  return NODE_ICON_MAP.default
}

function nodeName(node: MergedNode): string {
  const title = node.title || node.nodeType
  const base = !title ? '节点' : (() => {
    const lower = (title || '').toLowerCase()
    if (lower.includes('start') || lower === '开始') return '开始'
    if (lower.includes('end') || lower === '结束') return '结束'
    if (lower.includes('llm')) return 'LLM'
    if (lower.includes('knowledge') || lower.includes('retrieval')) return '知识检索'
    if (lower.includes('agent')) return 'Agent'
    if (lower === 'loop' || lower === '循环') return '循环'
    return title
  })()
  if (node.loop_index !== undefined) return `${base} · 第 ${node.loop_index + 1} 轮`
  return base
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
    event: node.event === 'loop_started' ? 'loop_started' : 'node_finished',
    node_id: node.nodeId,
    node_type: node.nodeType,
    title: node.title,
    inputs: node.inputs,
    process_data: node.process_data,
    outputs: node.outputs,
    execution_metadata: node.execution_metadata,
    elapsed_time: node.elapsed_time,
    status: node.status,
    error: node.error,
    loop_id: node.loop_id,
    loop_index: node.loop_index,
    loop_round: node.loop_round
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

/** 节点类型 -> 执行流左侧颜色类（与 style.css / 画布 / 卡片统一） */
const NODE_TYPE_CLASS_MAP: Record<string, string> = {
  start: 'exec-node--type-start',
  end: 'exec-node--type-end',
  llm: 'exec-node--type-llm',
  agent: 'exec-node--type-agent',
  'knowledge-retrieval': 'exec-node--type-knowledge-retrieval',
  tool: 'exec-node--type-tool',
  'template-transform': 'exec-node--type-template-transform',
  'if-else': 'exec-node--type-if-else',
  code: 'exec-node--type-code',
  'http-request': 'exec-node--type-http-request',
  'question-classifier': 'exec-node--type-question-classifier',
  'variable-aggregator': 'exec-node--type-variable-aggregator',
  'variable-assigner': 'exec-node--type-variable-assigner',
  assigner: 'exec-node--type-assigner',
  loop: 'exec-node--type-loop',
  'loop-start': 'exec-node--type-loop-start',
  'loop-end': 'exec-node--type-loop-end',
  iteration: 'exec-node--type-iteration',
  'iteration-start': 'exec-node--type-iteration-start',
  'parameter-extractor': 'exec-node--type-parameter-extractor',
  'document-extractor': 'exec-node--type-document-extractor',
  'list-operator': 'exec-node--type-list-operator',
  'human-input': 'exec-node--type-human-input',
  answer: 'exec-node--type-answer'
}

function nodeTypeClass(node: MergedNode): string {
  let t = (node.nodeType || '').toLowerCase().replace(/_/g, '-')
  if (t.includes('start') && t !== 'iteration-start' && t !== 'loop-start') return NODE_TYPE_CLASS_MAP.start
  if (t.includes('end')) return NODE_TYPE_CLASS_MAP.end
  if (t.includes('knowledge') || t.includes('retrieval')) return NODE_TYPE_CLASS_MAP['knowledge-retrieval']
  const mapped = NODE_TYPE_CLASS_MAP[t]
  if (mapped) return mapped
  if (t.includes('llm')) return NODE_TYPE_CLASS_MAP.llm
  return 'exec-node--type-generic'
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

function getStripItemNodeId(item: StripItem): string {
  if (item.type === 'node') return item.node.nodeId
  if (item.type === 'loop') return item.loopId
  return item.iterationId
}

function connectorClassForItem(prev: StripItem) {
  return {
    'exec-connector--done': isStripItemDone(prev) && !isStripItemFailed(prev),
    'exec-connector--fail': isStripItemFailed(prev),
    'exec-connector--flow': isStripItemRunning(prev),
    'exec-connector--waiting': props.pausedAtNodeId && getStripItemNodeId(prev) === props.pausedAtNodeId,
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

.exec-strip__state--failed {
  background: #fee2e2;
  color: #b91c1c;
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

/* 执行状态用底部色条表示，与左侧节点类型色条不重叠 */
.exec-node--success {
  border-bottom: 3px solid var(--status-success-border);
}

.exec-node--fail {
  border-bottom: 3px solid #ef4444;
}

.exec-node--active {
  border-color: #60a5fa;
  box-shadow: 0 0 0 3px rgba(59, 130, 246, 0.18), 0 2px 8px rgba(59, 130, 246, 0.08);
}

/* 按节点类型区分左边框与图标颜色（与画布、卡片主题色统一） */
.exec-node--type-start { border-left: 3px solid var(--node-type-start); }
.exec-node--type-end { border-left: 3px solid var(--node-type-end); }
.exec-node--type-llm { border-left: 3px solid var(--node-type-llm); }
.exec-node--type-agent { border-left: 3px solid var(--node-type-agent); }
.exec-node--type-knowledge-retrieval { border-left: 3px solid var(--node-type-knowledge-retrieval); }
.exec-node--type-generic { border-left: 3px solid var(--node-type-generic); }
.exec-node--type-tool { border-left: 3px solid var(--node-type-tool); }
.exec-node--type-template-transform { border-left: 3px solid var(--node-type-template-transform); }
.exec-node--type-if-else { border-left: 3px solid var(--node-type-if-else); }
.exec-node--type-code { border-left: 3px solid var(--node-type-code); }
.exec-node--type-http-request { border-left: 3px solid var(--node-type-http-request); }
.exec-node--type-question-classifier { border-left: 3px solid var(--node-type-question-classifier); }
.exec-node--type-variable-aggregator { border-left: 3px solid var(--node-type-variable-aggregator); }
.exec-node--type-variable-assigner { border-left: 3px solid var(--node-type-variable-assigner); }
.exec-node--type-assigner { border-left: 3px solid var(--node-type-assigner); }
.exec-node--type-loop { border-left: 3px solid var(--node-type-loop); }
.exec-node--type-loop-start { border-left: 3px solid var(--node-type-loop-start); }
.exec-node--type-loop-end { border-left: 3px solid var(--node-type-loop-end); }
.exec-node--type-iteration { border-left: 3px solid var(--node-type-iteration); }
.exec-node--type-iteration-start { border-left: 3px solid var(--node-type-iteration-start); }
.exec-node--type-parameter-extractor { border-left: 3px solid var(--node-type-parameter-extractor); }
.exec-node--type-document-extractor { border-left: 3px solid var(--node-type-document-extractor); }
.exec-node--type-list-operator { border-left: 3px solid var(--node-type-list-operator); }
.exec-node--type-human-input { border-left: 3px solid var(--node-type-human-input); }
.exec-node--type-answer { border-left: 3px solid var(--node-type-answer); }
.exec-node--loop { border-left: 3px solid var(--node-type-loop); }
.exec-node--loop .exec-node__icon { color: var(--node-type-loop); }

.exec-node--type-start .exec-node__icon { color: var(--node-type-start); }
.exec-node--type-end .exec-node__icon { color: var(--node-type-end); }
.exec-node--type-llm .exec-node__icon { color: var(--node-type-llm); }
.exec-node--type-agent .exec-node__icon { color: var(--node-type-agent); }
.exec-node--type-knowledge-retrieval .exec-node__icon { color: var(--node-type-knowledge-retrieval); }
.exec-node--type-generic .exec-node__icon { color: var(--node-type-generic); }
.exec-node--type-tool .exec-node__icon { color: var(--node-type-tool); }
.exec-node--type-template-transform .exec-node__icon { color: var(--node-type-template-transform); }
.exec-node--type-if-else .exec-node__icon { color: var(--node-type-if-else); }
.exec-node--type-code .exec-node__icon { color: var(--node-type-code); }
.exec-node--type-http-request .exec-node__icon { color: var(--node-type-http-request); }
.exec-node--type-question-classifier .exec-node__icon { color: var(--node-type-question-classifier); }
.exec-node--type-variable-aggregator .exec-node__icon { color: var(--node-type-variable-aggregator); }
.exec-node--type-variable-assigner .exec-node__icon { color: var(--node-type-variable-assigner); }
.exec-node--type-assigner .exec-node__icon { color: var(--node-type-assigner); }
.exec-node--type-loop .exec-node__icon { color: var(--node-type-loop); }
.exec-node--type-loop-start .exec-node__icon { color: var(--node-type-loop-start); }
.exec-node--type-loop-end .exec-node__icon { color: var(--node-type-loop-end); }
.exec-node--type-iteration .exec-node__icon { color: var(--node-type-iteration); }
.exec-node--type-iteration-start .exec-node__icon { color: var(--node-type-iteration-start); }
.exec-node--type-parameter-extractor .exec-node__icon { color: var(--node-type-parameter-extractor); }
.exec-node--type-document-extractor .exec-node__icon { color: var(--node-type-document-extractor); }
.exec-node--type-list-operator .exec-node__icon { color: var(--node-type-list-operator); }
.exec-node--type-human-input .exec-node__icon { color: var(--node-type-human-input); }
.exec-node--type-answer .exec-node__icon { color: var(--node-type-answer); }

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

.exec-detail--loop-popover {
  max-height: 70vh;
  overflow-y: auto;
}

.exec-detail__loop-inner {
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px solid #eef1f6;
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
  color: #64748b;
  background: #f1f5f9;
  border: 1px solid #e2e8f0;
  border-radius: 6px;
  cursor: pointer;
  transition: background 0.15s, border-color 0.15s, color 0.15s;
}

.exec-detail__loop-tab:hover {
  background: #e2e8f0;
  color: #475569;
}

.exec-detail__loop-tab--active {
  background: #0369a1;
  border-color: #0369a1;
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

/* 循环/迭代内步骤卡片不重复展示「结果」，结果仅保留在顶部总览 card */
.exec-detail__round-card-wrap--inner-step :deep(.edp-output-content),
.exec-detail__round-card-wrap--inner-step :deep(.edp-loop-result),
.exec-detail__round-card-wrap--inner-step :deep(.edp-iter-result),
.exec-detail__round-card-wrap--inner-step :deep(.edp-pre),
.exec-detail__round-card-wrap--inner-step :deep(.edp-code-block),
.exec-detail__round-card-wrap--inner-step :deep(.edp-pe-outputs),
.exec-detail__round-card-wrap--inner-step :deep(.edp-pe-block),
.exec-detail__round-card-wrap--inner-step :deep(.edp-doc-block),
.exec-detail__round-card-wrap--inner-step :deep(.edp-tt-output),
.exec-detail__round-card-wrap--inner-step :deep(.edp-assigner-results),
.exec-detail__round-card-wrap--inner-step :deep(.edp-varagg-group),
.exec-detail__round-card-wrap--inner-step :deep(.edp-varagg-block),
.exec-detail__round-card-wrap--inner-step :deep(.edp-qc-result),
.exec-detail__round-card-wrap--inner-step :deep(.edp-ifelse-block),
.exec-detail__round-card-wrap--inner-step :deep(.rag-funnel__layer:last-of-type) {
  display: none;
}

.exec-detail__round-card-wrap :deep(.edp-card-head) {
  padding: 8px 12px;
  font-size: 12px;
}

.exec-detail__round-card-wrap :deep(.edp-card-body) {
  padding: 10px 12px;
  font-size: 12px;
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
