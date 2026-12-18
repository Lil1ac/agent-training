<template>
  <div class="run-history-drawer-content" v-loading="traceListLoading">

    <!-- 聊天工作流视图：会话列表 + 对话记录（含执行详情覆盖层） -->
    <template v-if="isChatMode">
      <div class="eaw-chat-layout" :class="{ 'has-detail': selectedChatGroup }">
        <!-- 左栏：会话列表 -->
        <div class="eaw-chat-sidebar">
          <div class="eaw-chat-sidebar-header">
            <span class="eaw-chat-sidebar-title">会话</span>
          </div>
          <div v-if="!traceListLoading && chatConversationGroups.length === 0" class="eaw-chat-sidebar-empty">
            <p>暂无会话</p>
          </div>
          <div v-else class="eaw-chat-session-list">
            <button type="button"
              v-for="group in chatConversationGroups"
              :key="group.key"
              class="eaw-chat-session-item"
              :class="{ selected: selectedChatGroupKey === group.key }"
              :aria-pressed="selectedChatGroupKey === group.key"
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
                  <span class="eaw-chat-session-count">本页 {{ group.traces.length }} 轮</span>
                  <span class="eaw-chat-session-status" :class="`eaw-chat-session-status--${(group.lastStatus || '').toLowerCase()}`">
                    {{ traceStatusLabel(group.lastStatus) }}
                  </span>
                </div>
              </div>
            </button>
          </div>
          <el-pagination v-if="traceTotal > tracePageSize" small layout="prev, slot, next"
            :total="traceTotal" :page-size="tracePageSize" :current-page="tracePage"
            @current-change="$emit('tracePageChange', $event)">
            <span>{{ tracePage }} / {{ Math.ceil(traceTotal / tracePageSize) }}</span>
          </el-pagination>
        </div>

        <!-- 右栏：对话记录（选中会话后显示，含执行详情覆盖层） -->
        <div class="eaw-chat-main">
          <ChatRunHistoryConversation
            v-if="selectedChatGroup"
            :traces="selectedChatGroup.traces"
            :detail-trace="detailTrace"
            :selected-trace-id="selectedTraceId"
            :task-name="taskName"
            :workflow-mode="workflowMode"
            class="eaw-chat-conv"
            @close="selectedChatGroupKey = null"
            @open-run-detail="(t: ExecutionTrace) => $emit('openRunDetail', t)"
            @close-run-detail="$emit('clearDetailTrace')"
          >
            <template #actions>
              <el-button v-if="resumableId" type="primary" size="small"
                :disabled="resumeDisabled" title="从该会话最新成功的回答继续"
                @click="emit('resumeConversation', resumableId)">继续对话</el-button>
            </template>
          </ChatRunHistoryConversation>
          <div v-else class="eaw-chat-main-placeholder">
            <el-icon :size="40"><ChatLineRound /></el-icon>
            <p>选择一个会话</p>
          </div>
        </div>
      </div>
    </template>

    <!-- 普通工作流视图：版本轴 + 执行详情 -->
    <template v-else>
      <div class="eaw-history-layout" :class="{ 'has-detail': detailTrace }">
        <div class="eaw-history-left">
          <div class="eaw-version-strip-header">
            <span class="eaw-version-strip-title">运行列表</span>
            <span class="eaw-pagination-info">{{ traceTotal }} 条</span>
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
            <button
              v-for="(t, idx) in traceList"
              :key="t.id"
              type="button"
              class="eaw-trace-row"
              :class="{ selected: selectedTraceId === t.id }"
              :aria-pressed="selectedTraceId === t.id"
              @click="$emit('openRunDetail', t)"
            >
              <span class="trace-row-heading">
                <span class="trace-ordinal">#{{ (tracePage - 1) * tracePageSize + idx + 1 }}</span>
                <span class="trace-outcome" :class="'trace-outcome--' + getStatusTagType(t.status)">{{ traceStatusLabel(t.status) }}</span>
              </span>
              <span class="eaw-trace-preview" :title="tracePreviewFull(t)">{{ tracePreviewFull(t) || '无输入摘要' }}</span>
              <span class="trace-row-meta">
                <time :datetime="t.createdAt" :title="t.createdAt">{{ formatRelativeTime(t.createdAt) }}</time>
                <span>{{ formatDurationMs(t.durationMs) }}</span>
              </span>
            </button>
          </div>
          <div v-if="traceTotal > 0" class="eaw-history-footer">
            <el-pagination
              size="small"
              layout="prev, pager, next"
              :pager-count="5"
              :total="traceTotal"
              :page-size="tracePageSize"
              :current-page="tracePage"
              class="eaw-pagination"
              @current-change="$emit('tracePageChange', $event)"
            />
          </div>
        </div>
        <div class="eaw-history-right">
          <template v-if="detailTrace">
            <button type="button" class="trace-list-back" @click="$emit('clearDetailTrace')">‹ 返回运行列表</button>
            <ExecutionDetailPanel
              v-if="hasNodeSteps(detailTrace)"
              :trace="detailTrace"
              :task-name="taskNameForDetail"
              :workflow-mode="workflowMode"
            />
            <TraceDetailFallback
              v-else
              :trace="detailTrace"
              :task-name="taskNameForDetail"
            />
          </template>
          <div v-else class="eaw-detail-placeholder">
            <el-icon :size="28"><Tickets /></el-icon>
            <p>选择一条运行记录查看详情</p>
          </div>
        </div>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ChatDotRound, ChatLineRound, Tickets } from '@element-plus/icons-vue'
