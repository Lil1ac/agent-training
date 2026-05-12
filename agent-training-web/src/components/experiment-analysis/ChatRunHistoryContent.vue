<template>
  <div class="chat-run-history" v-loading="traceListLoading">
    <div class="chat-run-history__layout">
      <div class="chat-run-history__left">
        <div class="chat-run-history__strip-header">
          <span class="chat-run-history__strip-title">会话</span>
          <span class="chat-run-history__strip-hint">点击查看对话，再点某条问答查看该轮工作流</span>
        </div>
        <div v-if="!traceListLoading && conversationGroups.length === 0" class="chat-run-history__empty">
          <div class="chat-run-history__empty-icon">
            <el-icon :size="32"><ChatDotRound /></el-icon>
          </div>
          <p class="chat-run-history__empty-title">暂无运行记录</p>
          <p class="chat-run-history__empty-desc">执行对话后，会话将显示在此处</p>
        </div>
        <div v-else class="chat-run-history__session-list">
          <div
            v-for="(group, idx) in conversationGroups"
            :key="group.key"
            class="chat-run-history__session-row"
            :class="{ selected: selectedSessionKey === group.key }"
            @click="selectSession(group)"
          >
            <span class="chat-run-history__session-dot" :class="`chat-run-history__session-dot--${(group.lastStatus || '').toLowerCase()}`" />
            <span class="chat-run-history__session-preview" :title="sessionPreviewFull(group)">{{ sessionPreview(group) }}</span>
            <span class="chat-run-history__session-meta">共 {{ group.traces.length }} 轮</span>
            <span class="chat-run-history__session-time">{{ formatSessionTime(group) }}</span>
          </div>
        </div>
        <div v-if="traceTotal > 0" class="chat-run-history__footer">
          <el-pagination
            size="small"
            layout="prev, pager, next"
            :total="traceTotal"
            :page-size="tracePageSize"
            :current-page="tracePage"
            class="chat-run-history__pagination"
            @current-change="$emit('tracePageChange', $event)"
          />
          <span class="chat-run-history__footer-info">共 {{ traceTotal }} 条记录</span>
        </div>
      </div>
      <div class="chat-run-history__right">
        <template v-if="selectedGroup">
          <div class="chat-run-history__conversation">
            <div class="chat-run-history__conversation-header">
              <span class="chat-run-history__conversation-title">对话记录</span>
              <span class="chat-run-history__conversation-meta">共 {{ selectedGroup.traces.length }} 轮</span>
            </div>
            <div class="chat-run-history__qa-list">
              <div
                v-for="(t, qidx) in selectedGroup.traces"
                :key="t.id"
                class="chat-run-history__qa-row"
                :class="{ active: detailTrace?.id === t.id }"
                @click="$emit('openRunDetail', t)"
              >
                <div class="chat-run-history__qa-turn">
                  <span class="chat-run-history__qa-label">问</span>
                  <span class="chat-run-history__qa-text">{{ getTraceUserQuestion(t) }}</span>
                </div>
                <div class="chat-run-history__qa-turn chat-run-history__qa-turn--assistant">
                  <span class="chat-run-history__qa-label">答</span>
                  <span class="chat-run-history__qa-text">{{ getTraceAssistantAnswer(t) }}</span>
                </div>
                <div class="chat-run-history__qa-meta">
                  {{ t.durationMs ?? 0 }} ms
                  <el-tag v-if="t.status" size="small" :type="getStatusTagType(t.status)" class="chat-run-history__qa-status">{{ traceStatusLabel(t.status) }}</el-tag>
                </div>
              </div>
            </div>
          </div>
          <div v-if="detailTrace" class="chat-run-history__detail">
            <div class="chat-run-history__detail-header">
              <span class="chat-run-history__detail-title">该轮工作流执行</span>
            </div>
            <ExecutionDetailPanel
              v-if="hasNodeSteps(detailTrace)"
              :trace="detailTrace"
              :task-name="taskNameForDetail"
              :feedback-loading="feedbackLoading"
              :dify-app-mode="difyAppMode"
              class="chat-run-history__detail-panel"
              @fill-inputs-from-trace="$emit('fillInputsFromTrace', detailTrace)"
              @set-feedback="(id, fb) => $emit('setFeedback', id, fb)"
            />
            <TraceDetailFallback
              v-else
              :trace="detailTrace"
              :task-name="taskNameForDetail"
              :feedback-loading="feedbackLoading"
              class="chat-run-history__detail-panel"
              @fill-inputs-from-trace="$emit('fillInputsFromTrace', detailTrace)"
              @set-feedback="(id, fb) => $emit('setFeedback', id, fb)"
            />
          </div>
        </template>
        <div v-else class="chat-run-history__placeholder">
          <el-icon class="chat-run-history__placeholder-icon"><ChatDotRound /></el-icon>
          <p>点击左侧会话查看对话记录</p>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ChatDotRound } from '@element-plus/icons-vue'
