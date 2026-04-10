<template>
  <div class="run-history-drawer-content" v-loading="traceListLoading">

    <!-- 聊天工作流视图：会话列表 + 对话记录（含执行详情覆盖层） -->
    <template v-if="isChatMode">
      <div class="eaw-chat-layout">
        <!-- 左栏：会话列表 -->
        <div class="eaw-chat-sidebar">
          <div class="eaw-chat-sidebar-header">
            <span class="eaw-chat-sidebar-title">会话</span>
          </div>
          <div v-if="!traceListLoading && chatConversationGroups.length === 0" class="eaw-chat-sidebar-empty">
            <p>暂无会话</p>
          </div>
          <div v-else class="eaw-chat-session-list">
            <div
              v-for="group in chatConversationGroups"
              :key="group.key"
              class="eaw-chat-session-item"
              :class="{ selected: selectedChatGroupKey === group.key }"
              @click="selectChatGroup(group)"
            >
              <div class="eaw-chat-session-avatar">
                <el-icon :size="20"><ChatDotRound /></el-icon>
              </div>
              <div class="eaw-chat-session-body">
                <div class="eaw-chat-session-top">
                  <span class="eaw-chat-session-preview">{{ sessionLastMessage(group) }}</span>
                  <span class="eaw-chat-session-time">{{ formatSessionTime(group) }}</span>
                </div>
                <div class="eaw-chat-session-bottom">
                  <span class="eaw-chat-session-count">共 {{ group.traces.length }} 轮</span>
                  <span class="eaw-chat-session-status" :class="`eaw-chat-session-status--${(group.lastStatus || '').toLowerCase()}`">
                    {{ traceStatusLabel(group.lastStatus) }}
                  </span>
                </div>
              </div>
            </div>
          </div>
        </div>

        <!-- 右栏：对话记录（选中会话后显示，含执行详情覆盖层） -->
        <div class="eaw-chat-main">
          <ChatRunHistoryConversation
            v-if="selectedChatGroup"
            :traces="selectedChatGroup.traces"
            :detail-trace="detailTrace"
            :selected-trace-id="selectedTraceId"
            :task-name="taskName"
            :feedback-loading="feedbackLoading"
            :dify-app-mode="difyAppMode"
            class="eaw-chat-conv"
            @close="selectedChatGroupKey = null"
            @open-run-detail="(t: ExecutionTrace) => $emit('openRunDetail', t)"
            @close-run-detail="$emit('clearDetailTrace')"
            @fill-inputs-from-trace="(t: ExecutionTrace) => $emit('fillInputsFromTrace', t)"
            @set-feedback="(id: string, fb: 'satisfied' | 'unsatisfied') => $emit('setFeedback', id, fb)"
          />
          <div v-else class="eaw-chat-main-placeholder">
            <el-icon :size="40"><ChatLineRound /></el-icon>
            <p>选择一个会话</p>
          </div>
        </div>
      </div>
    </template>

    <!-- 普通工作流视图：版本轴 + 执行详情 -->
    <template v-else>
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
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ChatDotRound, ChatLineRound } from '@element-plus/icons-vue'
import { traceStatusLabel, traceInputPreview, traceInputPreviewFull } from '@/utils/executionTraceFormat'
import { formatRelativeTime } from '@/utils/timeFormat'
import { hasNodeSteps } from '@/utils/executionTraceParse'
import type { ExecutionTrace } from '@/api/types'
import { isChatWorkflow } from '@/utils/workflowChatUtils'
import TraceComparePanels from '@/components/execution-trace/TraceComparePanels.vue'
import ExecutionDetailPanel from './ExecutionDetailPanel.vue'
import TraceDetailFallback from './TraceDetailFallback.vue'

interface ChatConversationGroup {
  key: string
  traces: ExecutionTrace[]
  lastStatus: string
  lastCreatedAt: string | undefined
}

function formatSessionTime(group: ChatConversationGroup): string {
  return formatRelativeTime(group.lastCreatedAt)
}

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

const emit = defineEmits<{
  (e: 'tracePageChange', page: number): void
  (e: 'toggleCompare', trace: ExecutionTrace, selected: boolean): void
  (e: 'openRunDetail', trace: ExecutionTrace): void
  (e: 'fillInputsFromTrace', trace: ExecutionTrace): void
  (e: 'setFeedback', traceId: string, feedback: 'satisfied' | 'unsatisfied'): void
  (e: 'clearDetailTrace'): void
}>()

const selectedTraceId = computed(() => props.detailTrace?.id ?? null)

/** 是否为聊天工作流模式 */
const isChatMode = computed(() => isChatWorkflow(props.difyAppMode))

