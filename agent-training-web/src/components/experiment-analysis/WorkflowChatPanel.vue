<template>
  <div class="workflow-chat-panel">
    <header class="chat-section-header">
      <span class="chat-section-title">对话</span>
      <span class="chat-section-hint">最多参考最近 4 轮</span>
      <el-button size="small" :disabled="loading || messages.length === 0"
        title="开启新会话，运行记录仍然保留" @click="emit('newChat')">新建对话</el-button>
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
            <template v-if="msg.role === 'assistant'">
              <div v-if="getAssistantThinkBlocks(msg.content).length > 0" class="chat-message__think">
                <div class="chat-message__think-title">思考链</div>
                <div
                  v-for="(block, bi) in getAssistantThinkBlocks(msg.content)"
                  :key="bi"
                  class="chat-message__think-body"
                  v-html="renderMarkdown(block)"
                />
              </div>
              <div class="chat-message__answer">
                <div class="chat-message__answer-title">回答</div>
                <div class="chat-message__content" v-html="renderMarkdown(getAssistantAnswerText(msg.content) || '(无输出)')" />
              </div>
            </template>
            <div v-else class="chat-message__content" v-html="escapeHtml(msg.content)"></div>
            <div v-if="msg.role === 'assistant' && loading && idx === messages.length - 1" class="chat-typing-dots" aria-hidden="true">
              <span class="chat-typing-dots__dot"></span>
              <span class="chat-typing-dots__dot"></span>
              <span class="chat-typing-dots__dot"></span>
            </div>
          </div>
        </div>
      </template>
      <div v-if="messages.length === 0 && !loading" class="chat-empty-state">
        <p class="chat-empty-state__text">{{ runHint || '发送消息开始对话' }}</p>
      </div>
    </div>
    <div v-if="inputList.length > 0 || hasFileUpload" class="chat-vars">
      <div class="chat-vars__title">自定义变量</div>
      <div v-for="param in inputList" :key="param.key" class="chat-var-row">
        <span class="chat-var-label" :title="param.label || param.key">
          {{ param.label || param.key }}<i v-if="param.required">*</i>
        </span>
        <el-select v-if="param.controlType === 'select'" v-model="param.value" placeholder="请选择" class="chat-var-control" clearable>
          <el-option v-for="opt in (param.options || [])" :key="opt" :label="opt" :value="opt" />
        </el-select>
        <el-input-number
          v-else-if="param.controlType === 'number'"
          v-model="param.value"
          class="chat-var-control"
          controls-position="right"
        />
        <el-switch v-else-if="param.controlType === 'checkbox'" v-model="param.value" class="chat-var-switch" />
        <el-input
          v-else-if="param.controlType === 'paragraph'"
          v-model="param.value"
          type="textarea"
          :rows="2"
          class="chat-var-control"
          clearable
        />
        <el-input v-else v-model="param.value" class="chat-var-control" clearable />
      </div>
      <div v-if="hasFileUpload" class="chat-file-upload">
        <WorkflowFileUpload
          :uploaded-file-name="uploadedFileName"
          :loading="fileUploadLoading"
          @upload="emit('fileUpload', $event)"
          @clear="emit('fileClear')"
        />
      </div>
    </div>
    <div class="chat-input-wrap">
      <el-input
        :model-value="modelValue"
        @update:model-value="emit('update:modelValue', $event)"
        type="textarea"
        :rows="2"
        placeholder="输入消息，Shift + Enter 换行"
        :disabled="loading"
        class="chat-input"
        aria-label="对话消息"
        @keydown.enter="onMessageEnter"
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
        :disabled="!canRun || !modelValue?.trim()"
        :title="runHint || undefined"
        @click="emit('send')"
      >
        <el-icon class="chat-send-btn__icon"><Promotion /></el-icon>
        <span>发送</span>
      </el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { nextTick, onMounted, ref, watch } from 'vue'
