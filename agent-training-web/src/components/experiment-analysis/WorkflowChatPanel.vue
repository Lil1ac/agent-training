<template>
  <div class="workflow-chat-panel">
    <header class="chat-section-header">
      <span class="chat-section-title">对话</span>
      <span class="chat-section-hint">Enter 发送 · Shift+Enter 换行</span>
    </header>
    <div class="chat-messages scrollable" ref="messagesScrollRef">
      <template v-for="(msg, idx) in messages" :key="idx">
        <div :class="['chat-message', 'chat-message--' + msg.role]">
          <div class="chat-message__meta">
            <el-icon class="chat-message__meta-icon" :size="12">
              <User v-if="msg.role === 'user'" />
              <Service v-else />
            </el-icon>
            <span class="chat-message__meta-label">{{ msg.role === 'user' ? '我' : '助手' }}</span>
          </div>
          <div
            :class="[
              'chat-message__bubble',
              { 'chat-message__bubble--streaming': msg.role === 'assistant' && loading && idx === messages.length - 1 }
            ]"
          >
            <div class="chat-message__content" v-html="msg.role === 'assistant' ? renderMarkdown(msg.content) : escapeHtml(msg.content)"></div>
            <div v-if="msg.role === 'assistant' && loading && idx === messages.length - 1" class="chat-typing-dots" aria-hidden="true">
              <span class="chat-typing-dots__dot"></span>
              <span class="chat-typing-dots__dot"></span>
              <span class="chat-typing-dots__dot"></span>
            </div>
          </div>
        </div>
      </template>
      <div v-if="messages.length === 0 && !loading" class="chat-empty-state">
        <p class="chat-empty-state__text">在下方输入并发送，开始对话</p>
      </div>
    </div>
    <div class="chat-input-wrap">
      <el-input
        :model-value="modelValue"
        @update:model-value="emit('update:modelValue', $event)"
        type="textarea"
        :rows="2"
        placeholder="输入消息…"
        :disabled="loading"
        class="chat-input"
        @keydown.enter="(e: KeyboardEvent) => { if (!e.shiftKey) { e.preventDefault(); emit('send') } }"
      />
      <el-button
        v-if="loading"
        class="chat-send-btn chat-send-btn--stop"
        @click="emit('stop')"
      >
        <el-icon class="chat-send-btn__icon"><VideoPause /></el-icon>
        <span>停止</span>
      </el-button>
      <el-button
        v-else
        class="chat-send-btn chat-send-btn--primary"
        :disabled="!modelValue?.trim()"
        @click="emit('send')"
      >
        <el-icon class="chat-send-btn__icon"><Promotion /></el-icon>
        <span>发送</span>
      </el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { User, Service, Promotion, VideoPause } from '@element-plus/icons-vue'
import { renderMarkdown } from '@/utils/markdown'

defineProps<{
  messages: { role: 'user' | 'assistant'; content: string }[]
  modelValue: string
  loading?: boolean
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void
  (e: 'send'): void
  (e: 'stop'): void
}>()

const messagesScrollRef = ref<HTMLElement | null>(null)

function escapeHtml(text: string): string {
  if (!text) return ''
  const div = document.createElement('div')
  div.textContent = text
  return div.innerHTML
}

defineExpose({ messagesScrollRef })
</script>

<style scoped>
/* 编辑/工具感：克制的配色、清晰层级、无渐变与卡通气泡 */
.workflow-chat-panel {
  --chat-bg: #f6f5f3;
  --chat-surface: #fefefe;
  --chat-border: #e4e2de;
  --chat-border-focus: #2c2c2c;
  --chat-text: #1c1c1c;
  --chat-text-muted: #6b6b6b;
  --chat-user-bg: #1c1c1c;
  --chat-assistant-border: #c9c6c0;
  --chat-radius: 6px;
  --chat-space-xs: 6px;
  --chat-space-sm: 12px;
  --chat-space-md: 16px;
  --chat-space-lg: 20px;

  display: flex;
  flex-direction: column;
  gap: var(--chat-space-md);
  flex: 1;
  min-height: 0;
  padding: var(--chat-space-sm) var(--chat-space-md);
  background: var(--chat-bg);
}

.chat-section-header {
  flex-shrink: 0;
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--chat-space-sm);
  padding-bottom: var(--chat-space-sm);
  border-bottom: 1px solid var(--chat-border);
}

.chat-section-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--chat-text);
  letter-spacing: 0.02em;
}

.chat-section-hint {
  font-size: 11px;
  color: var(--chat-text-muted);
  letter-spacing: 0.01em;
}