import { traceStatusLabel, traceInputPreview, traceInputPreviewFull, getStatusTagType, formatDateTime } from '@/utils/executionTraceFormat'
import { hasNodeSteps } from '@/utils/executionTraceParse'
import type { ExecutionTrace } from '@/api/types'
import ExecutionDetailPanel from './ExecutionDetailPanel.vue'
import TraceDetailFallback from './TraceDetailFallback.vue'

const props = defineProps<{
  traceList: ExecutionTrace[]
  traceListLoading: boolean
  traceTotal: number
  tracePage: number
  tracePageSize: number
  detailTrace: ExecutionTrace | null
  /** 当前任务名，供执行详情页头展示 */
  taskName?: string
  feedbackLoading?: boolean
  /** Dify 应用模式（如 advanced-chat），用于判定聊天工作流及 LLM 展示 */
  difyAppMode?: string
  /** 画布节点列表（工作台传入，供扩展） */
  workflowNodes?: unknown
}>()

const taskNameForDetail = computed(() => props.taskName?.trim() || '')

const emit = defineEmits<{
  (e: 'tracePageChange', page: number): void
  (e: 'openRunDetail', trace: ExecutionTrace): void
  (e: 'fillInputsFromTrace', trace: ExecutionTrace): void
  (e: 'setFeedback', traceId: string, feedback: 'satisfied' | 'unsatisfied'): void
  (e: 'clearDetailTrace'): void
}>()

const chatPreviewOpt = { isChatWorkflow: true }

interface ConversationGroup {
  key: string
  traces: ExecutionTrace[]
  lastStatus: string
  lastCreatedAt: string | undefined
}

const conversationGroups = computed<ConversationGroup[]>(() => {
  const list = props.traceList ?? []
  const map = new Map<string, ExecutionTrace[]>()
  for (const t of list) {
    const key = (t.conversationId && t.conversationId.trim()) ? t.conversationId.trim() : t.id
    if (!map.has(key)) map.set(key, [])
    map.get(key)!.push(t)
  }
  const groups: ConversationGroup[] = []
  for (const [key, traces] of map) {
    const sorted = [...traces].sort((a, b) => {
      const at = a.createdAt ? new Date(a.createdAt).getTime() : 0
      const bt = b.createdAt ? new Date(b.createdAt).getTime() : 0
      return at - bt
    })
    const last = sorted[sorted.length - 1]
    groups.push({
      key,
      traces: sorted,
      lastStatus: last?.status ?? '',
      lastCreatedAt: last?.createdAt
    })
  }
  groups.sort((a, b) => {
    const at = a.lastCreatedAt ? new Date(a.lastCreatedAt).getTime() : 0
    const bt = b.lastCreatedAt ? new Date(b.lastCreatedAt).getTime() : 0
    return bt - at
  })
  return groups
})

const selectedSessionKey = ref<string | null>(null)

const selectedGroup = computed<ConversationGroup | null>(() => {
  if (!selectedSessionKey.value) return null
  return conversationGroups.value.find(g => g.key === selectedSessionKey.value) ?? null
})

// 切换会话时清除详情，只有用户主动点某条 Q&A 才填充 detailTrace
watch(selectedSessionKey, () => {
  emit('clearDetailTrace')
})

function selectSession(group: ConversationGroup) {
  selectedSessionKey.value = group.key
}

function sessionPreview(group: ConversationGroup): string {
  const first = group.traces[0]
  if (!first) return '对话'
  return traceInputPreview(first, 18, chatPreviewOpt)
}

