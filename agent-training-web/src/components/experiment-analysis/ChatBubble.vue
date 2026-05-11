<template>
  <!-- 用户气泡 -->
  <div v-if="role === 'user'" class="chat-message chat-message--user">
    <div class="chat-message__meta">
      <el-icon class="chat-message__meta-icon" :size="12"><User /></el-icon>
      <span class="chat-message__meta-label">我</span>
    </div>
    <div class="chat-message__bubble">
      <div class="chat-message__content">{{ content }}</div>
    </div>
  </div>

  <!-- 助手气泡 -->
  <div v-else class="chat-message chat-message--assistant">
    <div class="chat-message__meta">
      <el-icon class="chat-message__meta-icon" :size="12"><Service /></el-icon>
      <span class="chat-message__meta-label">助手</span>
    </div>
    <div
      class="chat-message__bubble"
      :class="{ 'chat-message__bubble--selected': selected, 'chat-message__bubble--streaming': streaming }"
    >
      <!-- 流式输出 -->
      <template v-if="streaming">
        <div class="chat-message__content">{{ content }}</div>
        <div class="chat-typing-dots" aria-hidden="true">
          <span class="chat-typing-dots__dot"></span>
          <span class="chat-typing-dots__dot"></span>
          <span class="chat-typing-dots__dot"></span>
        </div>
      </template>
      <!-- 非流式：思考链 + 回答 -->
      <template v-else>
        <div v-if="thinkBlocks.length > 0" class="chat-message__think">
          <div
            class="chat-message__think-title"
            role="button"
            :aria-expanded="!collapsed"
            @click.stop="$emit('toggleThink')"
          >
            <el-icon class="chat-message__think-arrow" :class="{ 'chat-message__think-arrow--collapsed': collapsed }"><ArrowRight /></el-icon>
            <span>思考链</span>
            <span class="chat-message__think-hint">({{ collapsed ? '展开' : '折叠' }})</span>
          </div>
          <div v-show="!collapsed" class="chat-message__think-body-list">
            <div
              v-for="(block, bi) in thinkBlocks"
              :key="bi"
              class="chat-message__think-body"
              v-html="renderMarkdown(block)"
            />
          </div>
        </div>
        <div class="chat-message__answer">
          <div class="chat-message__answer-title">回答</div>
          <div class="chat-message__content" v-html="renderMarkdown(answerText)" />
        </div>
        <button v-if="clickable" type="button" class="chat-message__exec-btn" @click="$emit('click')">
          查看执行流
        </button>
        <slot name="extra" />
      </template>
    </div>
    <div v-if="meta" class="chat-message__time">{{ meta }}</div>
  </div>
</template>

<script setup lang="ts">
import { User, Service, ArrowRight } from '@element-plus/icons-vue'
import { renderMarkdown } from '@/utils/markdown'
import { extractAllThinkBlocks, getDisplayableResultText, stripThinkFromText } from '@/utils/traceOutput'

const props = defineProps<{
  role: 'user' | 'assistant'
  content: string
  meta?: string
  selected?: boolean
  clickable?: boolean
  streaming?: boolean
  collapsed?: boolean
}>()

defineEmits<{
  (e: 'click'): void
  (e: 'toggleThink'): void
}>()

const thinkBlocks = extractAllThinkBlocks(props.content)
const answerText = (() => {
  const d = getDisplayableResultText(props.content)
  return d || stripThinkFromText(props.content)
})()
</script>

<style scoped>
.chat-message {
  display: flex;
  flex-direction: column;
  gap: 2px;
  max-width: 80%;
}
.chat-message--user { align-self: flex-end; align-items: flex-end; }
.chat-message--assistant { align-self: flex-start; align-items: flex-start; }