.chat-messages {
  flex: 1;
  min-height: 0;
  padding: var(--chat-space-lg);
  border: 1px solid var(--chat-border);
  border-radius: var(--chat-radius);
  background: var(--chat-surface);
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: var(--chat-space-lg);
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

.chat-messages:focus-within {
  border-color: var(--chat-border-focus);
  box-shadow: 0 0 0 1px var(--chat-border-focus);
}

.chat-message {
  display: flex;
  flex-direction: column;
  gap: var(--chat-space-xs);
  max-width: 88%;
}

.chat-message--user {
  align-self: flex-end;
  align-items: flex-end;
}

.chat-message--assistant {
  align-self: flex-start;
  align-items: flex-start;
}

.chat-message__meta {
  display: flex;
  align-items: center;
  gap: 4px;
}

.chat-message__meta-icon {
  color: var(--chat-text-muted);
}

.chat-message__meta-label {
  font-size: 11px;
  font-weight: 500;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  color: var(--chat-text-muted);
}

.chat-message--user .chat-message__meta-label {
  color: var(--chat-text);
}

.chat-message__bubble {
  padding: var(--chat-space-sm) var(--chat-space-md);
  border-radius: var(--chat-radius);
  line-height: 1.6;
  font-size: 13px;
  transition: box-shadow 0.2s ease, border-color 0.2s ease;
}

.chat-message--user .chat-message__bubble {
  background: var(--chat-user-bg);
  color: var(--chat-surface);
  border: 1px solid var(--chat-user-bg);
}

.chat-message--assistant .chat-message__bubble {
  background: var(--chat-surface);
  color: var(--chat-text);
  border: 1px solid var(--chat-border);
  border-left-width: 3px;
  border-left-color: var(--chat-assistant-border);
}

.chat-message__bubble--streaming {
  border-left-color: var(--chat-border-focus);
  box-shadow: 0 0 0 1px var(--chat-border);
}

.chat-typing-dots {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-top: 6px;
  min-height: 14px;
}

.chat-typing-dots__dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--chat-text-muted);
  animation: chat-typing-bounce 1.2s ease-in-out infinite both;
}

.chat-typing-dots__dot:nth-child(2) { animation-delay: 0.15s; }
.chat-typing-dots__dot:nth-child(3) { animation-delay: 0.3s; }

@keyframes chat-typing-bounce {
  0%, 70%, 100% { transform: translateY(0); opacity: 0.5; }
  35% { transform: translateY(-4px); opacity: 1; }
}

.chat-message__content {
  word-break: break-word;
}

.chat-message__content :deep(p) { margin: 0 0 0.5em; }
.chat-message__content :deep(p:last-child) { margin-bottom: 0; }
.chat-message__content :deep(pre),
.chat-message__content :deep(code) {
  background: rgba(0, 0, 0, 0.06);
  border-radius: 4px;
  padding: 2px 6px;
  font-size: 12px;
  font-family: ui-monospace, 'SF Mono', Monaco, monospace;
}

.chat-message--user .chat-message__content :deep(pre),
.chat-message--user .chat-message__content :deep(code) {
  background: rgba(255, 255, 255, 0.18);
}

.chat-empty-state {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--chat-space-lg);
  text-align: center;
}

.chat-empty-state__text {
  margin: 0;
  font-size: 13px;
  color: var(--chat-text-muted);
  letter-spacing: 0.01em;
}

.chat-input-wrap {
  flex-shrink: 0;
  display: flex;
  gap: var(--chat-space-sm);
  align-items: flex-end;
}

.chat-input-wrap .chat-input { flex: 1; min-width: 0; }

.chat-input-wrap :deep(.el-textarea__inner) {
  resize: none;
  border-radius: var(--chat-radius);
  border: 1px solid var(--chat-border);
  background: var(--chat-surface);
  color: var(--chat-text);
  font-size: 13px;
  line-height: 1.5;
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

.chat-input-wrap :deep(.el-textarea__inner:focus) {
  border-color: var(--chat-border-focus);
  box-shadow: 0 0 0 1px var(--chat-border-focus);
  outline: none;
}

.chat-send-btn {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 8px 14px;
  border-radius: var(--chat-radius);
  font-size: 13px;
  font-weight: 500;
  transition: background 0.2s ease, border-color 0.2s ease, transform 0.1s ease;
}

.chat-send-btn__icon {
  font-size: 14px;
}

.chat-send-btn--primary {
  background: var(--chat-user-bg);
  border: 1px solid var(--chat-user-bg);
  color: var(--chat-surface);
}

.chat-send-btn--primary:not(:disabled):hover {
  background: #333;
  border-color: #333;
}

.chat-send-btn--primary:disabled {
  background: var(--chat-border);
  border-color: var(--chat-border);
  color: var(--chat-text-muted);
}

.chat-send-btn--stop {
  background: var(--chat-surface);
  border: 1px solid var(--chat-border);
  color: var(--chat-text);
}

.chat-send-btn--stop:hover {
  border-color: var(--chat-text-muted);
  background: var(--chat-bg);
}

.chat-send-btn:not(:disabled):active {
  transform: scale(0.98);
}

@media (max-width: 768px) {
  .workflow-chat-panel {
    padding: var(--chat-space-xs) var(--chat-space-sm);
    gap: var(--chat-space-sm);
  }

  .chat-section-header {
    flex-wrap: wrap;
    padding-bottom: var(--chat-space-xs);
  }

  .chat-section-hint {
    width: 100%;
    order: 3;
    margin-top: 2px;
  }

  .chat-messages {
    padding: var(--chat-space-md);
    gap: var(--chat-space-md);
  }

  .chat-message__bubble {
    padding: var(--chat-space-sm);
  }

  .chat-empty-state {
    padding: var(--chat-space-md);
  }

  .chat-send-btn {
    padding: 10px 14px;
  }
}
</style>