function sessionPreviewFull(group: ConversationGroup): string {
  const first = group.traces[0]
  if (!first) return '(无)'
  return traceInputPreviewFull(first, chatPreviewOpt)
}

function formatSessionTime(group: ConversationGroup): string {
  if (!group.lastCreatedAt) return ''
  return formatDateTime(group.lastCreatedAt)
}

function getTraceUserQuestion(trace: ExecutionTrace): string {
  const inp = trace.inputs
  if (inp && typeof inp === 'object') {
    const query = (inp as Record<string, unknown>).query
    if (query != null) {
      const s = String(query).trim()
      if (s) return s.length > 120 ? s.slice(0, 120) + '…' : s
    }
    const firstText = Object.entries(inp).find(([k, v]) => k !== 'system_prompt' && v != null && String(v).trim())
    if (firstText) {
      const s = String(firstText[1]).trim()
      if (s) return s.length > 120 ? s.slice(0, 120) + '…' : s
    }
  }
  // Fall back to pre-computed inputPreview from list API
  if (trace.inputPreview) {
    const s = trace.inputPreview
    return s.length > 120 ? s.slice(0, 120) + '…' : s
  }
  return '（该轮未记录用户问题）'
}

function getTraceAssistantAnswer(trace: ExecutionTrace): string {
  const out = trace.outputs
  if (out && typeof out === 'object') {
    const o = out as Record<string, unknown>
    const text = o.text ?? o.answer ?? o.result
    if (typeof text === 'string' && text.trim()) return text.length > 200 ? text.slice(0, 200) + '…' : text
    if (Array.isArray(text) && text.length > 0 && typeof text[0] === 'string') return String(text[0]).slice(0, 200) + (text[0].length > 200 ? '…' : '')
  }
  // Fall back to pre-computed outputPreview from list API
  if (trace.outputPreview) {
    const s = trace.outputPreview
    return s.length > 200 ? s.slice(0, 200) + '…' : s
  }
  return '(无回复)'
}
</script>

<style scoped>
.chat-run-history {
  --chr-bg: var(--bg-color, #f5f7fa);
  --chr-surface: var(--card-bg, #fff);
  --chr-border: var(--card-border, #e8ecf0);
  --chr-text: var(--text-color, #1a1a1a);
  --chr-muted: var(--text-color-secondary, #5c6b7a);
  --chr-accent: var(--el-color-primary);
  --chr-radius: var(--el-border-radius-base, 8px);
  --chr-space-sm: 8px;
  --chr-space-md: 12px;
  --chr-space-lg: 16px;

  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--chr-bg);
}

.chat-run-history__layout {
  display: flex;
  flex: 1;
  min-height: 0;
  gap: 0;
}

.chat-run-history__left {
  width: 280px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  border-right: 1px solid var(--chr-border);
  background: var(--chr-surface);
}

.chat-run-history__strip-header {
  padding: var(--chr-space-md) var(--chr-space-lg);
  border-bottom: 1px solid var(--chr-border);
}

.chat-run-history__strip-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--chr-text);
  display: block;
}

.chat-run-history__strip-hint {
  font-size: 11px;
  color: var(--chr-muted);
  margin-top: 4px;
  display: block;
}

.chat-run-history__empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: var(--chr-space-lg);
  text-align: center;
}

.chat-run-history__empty-icon {
  color: var(--chr-muted);
  margin-bottom: var(--chr-space-md);
  opacity: 0.8;
}

.chat-run-history__empty-title {
  margin: 0 0 4px;
  font-size: 14px;
  font-weight: 500;
  color: var(--chr-muted);
}

.chat-run-history__empty-desc {
  margin: 0;
  font-size: 12px;
  color: var(--chr-muted);
}

.chat-run-history__session-list {
  flex: 1;
  overflow-y: auto;
  padding: var(--chr-space-sm);
}

.chat-run-history__session-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  padding: var(--chr-space-md);
  border-radius: var(--chr-radius);
  cursor: pointer;
  transition: background 0.15s ease, border-color 0.15s ease;
  border: 1px solid transparent;
  margin-bottom: 4px;
}

.chat-run-history__session-row:hover {
  background: var(--primary-light, rgba(0, 181, 120, 0.06));
}

.chat-run-history__session-row.selected {
  background: var(--primary-light, rgba(0, 181, 120, 0.08));
  border-color: var(--chr-accent);
}