import { traceStatusLabel, getStatusTagType, formatDurationMs, traceInputPreviewFull } from '@/utils/executionTraceFormat'
import { formatRelativeTime } from '@/utils/timeFormat'
import { hasNodeSteps } from '@/utils/executionTraceParse'
import type { ExecutionTrace } from '@/api/types'
import { isChatWorkflow } from '@/utils/workflowChatUtils'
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
  detailTrace: ExecutionTrace | null
  /** 当前工作台任务名，供详情页头展示（与列表同源，避免显示「未知任务」） */
  taskName?: string
  /** 当前任务/视图的 工作流模式（如 chat），用于判定聊天工作流 */
  workflowMode?: string
  resumeMode?: 'standard' | 'experiment'
  resumeDisabled?: boolean
}>()

const chatPreviewOptions = computed(() => ({ isChatWorkflow: isChatWorkflow(props.workflowMode) }))

const taskNameForDetail = computed(() => props.taskName?.trim() || '')

function tracePreviewFull(trace: ExecutionTrace) {
  if (trace.inputPreview) return trace.inputPreview
  return traceInputPreviewFull(trace, chatPreviewOptions.value)
}

const emit = defineEmits<{
  (e: 'tracePageChange', page: number): void
  (e: 'openRunDetail', trace: ExecutionTrace): void
  (e: 'clearDetailTrace'): void
  (e: 'resumeConversation', id: string): void
}>()

const selectedTraceId = computed(() => props.detailTrace?.id ?? null)

/** 是否为聊天工作流模式 */
const isChatMode = computed(() => isChatWorkflow(props.workflowMode))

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

// 运行列表可能跨页或包含另一种实训模式。只传会话 ID，由 Lab 读取权威的最新成功轮次。
const resumableId = computed(() => {
  const traces = selectedChatGroup.value?.traces
  const last = traces?.[traces.length - 1]
  return props.resumeMode && last?.executionMode?.toLowerCase() === props.resumeMode
    ? last.conversationId || '' : ''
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
  // Try outputs object first (available in detail data), fall back to pre-computed outputPreview from list API
  const o = last.outputs as Record<string, unknown> | undefined
  const text = o?.text ?? o?.answer ?? o?.result ?? last.outputPreview
  if (typeof text === 'string' && text.trim()) return text.length > 40 ? text.slice(0, 40) + '…' : text
  // Try inputs object first, fall back to pre-computed inputPreview from list API
  const inp = last.inputs as Record<string, unknown> | undefined
  const query = inp?.query ?? last.inputPreview
  if (typeof query === 'string' && query.trim()) return query.length > 40 ? query.slice(0, 40) + '…' : query
  return '…'
}
</script>

<style scoped>
.run-history-drawer-content {
  --eaw-bg: var(--panel-bg);
  --eaw-card: var(--panel-surface);
  --eaw-card-solid: var(--panel-hover);
  --eaw-border: var(--panel-border);
  --eaw-text: var(--panel-text);
  --eaw-muted: var(--panel-muted);
  --eaw-accent: var(--panel-accent);
  --eaw-accent-light: var(--panel-accent-light);
  --eaw-radius: var(--panel-radius);
  --eaw-radius-sm: var(--panel-radius-sm);
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--eaw-bg);
}