/** 聊天工作流：按 conversationId 分组 */
const chatConversationGroups = computed<ChatConversationGroup[]>(() => {
  const list = props.traceList ?? []
  const map = new Map<string, ExecutionTrace[]>()
  for (const t of list) {
    const key = (t.conversationId && t.conversationId.trim()) ? t.conversationId.trim() : t.id
    if (!map.has(key)) map.set(key, [])
    map.get(key)!.push(t)
  }
  const groups: ChatConversationGroup[] = []
  for (const [key, traces] of map) {
    const sorted = [...traces].sort((a, b) => {
      const at = a.createdAt ? new Date(a.createdAt).getTime() : 0
      const bt = b.createdAt ? new Date(b.createdAt).getTime() : 0
      return at - bt
    })
    const last = sorted[sorted.length - 1]
    groups.push({ key, traces: sorted, lastStatus: last?.status ?? '', lastCreatedAt: last?.createdAt })
  }
  groups.sort((a, b) => {
    const at = a.lastCreatedAt ? new Date(a.lastCreatedAt).getTime() : 0
    const bt = b.lastCreatedAt ? new Date(b.lastCreatedAt).getTime() : 0
    return bt - at
  })
  return groups
})

/** 聊天工作流：当前选中的会话 */
const selectedChatGroupKey = ref<string | null>(null)

const selectedChatGroup = computed<ChatConversationGroup | null>(() => {
  if (!selectedChatGroupKey.value) return null
  return chatConversationGroups.value.find(g => g.key === selectedChatGroupKey.value) ?? null
})

/** 切换会话时清除详情，只有用户主动点某条 Q&A 才填充 detailTrace */
watch(selectedChatGroupKey, () => {
  emit('clearDetailTrace')
})

function selectChatGroup(group: ChatConversationGroup) {
  selectedChatGroupKey.value = group.key
}

function sessionLastMessage(group: ChatConversationGroup): string {
  const last = group.traces[group.traces.length - 1]
  if (!last) return ''
  const o = last.outputs as Record<string, unknown>
  const text = o?.text ?? o?.answer ?? o?.result
  if (typeof text === 'string' && text.trim()) return text.length > 40 ? text.slice(0, 40) + '…' : text
  const inp = last.inputs as Record<string, unknown>
  const query = inp?.query
  if (typeof query === 'string' && query.trim()) return query.length > 40 ? query.slice(0, 40) + '…' : query
  return '…'
}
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

/* 聊天会话视图 */
.eaw-session-time {
  width: 100%;
  font-size: 11px;
  color: var(--eaw-muted);
  margin-top: 2px;
}

.eaw-chat-conversation {
  display: flex;
  flex-direction: column;
  height: 100%;
  overflow: hidden;
}

.eaw-chat-conversation-header {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
  border-bottom: 1px solid var(--eaw-border);
  background: var(--eaw-card-solid);
  border-radius: var(--eaw-radius) var(--eaw-radius) 0 0;
}

.eaw-chat-conversation-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--eaw-text);
}

.eaw-chat-conversation-meta {
  font-size: 12px;
  color: var(--eaw-muted);
}

.eaw-chat-qa-list {
  flex: 1;
  overflow-y: auto;
  padding: 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

/* ===================== 聊天模式三栏布局 ===================== */
.eaw-chat-layout {
  display: flex;
  flex: 1;
  min-height: 0;
  overflow: hidden;
  background: var(--eaw-bg);
}

/* 左栏：会话列表 */
.eaw-chat-sidebar {
  width: 220px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  border-right: 1px solid var(--eaw-border);
  background: var(--eaw-card);
  overflow: hidden;
}

.eaw-chat-sidebar-header {
  flex-shrink: 0;
  padding: 12px 14px 10px;
  border-bottom: 1px solid var(--eaw-border);
}

.eaw-chat-sidebar-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--eaw-text);
}

.eaw-chat-sidebar-empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--eaw-muted);
  font-size: 13px;
}

.eaw-chat-sidebar-empty p { margin: 0; }

.eaw-chat-session-list {
  flex: 1;
  overflow-y: auto;
  padding: 6px;
}

.eaw-chat-session-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.15s ease;
  margin-bottom: 2px;
}

.eaw-chat-session-item:hover { background: var(--eaw-card-solid); }
.eaw-chat-session-item.selected { background: var(--eaw-accent-light); }

.eaw-chat-session-avatar {
  flex-shrink: 0;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background: var(--eaw-accent-light);
  color: var(--eaw-accent);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
}

.eaw-chat-session-item.selected .eaw-chat-session-avatar {
  background: var(--eaw-accent);
  color: #fff;
}

.eaw-chat-session-body {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
}

.eaw-chat-session-top {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
}

