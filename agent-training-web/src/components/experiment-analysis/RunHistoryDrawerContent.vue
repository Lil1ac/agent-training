<template>
  <div class="run-history-drawer-content" v-loading="traceListLoading">
    <div class="eaw-history-layout">
      <div class="eaw-history-left">
        <div class="eaw-version-strip-header">
          <span class="eaw-version-strip-title">版本轴</span>
          <span class="eaw-version-strip-hint">点击查看详情，勾选 2 条对比</span>
        </div>
        <div v-if="!traceListLoading && traceList.length === 0" class="eaw-empty-state">
          <div class="eaw-empty-icon">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round">
              <path d="M12 8v4l3 3m6-3a9 9 0 11-18 0 9 9 0 0118 0z" />
            </svg>
          </div>
          <p class="eaw-empty-title">暂无运行记录</p>
          <p class="eaw-empty-desc">执行实验后，运行记录将显示在此处</p>
        </div>
        <div v-else class="eaw-trace-list-compact">
          <div
            v-for="(t, idx) in traceList"
            :key="t.id"
            class="eaw-trace-row"
            :class="[
              { selected: selectedTraceId === t.id },
              { 'compare-selected': selectedTraceIdsForCompare.has(t.id) },
              `eaw-trace-status--${(t.status || '').toLowerCase()}`
            ]"
            @click="$emit('openRunDetail', t)"
          >
            <el-checkbox
              :model-value="selectedTraceIdsForCompare.has(t.id)"
              :disabled="!selectedTraceIdsForCompare.has(t.id) && selectedTraceIdsForCompare.size >= 2"
              @update:model-value="$emit('toggleCompare', t, $event)"
              @click.stop
            />
            <span class="eaw-trace-index">#{{ (tracePage - 1) * tracePageSize + idx + 1 }}</span>
            <span class="eaw-trace-dot" :class="`eaw-dot--${(t.status || '').toLowerCase()}`" :title="traceStatusLabel(t.status)"></span>
            <span class="eaw-trace-preview" :title="tracePreviewFull(t)">{{ tracePreview(t) }}</span>
            <span class="eaw-trace-duration">{{ t.durationMs ?? 0 }} ms</span>
          </div>
        </div>
        <div v-if="traceTotal > 0" class="eaw-history-footer">
          <el-pagination
            size="small"
            layout="prev, pager, next, jumper"
            :total="traceTotal"
            :page-size="tracePageSize"
            :current-page="tracePage"
            class="eaw-pagination"
            @current-change="$emit('tracePageChange', $event)"
          />
          <span class="eaw-pagination-info">共 {{ traceTotal }} 条</span>
        </div>
        <transition name="eaw-compare-slide">
          <div v-if="selectedTraceIdsForCompare.size === 2" class="eaw-compare-bar">
            <span class="eaw-compare-hint">已选 2 条，右侧为对比视图</span>
          </div>
        </transition>
      </div>
      <div class="eaw-history-right" v-loading="selectedTraceIdsForCompare.size === 2 && compareTracesLoading">
        <template v-if="selectedTraceIdsForCompare.size === 2 && compareTraces && compareTraces.length === 2">
          <TraceComparePanels
            :traces="compareTraces"
            :show-export-button="false"
            class="eaw-compare-panels-wrap"
          />
        </template>
        <template v-else-if="detailTrace">
          <ExecutionDetailPanel
            v-if="hasNodeSteps(detailTrace)"
            :trace="detailTrace"
            :task-name="taskNameForDetail"
            :feedback-loading="feedbackLoading"
            :dify-app-mode="difyAppMode"
            @fill-inputs-from-trace="$emit('fillInputsFromTrace', detailTrace)"
            @set-feedback="(id, fb) => $emit('setFeedback', id, fb)"
          />
          <div v-else class="eaw-detail-board">
            <TraceDetailFallback
              :trace="detailTrace"
              :task-name="taskNameForDetail"
              :feedback-loading="feedbackLoading"
              @fill-inputs-from-trace="$emit('fillInputsFromTrace', detailTrace)"
              @set-feedback="(id, fb) => $emit('setFeedback', id, fb)"
            />
          </div>
        </template>
        <div v-else class="eaw-detail-placeholder">
          <p>点击左侧记录查看详情</p>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { traceStatusLabel, traceInputPreview, traceInputPreviewFull } from '@/utils/executionTraceFormat'
import { hasNodeSteps } from '@/utils/executionTraceParse'
import type { ExecutionTrace } from '@/api/types'
import { isChatWorkflow } from '@/utils/workflowChatUtils'
import TraceComparePanels from '@/components/execution-trace/TraceComparePanels.vue'
import ExecutionDetailPanel from './ExecutionDetailPanel.vue'
import TraceDetailFallback from './TraceDetailFallback.vue'