.eaw-history-layout {
  display: grid; grid-template-columns: minmax(200px, 25%) minmax(0, 1fr);
  grid-template-rows: minmax(0, 1fr); gap: 16px; flex: 1; min-height: 0;
}
.eaw-history-left { display: flex; flex-direction: column; min-height: 0; min-width: 0; }
.eaw-version-strip-header { display: flex; align-items: baseline; justify-content: space-between; padding: 8px 5px 12px; }
.eaw-version-strip-title { color: var(--student-text); font-weight: 650; font-size: 14px; }
.eaw-trace-list-compact { flex: 1; overflow-y: auto; padding: 2px; }
.eaw-trace-row {
  display: grid; width: 100%; gap: 6px; margin-bottom: 6px; padding: 11px 12px;
  border: 1px solid var(--student-border); border-radius: 9px; cursor: pointer;
  text-align: start; font: inherit; background: var(--student-surface); color: var(--student-text);
}
.eaw-trace-row:hover { border-color: var(--workbench-node-border); }
.eaw-trace-row.selected { border-color: var(--student-accent); background: color-mix(in srgb, var(--student-accent) 5%, var(--student-surface)); }
.trace-row-heading, .trace-row-meta { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.trace-ordinal, .trace-row-meta { font-variant-numeric: tabular-nums; color: var(--student-muted); font-size: 12px; }
.trace-outcome { padding: 2px 7px; border-radius: 5px; background: var(--status-default-bg); color: var(--student-muted); font-size: 11px; }
.trace-outcome--success { background: var(--status-success-bg); color: var(--status-success-color); }
.trace-outcome--danger { background: var(--status-fail-bg); color: var(--status-fail-color); }
.trace-outcome--primary { background: var(--status-running-bg); color: var(--status-running-color); }
.eaw-trace-preview { font-size: 14px; font-weight: 600; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.trace-list-back { display: none; }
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
  background: var(--markdown-code-bg);
  color: var(--eaw-text);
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
  color: var(--status-fail-color);
  font-size: 13px;
}

.eaw-detail-pre {
  margin: 0;
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-word;
  padding: 12px;
  background: var(--markdown-code-bg);
  border-radius: 6px;
  border: 1px solid var(--eaw-border);
}

.run-history-drawer-content :deep(.eaw-history-right .markdown-body) {
  color: var(--eaw-text);
  position: relative;
  isolation: isolate;
  max-width: 100%;
  overflow: auto;
  box-sizing: border-box;
  word-break: break-word;
  overflow-wrap: break-word;
}

.run-history-drawer-content :deep(.eaw-history-right .markdown-body *) {
  max-width: 100%;
  box-sizing: border-box;
}

.run-history-drawer-content :deep(.eaw-history-right .markdown-body img) {
  display: block;
  max-width: 100% !important;
  height: auto !important;
  object-fit: contain;
}

.run-history-drawer-content :deep(.eaw-history-right .markdown-body table) {
  display: block;
  width: 100%;
  max-width: 100%;
  overflow-x: auto;
}

.run-history-drawer-content :deep(.eaw-history-right .markdown-body pre) {
  max-width: 100%;
  overflow-x: auto;
}

.run-history-drawer-content :deep(.eaw-history-right .markdown-body [style*='position:absolute']),
.run-history-drawer-content :deep(.eaw-history-right .markdown-body [style*='position: absolute']) {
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
  border: 0; width: 100%; background: transparent; font: inherit; text-align: start;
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
  color: var(--el-color-white);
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
  background: var(--status-success-bg);
  color: var(--status-success-color);
}

.eaw-chat-session-status--failed,
.eaw-chat-session-status--error {
  background: var(--status-fail-bg);
  color: var(--status-fail-color);
}

.eaw-chat-session-status--stopped {
  background: var(--panel-hover);
  color: var(--status-default-color);
}

.eaw-chat-session-status--running,
.eaw-chat-session-status--processing {
  background: var(--status-running-bg);
  color: var(--el-color-warning);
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
  color: var(--el-color-white);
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
  color: var(--el-color-white);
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
@media (max-width: 700px) {
  .eaw-history-layout { grid-template-columns: minmax(0, 1fr); }
  .eaw-history-layout:not(.has-detail) .eaw-history-right, .eaw-history-layout.has-detail .eaw-history-left,
  .eaw-chat-layout:not(.has-detail) .eaw-chat-main, .eaw-chat-layout.has-detail .eaw-chat-sidebar { display: none; }
  .eaw-chat-sidebar { width: 100%; }
  .trace-list-back { display: block; align-self: flex-start; margin: 6px; padding: 7px 10px; background: transparent; border: 0; font: inherit; color: var(--student-accent); cursor: pointer; }
}
</style>

<style>
.run-history-drawer.el-drawer { background: var(--student-shell-bg); }
.run-history-drawer .el-drawer__header { padding: 16px 22px; margin: 0; border-bottom: 1px solid var(--student-border); color: var(--student-text); background: var(--student-surface); }
.run-history-drawer .el-drawer__title { font-size: 18px; font-weight: 650; }
.run-history-drawer .el-drawer__body { padding: clamp(8px, 1.3vw, 18px); min-height: 0; }
</style>