import { User, Service, Promotion, VideoPause } from '@element-plus/icons-vue'
import { renderMarkdown } from '@/utils/markdown'
import { extractAllThinkBlocks, getDisplayableResultText, stripThinkFromText } from '@/utils/traceOutput'
import WorkflowFileUpload from './WorkflowFileUpload.vue'

interface ChatInputParam {
  key: string
  value: any
  fixedKey?: boolean
  label?: string
  required?: boolean
  controlType?: 'text-input' | 'paragraph' | 'select' | 'number' | 'checkbox'
  options?: string[]
}

// 中文输入法确认候选词和 Shift + Enter 换行时不触发发送。
function onMessageEnter(event: KeyboardEvent) {
  if (event.isComposing || event.shiftKey) return
  event.preventDefault()
  if (props.canRun && !props.loading && props.modelValue?.trim()) emit('send')
}

const props = withDefaults(
  defineProps<{
    messages: { role: 'user' | 'assistant'; content: string }[]
    modelValue: string
    canRun: boolean
    runHint?: string
    loading?: boolean
    inputList?: ChatInputParam[]
    hasFileUpload?: boolean
    uploadedFileName?: string
    fileUploadLoading?: boolean
  }>(),
  {
    inputList: () => [],
    hasFileUpload: false,
    uploadedFileName: '',
    fileUploadLoading: false,
  }
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void
  (e: 'send'): void
  (e: 'newChat'): void
  (e: 'stop'): void
  (e: 'fileUpload', file: File): void
  (e: 'fileClear'): void
}>()

const messagesScrollRef = ref<HTMLElement | null>(null)

function showLatestMessage() {
  const area = messagesScrollRef.value
  if (area) area.scrollTop = area.scrollHeight
}

onMounted(showLatestMessage)
watch(
  [() => props.messages.length, () => props.messages[0],
    () => props.messages[props.messages.length - 1]?.content, () => props.loading],
  ([count, first], [previousCount, previousFirst]) => {
    const area = messagesScrollRef.value
    if (!area) return
    // 在本轮内容渲染前判断位置。主动发问或切换会话时定位到最新一轮，
    // 如果等待期间已经向上翻阅，后续回复和加载状态变化不打断阅读。
    const changedTurn = count !== previousCount || first !== previousFirst
    const nearBottom = area.scrollHeight - area.clientHeight - area.scrollTop <= 16
    if (changedTurn || nearBottom) void nextTick(showLatestMessage)
  }
)

function escapeHtml(text: string): string {
  if (!text) return ''
  const div = document.createElement('div')
  div.textContent = text
  return div.innerHTML
}

function getAssistantThinkBlocks(text: string): string[] {
  return extractAllThinkBlocks(text || '')
}

function getAssistantAnswerText(text: string): string {
  const displayable = getDisplayableResultText(text || '')
  if (displayable) return displayable
  return stripThinkFromText(text || '')
}

defineExpose({ messagesScrollRef })
</script>

<style scoped>
/* 消息与发送按钮共用主题前景色，深色模式下反转对比。 */
.workflow-chat-panel {
  --chat-bg: var(--panel-bg);
  --chat-surface: var(--student-surface);
  --chat-border: var(--student-border);
  --chat-border-focus: var(--student-accent);
  --chat-text: var(--student-text);
  --chat-text-muted: var(--student-muted);
  --chat-user-bg: var(--student-accent);
  --chat-user-hover: var(--student-accent-hover);
  --chat-assistant-border: var(--student-border);
  --chat-radius: 12px;
  --chat-radius-lg: 14px;
  --chat-space-xs: 6px;
  --chat-space-sm: 12px;
  --chat-space-md: 12px;
  --chat-space-lg: 20px;
  --chat-primary: var(--student-accent);
  --chat-primary-light: var(--student-accent-soft);

  display: flex;
  flex-direction: column;
  gap: var(--chat-space-md);
  flex: 1 0 auto;
  min-height: 310px;
  height: 100%;
  box-sizing: border-box;
  border-radius: var(--chat-radius-lg);
  padding: var(--chat-space-sm) var(--chat-space-md);
  background: var(--chat-bg);
}