.eaw-chat-session-preview {
  flex: 1;
  min-width: 0;
  font-size: 12px;
  color: var(--eaw-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.eaw-chat-session-time {
  flex-shrink: 0;
  font-size: 11px;
  font-variant-numeric: tabular-nums;
  color: var(--eaw-muted);
}

.eaw-chat-session-bottom {
  display: none;
}

.eaw-chat-session-count {
  font-size: 11px;
  color: var(--eaw-muted);
}

.eaw-chat-session-status {
  font-size: 10px;
  font-weight: 600;
  padding: 1px 5px;
  border-radius: 4px;
}

.eaw-chat-session-status--succeeded,
.eaw-chat-session-status--completed,
.eaw-chat-session-status--success {
  background: rgba(0, 181, 120, 0.12);
  color: #059669;
}

.eaw-chat-session-status--failed,
.eaw-chat-session-status--error,
.eaw-chat-session-status--stopped {
  background: rgba(239, 68, 68, 0.12);
  color: #b91c1c;
}

.eaw-chat-session-status--running,
.eaw-chat-session-status--processing {
  background: rgba(234, 179, 8, 0.12);
  color: #a16207;
}

/* 中栏：聊天消息 */
.eaw-chat-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--eaw-bg);
  border-right: 1px solid var(--eaw-border);
}

.eaw-chat-main-header {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
  border-bottom: 1px solid var(--eaw-border);
  background: var(--eaw-card);
}

.eaw-chat-main-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--eaw-text);
}

.eaw-chat-main-hint {
  font-size: 11px;
  color: var(--eaw-muted);
}

.eaw-chat-messages {
  flex: 1;
  overflow-y: auto;
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.eaw-chat-msg-wrap {
  display: flex;
  flex-direction: column;
  gap: 8px;
  border-radius: var(--eaw-radius-sm);
  padding: 8px;
  cursor: pointer;
  transition: background 0.15s ease;
}

.eaw-chat-msg-wrap:hover { background: var(--eaw-card-solid); }
.eaw-chat-msg-wrap--selected {
  background: var(--eaw-accent-light);
  outline: 1px solid var(--eaw-accent);
}

.eaw-chat-msg {
  display: flex;
  gap: 10px;
  align-items: flex-start;
}

.eaw-chat-msg--user { flex-direction: row-reverse; }

.eaw-chat-msg-avatar {
  flex-shrink: 0;
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: var(--eaw-card-solid);
  border: 1px solid var(--eaw-border);
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--eaw-muted);
}

.eaw-chat-msg--user .eaw-chat-msg-avatar {
  background: var(--eaw-accent);
  border-color: var(--eaw-accent);
  color: #fff;
}

.eaw-chat-msg--assistant .eaw-chat-msg-avatar {
  background: var(--eaw-accent-light);
  border-color: transparent;
  color: var(--eaw-accent);
}

.eaw-chat-msg-content {
  flex: 1;
  min-width: 0;
  max-width: 75%;
}

.eaw-chat-msg--user .eaw-chat-msg-content {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
}

.eaw-chat-msg-bubble {
  display: inline-block;
  padding: 8px 12px;
  border-radius: 12px;
  font-size: 13px;
  line-height: 1.5;
  word-break: break-word;
  background: var(--eaw-accent);
  color: #fff;
}

.eaw-chat-msg-bubble--assistant {
  background: var(--eaw-card);
  border: 1px solid var(--eaw-border);
  color: var(--eaw-text);
  border-left-width: 3px;
  border-left-color: var(--eaw-accent);
}

.eaw-chat-msg-answer { margin-bottom: 6px; }

.eaw-chat-msg-tag { flex-shrink: 0; }

.eaw-chat-msg-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 4px;
}

.eaw-chat-msg--user .eaw-chat-msg-meta { justify-content: flex-end; }

.eaw-chat-msg-time {
  font-size: 11px;
  color: var(--eaw-muted);
}

.eaw-chat-msg-status {
  font-size: 11px;
  color: var(--eaw-muted);
}

.eaw-chat-main-placeholder {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  color: var(--eaw-muted);
  gap: 8px;
}

.eaw-chat-main-placeholder p { margin: 0; font-size: 13px; }

/* 右栏：执行详情（点击消息时滑入） */
.eaw-chat-detail {
  width: 0;
  flex-shrink: 0;
  overflow: hidden;
  transition: width 0.2s ease;
  background: var(--eaw-card);
}

.eaw-chat-detail--visible {
  width: 420px;
  border-left: 1px solid var(--eaw-border);
}

.eaw-chat-detail-panel {
  height: 100%;
  overflow-y: auto;
}

.eaw-chat-detail-placeholder {
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  color: var(--eaw-muted);
  gap: 8px;
}

.eaw-chat-detail-placeholder p { margin: 0; font-size: 13px; }
</style>
