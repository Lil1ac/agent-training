<template>
  <div class="chat-run-history-conv">
    <!-- 聊天消息视图 -->
    <template v-if="!detailTrace">
      <div class="chrc-header">
        <button class="chrc-back-btn" @click="$emit('close')">
          <el-icon :size="16"><ArrowLeft /></el-icon>
          <span>返回会话列表</span>
        </button>
        <span class="chrc-header-title">对话记录</span>
        <span class="chrc-header-meta">本页 {{ traces.length }} 轮</span>
        <slot name="actions" />
      </div>

      <div class="chrc-messages">
        <template v-for="(t, idx) in traces" :key="t.id">
          <ChatBubble
            role="user"
            :content="getUserQuestionText(t)"
          />
          <ChatBubble
            role="assistant"
            :content="getAssistantFullAnswer(t)"
            :meta="`${formatRelativeTime(t.createdAt)} · ${formatDurationMs(t.durationMs)}`"
            :selected="selectedTraceId === t.id"
            :collapsed="collapsedThinkSet.has(idx)"
            clickable
            @click="$emit('openRunDetail', t)"
            @toggle-think="toggleThink(idx)"
          />
        </template>

        <div v-if="traces.length === 0" class="chat-empty-state">
          <p class="chat-empty-state__text">暂无对话记录</p>
        </div>
      </div>
    </template>

    <!-- 执行详情视图（替换聊天视图） -->
    <template v-else>
      <div class="chrc-detail-view">
        <div class="chrc-detail-header">
          <button class="chrc-back-btn" @click="$emit('closeRunDetail')">
            <el-icon :size="16"><ArrowLeft /></el-icon>
            <span>返回对话</span>
          </button>
          <span class="chrc-detail-title">执行详情</span>
        </div>
        <div class="chrc-detail-body">
          <ExecutionDetailPanel
            v-if="hasNodeSteps(detailTrace)"
            :trace="detailTrace"
            :task-name="taskName"
            :workflow-mode="workflowMode"
          />
          <TraceDetailFallback
            v-else
            :trace="detailTrace"
            :task-name="taskName"
          />
        </div>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { ArrowLeft } from '@element-plus/icons-vue'
import { hasNodeSteps } from '@/utils/executionTraceParse'
import { formatDurationMs } from '@/utils/executionTraceFormat'
import { formatRelativeTime } from '@/utils/timeFormat'
import type { ExecutionTrace } from '@/api/types'
import ChatBubble from './ChatBubble.vue'
import ExecutionDetailPanel from './ExecutionDetailPanel.vue'
import TraceDetailFallback from './TraceDetailFallback.vue'

const props = defineProps<{
  traces: ExecutionTrace[]
  detailTrace: ExecutionTrace | null
  selectedTraceId: string | null
  taskName?: string
  workflowMode?: string
}>()

const emit = defineEmits<{
  (e: 'close'): void
  (e: 'openRunDetail', trace: ExecutionTrace): void
  (e: 'closeRunDetail'): void
}>()

const collapsedThinkSet = ref<Set<number>>(new Set())

function toggleThink(idx: number) {
  const set = new Set(collapsedThinkSet.value)
  if (set.has(idx)) set.delete(idx)
  else set.add(idx)
  collapsedThinkSet.value = set
}

function getUserQuestionText(trace: ExecutionTrace): string {
  const inp = trace.inputs
  if (inp && typeof inp === 'object') {
    const query = (inp as Record<string, unknown>).query
    if (query != null) {
      const s = String(query).trim()
      if (s) return s
    }
    const firstText = Object.entries(inp).find(([k, v]) => k !== 'system_prompt' && v != null && String(v).trim())
    if (firstText) return String(firstText[1]).trim()
  }
  // Fall back to pre-computed inputPreview from list API
  if (trace.inputPreview) return trace.inputPreview
  return '（该轮未记录用户问题）'
}

function getAssistantFullAnswer(trace: ExecutionTrace): string {
  const out = trace.outputs
  if (out && typeof out === 'object') {
    const o = out as Record<string, unknown>
    const text = o.text ?? o.answer ?? o.result
    if (typeof text === 'string' && text.trim()) return text
  }
  // Fall back to pre-computed outputPreview from list API
  if (trace.outputPreview) return trace.outputPreview
  return ''
}

</script>

<style scoped>
.chat-run-history-conv {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: var(--panel-bg);
}

.chrc-header {
  flex-wrap: wrap;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 16px;
  background: var(--panel-surface);
  border-bottom: 1px solid var(--panel-border);
}

.chrc-back-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 5px 10px;
  border: 1px solid var(--panel-border);
  border-radius: 8px;
  background: transparent;
  color: var(--panel-muted);
  font-size: 12px;
  cursor: pointer;
  transition: all 0.15s ease;
}
.chrc-back-btn:hover {
  border-color: var(--panel-accent);
  color: var(--panel-accent);
  background: var(--student-accent-soft);
}

.chrc-header-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--panel-text);
}

.chrc-header-meta {
  font-size: 12px;
  color: var(--panel-muted);
  margin-left: auto;
}

.chrc-messages {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 20px 16px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

/* 每轮对话（用户+助手）作为一个整体，上下间距更大 */
.chrc-messages :deep(.chat-message-pair) {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-bottom: 20px;
}
.chrc-messages :deep(.chat-message-pair:last-child) {
  margin-bottom: 0;
}

.chat-empty-state {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 20px;
  text-align: center;
}
.chat-empty-state__text {
  margin: 0;
  font-size: 13px;
  color: var(--panel-muted);
}

/* 执行详情视图 */
.chrc-detail-view {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: var(--panel-bg);
}

.chrc-detail-header {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 16px;
  background: var(--panel-surface);
  border-bottom: 1px solid var(--panel-border);
}

.chrc-detail-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--panel-text);
}

.chrc-detail-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}
</style>