.chat-run-history__session-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.chat-run-history__session-dot--succeeded,
.chat-run-history__session-dot--success,
.chat-run-history__session-dot--completed {
  background: var(--chr-accent);
}

.chat-run-history__session-dot--failed,
.chat-run-history__session-dot--error,
.chat-run-history__session-dot--stopped {
  background: var(--el-color-danger);
}

.chat-run-history__session-dot--running,
.chat-run-history__session-dot--processing {
  background: var(--el-color-warning);
}

.chat-run-history__session-preview {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  color: var(--chr-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chat-run-history__session-meta {
  font-size: 11px;
  color: var(--chr-muted);
}

.chat-run-history__session-time {
  width: 100%;
  font-size: 11px;
  color: var(--chr-muted);
  margin-top: 2px;
}

.chat-run-history__footer {
  flex-shrink: 0;
  padding: var(--chr-space-md);
  border-top: 1px solid var(--chr-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--chr-space-sm);
}

.chat-run-history__pagination {
  flex: 1;
}

.chat-run-history__footer-info {
  font-size: 11px;
  color: var(--chr-muted);
}

.chat-run-history__right {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--chr-bg);
}

.chat-run-history__conversation {
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  border-bottom: 1px solid var(--chr-border);
  background: var(--chr-surface);
}

.chat-run-history__conversation-header {
  padding: var(--chr-space-md) var(--chr-space-lg);
  border-bottom: 1px solid var(--chr-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.chat-run-history__conversation-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--chr-text);
}

.chat-run-history__conversation-meta {
  font-size: 12px;
  color: var(--chr-muted);
}

.chat-run-history__qa-list {
  max-height: 280px;
  overflow-y: auto;
  padding: var(--chr-space-md);
}

.chat-run-history__qa-row {
  padding: var(--chr-space-md);
  border-radius: var(--chr-radius);
  margin-bottom: var(--chr-space-sm);
  border: 1px solid var(--chr-border);
  cursor: pointer;
  transition: background 0.15s ease, border-color 0.15s ease;
}

.chat-run-history__qa-row:hover {
  background: var(--primary-light, rgba(0, 181, 120, 0.06));
}

.chat-run-history__qa-row.active {
  border-color: var(--chr-accent);
  background: var(--primary-light, rgba(0, 181, 120, 0.08));
}

.chat-run-history__qa-turn {
  display: flex;
  gap: var(--chr-space-sm);
  margin-bottom: 6px;
}

.chat-run-history__qa-turn:last-of-type {
  margin-bottom: 0;
}

.chat-run-history__qa-label {
  flex-shrink: 0;
  font-size: 11px;
  font-weight: 600;
  color: var(--chr-accent);
  width: 18px;
}

.chat-run-history__qa-turn--assistant .chat-run-history__qa-label {
  color: var(--chr-muted);
}

.chat-run-history__qa-text {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  color: var(--chr-text);
  line-height: 1.45;
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
}

.chat-run-history__qa-meta {
  margin-top: 6px;
  font-size: 11px;
  color: var(--chr-muted);
  display: flex;
  align-items: center;
  gap: 8px;
}

.chat-run-history__qa-status {
  flex-shrink: 0;
}

.chat-run-history__detail {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.chat-run-history__detail-header {
  padding: var(--chr-space-md) var(--chr-space-lg);
  border-bottom: 1px solid var(--chr-border);
  background: var(--chr-surface);
}

.chat-run-history__detail-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--chr-text);
}

.chat-run-history__detail-panel {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}

.chat-run-history__placeholder {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: var(--chr-space-lg);
  text-align: center;
  color: var(--chr-muted);
}

.chat-run-history__placeholder-icon {
  font-size: 40px;
  margin-bottom: var(--chr-space-md);
  opacity: 0.6;
}

.chat-run-history__placeholder p {
  margin: 0;
  font-size: 14px;
}

@media (max-width: 768px) {
  .chat-run-history__layout {
    flex-direction: column;
  }

  .chat-run-history__left {
    width: 100%;
    max-height: 40%;
    border-right: none;
    border-bottom: 1px solid var(--chr-border);
  }

  .chat-run-history__qa-list {
    max-height: 200px;
  }
}
</style>