.chat-message__meta {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 0 4px;
}
.chat-message__meta-icon { color: var(--chat-primary, #00B578); }
.chat-message__meta-label {
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  color: var(--chat-meta-color, #6b6560);
}

.chat-message__bubble {
  padding: 12px 16px;
  border-radius: 16px;
  line-height: 1.65;
  font-size: 13.5px;
  transition: box-shadow 0.2s ease;
  cursor: default;
}

.chat-message--user .chat-message__bubble {
  background: linear-gradient(135deg, var(--student-accent) 0%, var(--student-accent-hover) 100%);
  color: #ffffff;
  border: none;
  box-shadow: 0 4px 16px rgba(12, 92, 84, 0.22);
  border-bottom-right-radius: 4px;
}

.chat-message--assistant .chat-message__bubble {
  background: var(--card-bg);
  color: var(--student-text);
  border: 1px solid var(--student-border);
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.05);
  border-bottom-left-radius: 4px;
}

.chat-message__bubble--selected {
  outline: 2px solid var(--student-accent);
  box-shadow: 0 4px 20px rgba(12, 92, 84, 0.2);
}

/* 思考链 */
.chat-message__think {
  margin-bottom: 10px;
  border: 1px solid var(--card-border);
  background: var(--panel-bg);
  border-radius: 10px;
  padding: 10px 12px;
}
.chat-message__think-title {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 11px;
  font-weight: 600;
  color: var(--text-color-secondary);
  cursor: pointer;
  user-select: none;
  transition: color 0.15s ease;
}
.chat-message__think-title:hover { color: var(--student-accent); }
.chat-message__think-arrow {
  font-size: 12px;
  transition: transform 0.2s ease;
  color: var(--student-accent);
  flex-shrink: 0;
}
.chat-message__think-arrow--collapsed { transform: rotate(0deg); }
.chat-message__think-arrow:not(.chat-message__think-arrow--collapsed) { transform: rotate(90deg); }
.chat-message__think-hint { font-size: 10px; font-weight: 400; color: var(--text-color-secondary); margin-left: 2px; }
.chat-message__think-body-list { display: flex; flex-direction: column; gap: 0; }
.chat-message__answer-title { font-size: 11px; font-weight: 600; color: var(--student-accent); margin-bottom: 6px; letter-spacing: 0.02em; }
.chat-message__think-body { font-size: 12.5px; color: var(--text-color-secondary); }
.chat-message__think-body + .chat-message__think-body {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed var(--card-border);
}
.chat-message__answer { border-top: 1px solid var(--card-border); padding-top: 8px; }

.chat-message__content {
  word-break: break-word;
}

.chat-message__time {
  font-size: 11px;
  color: var(--text-color-secondary);
  margin-top: 2px;
}

/* 查看执行流按钮 */
.chat-message__exec-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-top: 10px;
  padding: 5px 12px;
  border: 1px solid var(--student-border);
  border-radius: 8px;
  background: var(--student-surface);
  color: var(--student-muted);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  transition: all 0.15s ease;
}
.chat-message__exec-btn:hover {
  background: rgba(12, 92, 84, 0.06);
  border-color: var(--student-accent);
  color: var(--student-accent);
}

.chat-message__content :deep(p) { margin: 0 0 0.5em; }
.chat-message__content :deep(p:last-child) { margin-bottom: 0; }
.chat-message__content :deep(pre),
.chat-message__content :deep(code) {
  background: rgba(12, 92, 84, 0.08);
  border-radius: 4px;
  padding: 2px 6px;
  font-size: 12px;
  font-family: ui-monospace, 'SF Mono', Monaco, monospace;
  color: var(--student-accent);
}
.chat-message--user .chat-message__content :deep(pre),
.chat-message--user .chat-message__content :deep(code) {
  background: rgba(255, 255, 255, 0.2);
  color: #f0fdf4;
}

/* 打字动画 */
.chat-typing-dots {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-top: 6px;
  min-height: 14px;
}
.chat-typing-dots__dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--student-accent);
  animation: chat-typing-bounce 1.2s ease-in-out infinite both;
}
.chat-typing-dots__dot:nth-child(2) { animation-delay: 0.15s; }
.chat-typing-dots__dot:nth-child(3) { animation-delay: 0.3s; }
@keyframes chat-typing-bounce {
  0%, 70%, 100% { transform: translateY(0); opacity: 0.5; }
  35% { transform: translateY(-4px); opacity: 1; }
}
</style>