const props = defineProps<{
  traceList: ExecutionTrace[]
  traceListLoading: boolean
  traceTotal: number
  tracePage: number
  tracePageSize: number
  selectedTraceIdsForCompare: Set<string>
  compareTraces: [ExecutionTrace, ExecutionTrace] | null
  compareTracesLoading: boolean
  runDetailData: any
  detailTrace: ExecutionTrace | null
  /** 当前工作台任务名，供详情页头展示（与列表同源，避免显示「未知任务」） */
  taskName?: string
  feedbackLoading?: boolean
  /** 当前任务/视图的 Dify 应用模式（如 advanced-chat），用于判定聊天工作流 */
  difyAppMode?: string
  /** 画布节点列表（由工作台传入，供后续扩展；当前未使用） */
  workflowNodes?: unknown
}>()

const chatPreviewOptions = computed(() => ({ isChatWorkflow: isChatWorkflow(props.difyAppMode) }))

const taskNameForDetail = computed(() => props.taskName?.trim() || '')

function tracePreview(trace: ExecutionTrace) {
  return traceInputPreview(trace, 15, chatPreviewOptions.value)
}

function tracePreviewFull(trace: ExecutionTrace) {
  return traceInputPreviewFull(trace, chatPreviewOptions.value)
}

defineEmits<{
  (e: 'tracePageChange', page: number): void
  (e: 'toggleCompare', trace: ExecutionTrace, selected: boolean): void
  (e: 'openRunDetail', trace: ExecutionTrace): void
  (e: 'fillInputsFromTrace', trace: ExecutionTrace): void
  (e: 'setFeedback', traceId: string, feedback: 'satisfied' | 'unsatisfied'): void
}>()

const selectedTraceId = computed(() => props.detailTrace?.id ?? null)
</script>