.chat-section-header {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 6px;
  padding-bottom: var(--chat-space-sm);
  border-bottom: 1px solid var(--chat-border);
}

.chat-section-title {
  flex: none;
  font-size: 14px;
  font-weight: 700;
  color: var(--chat-primary);
  letter-spacing: 0.02em;
}

.chat-section-hint {
  font-size: 12px;
  color: var(--chat-text-muted);
  letter-spacing: 0.01em;
}

.chat-vars {
  flex-shrink: 0;
  max-height: min(36%, 230px);
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: var(--chat-space-xs);
  padding: var(--chat-space-sm);
  background: var(--chat-surface);
  border: 1px solid var(--chat-border);
  border-radius: var(--chat-radius);
}

.chat-vars__title {
  font-size: 12px;
  font-weight: 700;
  color: var(--chat-text-muted);
}

.chat-var-row {
  display: flex;
  align-items: center;
  gap: var(--chat-space-xs);
}

.chat-var-label {
  width: 88px;
  flex-shrink: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  color: var(--chat-text);
}

.chat-var-label i {
  margin-left: 2px;
  color: var(--status-fail-color);
  font-style: normal;
}

.chat-var-control {
  flex: 1;
  min-width: 0;
}

.chat-var-switch {
  flex: 1;
  justify-content: flex-start;
}

.chat-file-upload {
  margin-top: var(--chat-space-xs);
}

.chat-messages {
  flex: 1;
  min-height: 80px;
  padding: var(--chat-space-md);
  border-radius: var(--chat-radius);
  background: var(--chat-surface);
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 4px;
  box-shadow: var(--portal-shadow);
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
  color: var(--workbench-on-accent);
  border: none;
  box-shadow: 0 3px 12px var(--portal-focus);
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
  background: var(--chat-primary);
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

.chat-message__think {
  margin-bottom: 10px;
  border: 1px solid var(--student-border);
  background: var(--panel-bg);
  border-radius: 4px;
  padding: 8px 10px;
}

.chat-message__think-title,
.chat-message__answer-title {
  font-size: 11px;
  font-weight: 600;
  color: var(--chat-text-muted);
  margin-bottom: 6px;
  letter-spacing: 0.02em;
}

.chat-message__think-body {
  font-size: 12px;
  color: var(--text-color-secondary);
}

.chat-message__think-body + .chat-message__think-body {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed var(--student-border);
}

.chat-message__answer {
  border-top: 1px solid var(--student-border);
  padding-top: 8px;
}

.chat-message__content :deep(p) { margin: 0 0 0.5em; }
.chat-message__content :deep(p:last-child) { margin-bottom: 0; }
/* ── TTS 朗读按钮 ── */
/* ── 无障碍：尊重 reduced-motion ── */
@media (prefers-reduced-motion: reduce) {
  .chat-typing-dots__dot { animation: none; opacity: 0.7; }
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
  border-radius: var(--chat-radius-lg);
  border: 1px solid var(--chat-border);
  background: var(--chat-surface);
  color: var(--chat-text);
  font-size: 13px;
  line-height: 1.5;
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
  box-shadow: var(--portal-shadow);
}

.chat-input-wrap :deep(.el-textarea__inner:focus) {
  border-color: var(--chat-primary);
  box-shadow: 0 0 0 2px var(--portal-focus);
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
  border: none;
  color: var(--workbench-on-accent);
  box-shadow: 0 2px 6px var(--portal-focus);
}

.chat-send-btn--primary:not(:disabled):hover {
  background: var(--chat-user-hover);
  box-shadow: 0 4px 10px var(--portal-focus);
  transform: translateY(-1px);
}

.chat-send-btn--primary:disabled {
  background: var(--chat-border);
  color: var(--chat-text-muted);
}

.chat-send-btn--stop {
  background: var(--chat-surface);
  border: 1px solid var(--chat-border);
  color: var(--chat-text);
}

.chat-send-btn--stop:hover {
  border-color: var(--chat-text-muted);
  background: var(--student-hover);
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

  .chat-section-hint { font-size: 11px; }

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
