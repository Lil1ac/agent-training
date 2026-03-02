<template>
  <div class="workflow-chat-panel">
    <div class="chat-section-header">
      <div class="chat-section-title-row">
        <el-icon class="chat-section-title-icon" :size="18"><ChatDotRound /></el-icon>
        <h4 class="chat-section-title">对话</h4>
      </div>
      <span class="chat-section-hint">Enter 发送 · Shift+Enter 换行</span>
    </div>
    <div class="chat-messages scrollable" ref="messagesScrollRef">
      <template v-for="(msg, idx) in messages" :key="idx">
        <div :class="['chat-message', 'chat-message--' + msg.role]">
          <div class="chat-message__role-row">
            <el-icon class="chat-message__role-icon" :size="12">
              <User v-if="msg.role === 'user'" />
              <Service v-else />
            </el-icon>
            <span class="chat-message__role">{{ msg.role === 'user' ? '我' : '助手' }}</span>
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
        <div class="chat-empty-state__icon" aria-hidden="true">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.25" stroke-linecap="round" stroke-linejoin="round">
            <path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z" />
          </svg>
        </div>
        <p class="chat-empty-state__title">暂无对话</p>
        <p class="chat-empty-state__desc">在下方输入消息并发送，开始与工作流对话</p>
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
import { ChatDotRound, User, Service, Promotion, VideoPause } from '@element-plus/icons-vue'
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
/* 实训系统主题：与全局 --el-color-primary #00B578、--primary-light 一致 */
.workflow-chat-panel {
  --chat-bg: var(--bg-color, #f5f7fa);
  --chat-surface: var(--card-bg, #ffffff);
  --chat-border: var(--card-border, #e8ecf0);
  --chat-text: var(--text-color, #1a1a1a);
  --chat-text-muted: var(--text-color-secondary, #5c6b7a);
  --chat-accent: var(--el-color-primary);
  --chat-radius: var(--el-border-radius-base, 10px);
  --chat-radius-sm: 8px;
  --chat-space-xs: 6px;
  --chat-space-sm: 10px;
  --chat-space-md: 16px;
  --chat-space-lg: 20px;
  --chat-space-xl: 24px;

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
  align-items: center;
  justify-content: space-between;
  gap: var(--chat-space-sm);
  padding-bottom: var(--chat-space-sm);
  border-bottom: 1px solid var(--chat-border);
}

.chat-section-title-row {
  display: flex;
  align-items: center;
  gap: var(--chat-space-xs);
}

.chat-section-title-icon {
  color: var(--chat-text-muted);
}

.chat-section-title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--chat-text);
  letter-spacing: -0.02em;
}

.chat-section-hint {
  font-size: 11px;
  color: var(--chat-text-muted);
  letter-spacing: 0.02em;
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
  border-color: var(--el-color-primary-light-5, rgba(0, 181, 120, 0.35));
  box-shadow: 0 0 0 1px var(--el-color-primary-light-7, rgba(0, 181, 120, 0.2));
}

.chat-message {
  display: flex;
  flex-direction: column;
  gap: var(--chat-space-xs);
  max-width: 92%;
  transition: opacity 0.2s ease;
}

.chat-message--user {
  align-self: flex-end;
  align-items: flex-end;
}

.chat-message--assistant {
  align-self: flex-start;
  align-items: flex-start;
}

.chat-message__role-row {
  display: flex;
  align-items: center;
  gap: 4px;
}

.chat-message__role-icon {
  color: var(--chat-text-muted);
}

.chat-message__role {
  font-size: 11px;
  font-weight: 600;
  text-transform: uppercase;
  letter-spacing: 0.06em;
  color: var(--chat-text-muted);
}

.chat-message--user .chat-message__role {
  color: var(--el-color-primary);
}

.chat-message__bubble {
  padding: var(--chat-space-sm) var(--chat-space-md);
  border-radius: var(--chat-radius-sm);
  line-height: 1.58;
  font-size: 13px;
  transition: box-shadow 0.2s ease;
}

.chat-message--user .chat-message__bubble {
  background: var(--el-color-primary);
  color: #fff;
  border-bottom-right-radius: 4px;
  box-shadow: 0 1px 2px rgba(0, 181, 120, 0.2);
}

.chat-message--assistant .chat-message__bubble {
  background: var(--chat-surface);
  color: var(--chat-text);
  border-bottom-left-radius: 4px;
  border: 1px solid var(--chat-border);
}

.chat-message__bubble--streaming {
  border-color: var(--el-color-primary-light-5, rgba(0, 181, 120, 0.35));
  background: var(--primary-light, rgba(0, 181, 120, 0.06));
  box-shadow: 0 0 0 1px var(--el-color-primary-light-7, rgba(0, 181, 120, 0.2));
}

/* 等待助手回答时的「...」动态显示 */
.chat-typing-dots {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-top: 6px;
  margin-left: 2px;
  min-height: 14px;
}

.chat-typing-dots__dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--el-color-primary);
  animation: chat-typing-bounce 1.4s ease-in-out infinite both;
}

.chat-typing-dots__dot:nth-child(2) {
  animation-delay: 0.16s;
}

.chat-typing-dots__dot:nth-child(3) {
  animation-delay: 0.32s;
}

@keyframes chat-typing-bounce {
  0%, 60%, 100% {
    transform: translateY(0);
    opacity: 0.6;
  }
  30% {
    transform: translateY(-5px);
    opacity: 1;
  }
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
}

.chat-message--user .chat-message__content :deep(pre),
.chat-message--user .chat-message__content :deep(code) {
  background: rgba(255, 255, 255, 0.2);
}

.chat-empty-state {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: var(--chat-space-xl) var(--chat-space-lg);
  text-align: center;
  border-radius: var(--chat-radius-sm);
  background: linear-gradient(180deg, transparent 0%, var(--primary-light) 100%);
}

.chat-empty-state__icon {
  width: 48px;
  height: 48px;
  color: var(--chat-text-muted);
  margin-bottom: var(--chat-space-md);
  opacity: 0.7;
}

.chat-empty-state__icon svg {
  width: 100%;
  height: 100%;
}

.chat-empty-state__title {
  margin: 0 0 var(--chat-space-xs);
  font-size: 14px;
  font-weight: 600;
  color: var(--chat-text-muted);
}

.chat-empty-state__desc {
  margin: 0;
  font-size: 12px;
  color: var(--chat-text-muted);
  max-width: 240px;
  line-height: 1.5;
  opacity: 0.9;
}

.chat-input-wrap {
  flex-shrink: 0;
  display: flex;
  gap: var(--chat-space-sm);
  align-items: flex-end;
  padding-top: var(--chat-space-xs);
}

.chat-input-wrap .chat-input { flex: 1; min-width: 0; }

.chat-input-wrap :deep(.el-textarea__inner) {
  resize: none;
  border-radius: var(--chat-radius-sm);
  border-color: var(--chat-border);
  background: var(--chat-surface);
  color: var(--chat-text);
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

.chat-input-wrap :deep(.el-textarea__inner:focus) {
  border-color: var(--el-color-primary);
  box-shadow: 0 0 0 1px var(--el-color-primary-light-7, rgba(0, 181, 120, 0.25));
}

.chat-send-btn {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 8px 14px;
  border-radius: var(--chat-radius-sm);
  font-size: 13px;
  font-weight: 500;
  transition: opacity 0.2s ease, transform 0.15s ease, background 0.2s ease;
}

.chat-send-btn__icon {
  font-size: 14px;
}

.chat-send-btn--primary {
  background: var(--el-color-primary);
  border: 1px solid var(--el-color-primary);
  color: #fff;
}

.chat-send-btn--primary:not(:disabled):hover {
  background: var(--el-color-primary-dark-2, #009966);
  border-color: var(--el-color-primary-dark-2, #009966);
  opacity: 1;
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

/* 响应式：移动端更紧凑、触控友好 */
@media (max-width: 768px) {
  .workflow-chat-panel {
    padding: var(--chat-space-sm);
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
    min-height: 0;
    padding: var(--chat-space-md);
    gap: var(--chat-space-md);
  }

  .chat-message__bubble {
    padding: var(--chat-space-sm) var(--chat-space-sm);
  }

  .chat-empty-state {
    padding: var(--chat-space-lg) var(--chat-space-md);
  }

  .chat-empty-state__icon {
    width: 40px;
    height: 40px;
    margin-bottom: var(--chat-space-sm);
  }

  .chat-input-wrap {
    flex-wrap: wrap;
  }

  .chat-send-btn {
    padding: 10px 16px;
  }
}
</style>