<style scoped>
.run-history-drawer-content {
  --eaw-bg: var(--panel-bg, #f5f2ed);
  --eaw-card: var(--panel-surface, #fdfcfa);
  --eaw-card-solid: var(--panel-hover, #ebe7e0);
  --eaw-border: var(--panel-border, #e8e4dd);
  --eaw-text: var(--panel-text, #1c1917);
  --eaw-muted: var(--panel-muted, #57534e);
  --eaw-accent: var(--panel-accent, #0d5c54);
  --eaw-accent-light: var(--panel-accent-light, rgba(13, 92, 84, 0.12));
  --eaw-radius: var(--panel-radius, 12px);
  --eaw-radius-sm: var(--panel-radius-sm, 8px);
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--eaw-bg);
}

.eaw-history-layout {
  display: grid;
  grid-template-columns: 35% 1fr;
  grid-template-rows: minmax(0, 1fr);
  gap: 16px;
  flex: 1;
  min-height: 400px;
  overflow: hidden;
}

.eaw-history-left {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}

.eaw-version-strip-header {
  flex-shrink: 0;
  padding: 8px 10px 10px;
  border-bottom: 1px solid var(--eaw-border);
  margin-bottom: 6px;
}

.eaw-version-strip-title {
  display: block;
  font-size: 11px;
  font-weight: 600;
  color: var(--eaw-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.eaw-version-strip-hint {
  display: block;
  font-size: 11px;
  color: var(--eaw-muted);
  margin-top: 2px;
}

.eaw-trace-list-compact {
  flex: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.eaw-trace-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  cursor: pointer;
  border-radius: 8px;
  transition: background 0.15s ease;
  font-size: 12px;
}

.eaw-trace-row:hover {
  background: var(--eaw-card-solid);
}

.eaw-trace-row.selected {
  background: var(--eaw-accent-light);
}

.eaw-trace-row.compare-selected {
  outline: 1px solid rgba(14, 165, 233, 0.4);
}

.eaw-trace-row .eaw-trace-index {
  font-variant-numeric: tabular-nums;
  min-width: 28px;
  color: var(--eaw-muted);
  font-weight: 600;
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
  background: var(--eaw-accent);
}

.eaw-dot--failed,
.eaw-dot--stopped {
  background: #b91c1c;
}

.eaw-dot--running {
  background: #b45309;
}

.eaw-trace-preview {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--eaw-text);
  font-size: 12px;
}

.eaw-trace-duration {
  flex-shrink: 0;
  font-variant-numeric: tabular-nums;
  color: var(--eaw-muted);
  font-size: 11px;
}

.eaw-empty-state {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 24px 16px;
  text-align: center;
}

.eaw-empty-icon {
  width: 48px;
  height: 48px;
  margin-bottom: 10px;
  color: var(--placeholder-color);
  opacity: 0.7;
}

.eaw-empty-icon svg {
  width: 100%;
  height: 100%;
}

.eaw-empty-title {
  margin: 0 0 4px;
  font-size: 14px;
  font-weight: 600;
  color: var(--eaw-text);
}

.eaw-empty-desc {
  margin: 0;
  font-size: 12px;
  color: var(--placeholder-color);
}

.eaw-history-footer {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 16px;
  padding-top: 8px;
  border-top: 1px solid var(--eaw-border);
}

.eaw-pagination {
  margin: 0;
}

.eaw-pagination-info {
  font-size: 12px;
  color: var(--eaw-muted);
  font-variant-numeric: tabular-nums;
}

.eaw-history-right {
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  background: var(--eaw-card);
  border: 1px solid var(--eaw-border);
  border-radius: var(--eaw-radius);
  padding: 0;
}

.eaw-detail-board {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding: 16px;
}

.eaw-detail-board-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--eaw-border);
  margin-bottom: 12px;
}

.eaw-detail-stats {
  display: flex;
  align-items: center;
  gap: 16px;
  font-size: 13px;
  color: var(--eaw-text);
}

.eaw-detail-stat {
  font-variant-numeric: tabular-nums;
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
  background: var(--eaw-card-solid);
  border: 1px solid var(--eaw-border);
  border-radius: var(--eaw-radius-sm);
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
  background: var(--eaw-accent-light);
  border-radius: var(--eaw-radius-sm);
  border-left: 4px solid var(--eaw-accent);
}

.eaw-think-icon {
  margin-right: 4px;
}

.eaw-detail-placeholder {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  padding: 32px 24px;
  color: var(--eaw-muted);
  font-size: 13px;
  text-align: center;
}

.eaw-detail-placeholder p {
  margin: 0;
  line-height: 1.5;
}

.eaw-compare-panels-wrap {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.eaw-compare-bar {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 16px;
  padding: 10px 12px;
  background: var(--eaw-accent-light);
  border: 1px solid rgba(13, 92, 84, 0.25);
  border-radius: var(--eaw-radius);
  margin-top: 8px;
}

.eaw-compare-hint {
  font-size: 13px;
  color: var(--eaw-text);
}

.eaw-compare-slide-enter-active,
.eaw-compare-slide-leave-active {
  transition: opacity 0.2s ease, transform 0.2s ease;
}

.eaw-compare-slide-enter-from,
.eaw-compare-slide-leave-to {
  opacity: 0;
  transform: translateY(-8px);
}

.eaw-detail-inputs {
  font-size: 13px;
  background: var(--eaw-card-solid);
  padding: 14px 16px;
  border-radius: var(--eaw-radius-sm);
  border: 1px solid var(--eaw-border);
}

.eaw-detail-var {
  margin-bottom: 10px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: baseline;
}

.eaw-detail-var:last-child {
  margin-bottom: 0;
}

.eaw-detail-var--block {
  flex-direction: column;
  align-items: stretch;
}

.eaw-detail-var-key {
  flex-shrink: 0;
  font-size: 12px;
  font-weight: 600;
  color: var(--eaw-muted);
}

.eaw-detail-var-val {
  color: var(--eaw-text);
  word-break: break-word;
  font-size: 13px;
}

.eaw-detail-var-block {
  display: block;
  margin-top: 6px;
  white-space: pre-wrap;
  padding: 10px 12px;
  background: #f1f5f9;
  color: #334155;
  border-radius: 6px;
  border: 1px solid var(--eaw-border);
  font-size: 12px;
  line-height: 1.5;
}

.eaw-detail-empty {
  color: var(--placeholder-color);
  font-size: 12px;
}

.eaw-detail-meta {
  margin: 0 0 8px;
  font-size: 13px;
  color: var(--eaw-text);
}

.eaw-detail-error {
  margin: 0 0 8px;
  color: #dc2626;
  font-size: 13px;
}

.eaw-detail-pre {
  margin: 0;
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-word;
  padding: 12px;
  background: #f1f5f9;
  border-radius: 6px;
  border: 1px solid var(--eaw-border);
}

.run-history-drawer-content :deep(.eaw-history-right .markdown-body),
.run-history-drawer-content :deep(.eaw-detail-board .markdown-body) {
  color: var(--eaw-text);
  position: relative;
  isolation: isolate;
  max-width: 100%;
  overflow: auto;
  box-sizing: border-box;
  word-break: break-word;
  overflow-wrap: break-word;
}

.run-history-drawer-content :deep(.eaw-history-right .markdown-body *),
.run-history-drawer-content :deep(.eaw-detail-board .markdown-body *) {
  max-width: 100%;
  box-sizing: border-box;
}

.run-history-drawer-content :deep(.eaw-history-right .markdown-body img),
.run-history-drawer-content :deep(.eaw-detail-board .markdown-body img) {
  display: block;
  max-width: 100% !important;
  height: auto !important;
  object-fit: contain;
}

.run-history-drawer-content :deep(.eaw-history-right .markdown-body table),
.run-history-drawer-content :deep(.eaw-detail-board .markdown-body table) {
  display: block;
  width: 100%;
  max-width: 100%;
  overflow-x: auto;
}

.run-history-drawer-content :deep(.eaw-history-right .markdown-body pre),
.run-history-drawer-content :deep(.eaw-detail-board .markdown-body pre) {
  max-width: 100%;
  overflow-x: auto;
}

.run-history-drawer-content :deep(.eaw-history-right .markdown-body [style*='position:absolute']),
.run-history-drawer-content :deep(.eaw-history-right .markdown-body [style*='position: absolute']),
.run-history-drawer-content :deep(.eaw-detail-board .markdown-body [style*='position:absolute']),
.run-history-drawer-content :deep(.eaw-detail-board .markdown-body [style*='position: absolute']) {
  position: absolute !important;
  max-width: 100%;
}
</style>
