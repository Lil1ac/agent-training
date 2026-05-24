<template>
  <div class="workflow-chat-panel">
    <header class="chat-section-header">
      <span class="chat-section-title">对话</span>
      <span class="chat-section-hint">
        {{ speechEnabled ? 'Enter 发送 · Shift+Enter 换行 · 麦克风语音输入 · 喇叭朗读' : 'Enter 发送 · Shift+Enter 换行' }}
      </span>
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
            <div
              v-if="speechEnabled && msg.role === 'assistant' && getAssistantAnswerText(msg.content).trim()"
              class="chat-message__actions"
            >
              <button
                type="button"
                class="chat-tts-btn"
                :class="{ 'chat-tts-btn--playing': audioPlayingIndex === idx }"
                :title="audioPlayingIndex === idx ? '停止朗读' : '朗读本条'"
                :disabled="sttLoading"
                @click="audioPlayingIndex === idx ? emit('stopAudio') : emit('playAudio', idx)"
              >
                <span v-if="audioPlayingIndex === idx" class="chat-tts-eq">
                  <span class="chat-tts-eq__bar"></span>
                  <span class="chat-tts-eq__bar"></span>
                  <span class="chat-tts-eq__bar"></span>
                </span>
                <el-icon v-else :size="14"><Headset /></el-icon>
              </button>
            </div>
          </div>
        </div>
      </template>
      <div v-if="messages.length === 0 && !loading" class="chat-empty-state">
        <p class="chat-empty-state__text">在下方输入并发送，开始对话</p>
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
          v-else-if="param.controlType === 'paragraph' || param.controlType === 'json_object'"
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
        :placeholder="speechEnabled ? '输入消息或点击麦克风说话…' : '输入消息…'"
        :disabled="loading || sttLoading"
        class="chat-input"
        @keydown.enter="(e: KeyboardEvent) => { if (!e.shiftKey) { e.preventDefault(); emit('send') } }"
      />
      <button
        v-if="speechEnabled && !loading"
        type="button"
        class="chat-mic-btn"
        :class="{ 'chat-mic-btn--recording': isRecording, 'chat-mic-btn--processing': sttLoading }"
        :disabled="sttLoading"
        :title="sttLoading ? '识别中…' : isRecording ? '点击结束录音' : '点击开始录音'"
        @click="toggleMic"
      >
        <span v-if="isRecording" class="chat-mic-wave">
          <span class="chat-mic-wave__bar"></span>
          <span class="chat-mic-wave__bar"></span>
          <span class="chat-mic-wave__bar"></span>
          <span class="chat-mic-wave__bar"></span>
          <span class="chat-mic-wave__bar"></span>
        </span>
        <el-icon v-else-if="sttLoading" class="chat-mic-btn__icon chat-mic-btn__icon--spin">
          <Loading />
        </el-icon>
        <el-icon v-else class="chat-mic-btn__icon"><Microphone /></el-icon>
      </button>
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
import { User, Service, Promotion, VideoPause, Headset, Microphone, Loading } from '@element-plus/icons-vue'
import { renderMarkdown } from '@/utils/markdown'
import { extractAllThinkBlocks, getDisplayableResultText, stripThinkFromText } from '@/utils/traceOutput'
import { ElMessage } from 'element-plus'
import WorkflowFileUpload from './WorkflowFileUpload.vue'

export interface ChatInputParam {
  key: string
  value: any
  fixedKey?: boolean
  label?: string
  required?: boolean
  controlType?: 'text-input' | 'paragraph' | 'select' | 'number' | 'checkbox' | 'json_object'
  options?: string[]
}

withDefaults(
  defineProps<{
    messages: { role: 'user' | 'assistant'; content: string }[]
    modelValue: string
    loading?: boolean
    inputList?: ChatInputParam[]
    hasFileUpload?: boolean
    uploadedFileName?: string
    fileUploadLoading?: boolean
    /** 聊天工作流：显示语音输入与朗读 */
    speechEnabled?: boolean
    /** 当前正在朗读的助手消息索引，-1 表示无 */
    audioPlayingIndex?: number
    sttLoading?: boolean
  }>(),
  {
    inputList: () => [],
    hasFileUpload: false,
    uploadedFileName: '',
    fileUploadLoading: false,
    speechEnabled: false,
    audioPlayingIndex: -1,
    sttLoading: false
  }
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void
  (e: 'send'): void
  (e: 'stop'): void
  (e: 'playAudio', index: number): void
  (e: 'stopAudio'): void
  (e: 'voiceInput', blob: Blob): void
  (e: 'fileUpload', file: File): void
  (e: 'fileClear'): void
}>()

const messagesScrollRef = ref<HTMLElement | null>(null)
const isRecording = ref(false)
let mediaRecorder: MediaRecorder | null = null
let recordChunks: Blob[] = []

async function toggleMic() {
  if (isRecording.value) {
    mediaRecorder?.stop()
    return
  }
  try {
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true })
    recordChunks = []
    const mr = new MediaRecorder(stream)
    mediaRecorder = mr
    mr.ondataavailable = (ev) => {
      if (ev.data.size > 0) recordChunks.push(ev.data)
    }
    mr.onstop = () => {
      stream.getTracks().forEach((t) => t.stop())
      mediaRecorder = null
      isRecording.value = false
      const type = mr.mimeType || 'audio/webm'
      const blob = new Blob(recordChunks, { type })
      recordChunks = []
      emit('voiceInput', blob)
    }
    mr.start()
    isRecording.value = true
  } catch (e: any) {
    ElMessage.error(e?.message || '无法访问麦克风')
  }
}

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
/* 暖色调：融入米黄色面板，与右侧 run-panel 统一 */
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
  --chat-radius: 8px;
  --chat-radius-lg: 14px;
  --chat-space-xs: 6px;
  --chat-space-sm: 12px;
  --chat-space-md: 16px;
  --chat-space-lg: 20px;
  --chat-primary: var(--student-accent);
  --chat-primary-light: var(--student-accent-soft);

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
  font-size: 14px;
  font-weight: 700;
  color: var(--chat-primary);
  letter-spacing: 0.02em;
}

.chat-section-hint {
  font-size: 11px;
  color: var(--chat-text-muted);
  letter-spacing: 0.01em;
}

.chat-vars {
  flex-shrink: 0;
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
  min-height: 0;
  padding: var(--chat-space-md);
  border-radius: var(--chat-radius);
  background: var(--chat-surface);
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 4px;
  box-shadow: inset 0 1px 3px rgba(0, 0, 0, 0.03);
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
  color: #ffffff;
  border: none;
  box-shadow: 0 3px 12px rgba(12, 92, 84, 0.2);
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
  border-top: 1px solid rgba(0, 0, 0, 0.06);
  padding-top: 8px;
}

.chat-message__content :deep(p) { margin: 0 0 0.5em; }
.chat-message__content :deep(p:last-child) { margin-bottom: 0; }
/* ── TTS 朗读按钮 ── */
.chat-message__actions {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 8px;
}

.chat-tts-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  padding: 0;
  border: 1px solid var(--chat-border);
  border-radius: 6px;
  background: var(--chat-surface);
  color: var(--chat-text-muted);
  cursor: pointer;
  transition: border-color 0.2s ease-out, color 0.2s ease-out, background 0.2s ease-out, box-shadow 0.2s ease-out;
}

.chat-tts-btn:hover:not(:disabled) {
  border-color: var(--chat-primary);
  color: var(--chat-primary);
  background: var(--chat-primary-light);
}

.chat-tts-btn--playing {
  border-color: var(--chat-primary);
  color: var(--chat-primary);
  background: var(--chat-primary-light);
}

.chat-tts-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.chat-tts-eq {
  display: inline-flex;
  align-items: flex-end;
  gap: 2px;
  height: 14px;
}

.chat-tts-eq__bar {
  width: 2.5px;
  border-radius: 1px;
  background: var(--chat-primary);
  animation: chat-tts-eq-bounce 0.8s ease-in-out infinite alternate;
}

.chat-tts-eq__bar:nth-child(1) { height: 40%; animation-delay: 0s; }
.chat-tts-eq__bar:nth-child(2) { height: 80%; animation-delay: 0.15s; }
.chat-tts-eq__bar:nth-child(3) { height: 55%; animation-delay: 0.3s; }

@keyframes chat-tts-eq-bounce {
  0%   { height: 30%; }
  100% { height: 100%; }
}

/* ── 麦克风按钮 ── */
.chat-mic-btn {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  padding: 0;
  border-radius: 50%;
  border: 1.5px solid var(--chat-border);
  background: var(--chat-surface);
  color: var(--chat-text-muted);
  cursor: pointer;
  transition: border-color 0.2s ease-out, color 0.2s ease-out, background 0.2s ease-out, box-shadow 0.25s ease-out;
}

.chat-mic-btn:hover:not(:disabled):not(.chat-mic-btn--recording) {
  border-color: var(--chat-primary);
  color: var(--chat-primary);
  background: var(--chat-primary-light);
}

.chat-mic-btn:active:not(:disabled) {
  transform: scale(0.95);
}

.chat-mic-btn__icon {
  font-size: 16px;
}

.chat-mic-btn__icon--spin {
  animation: chat-mic-spin 1s linear infinite;
}

@keyframes chat-mic-spin {
  to { transform: rotate(360deg); }
}

.chat-mic-btn--recording {
  border-color: var(--el-color-danger);
  color: var(--el-color-danger);
  background: var(--status-fail-bg);
  animation: chat-mic-pulse 1.6s cubic-bezier(0.4, 0, 0.6, 1) infinite;
}

.chat-mic-btn--processing {
  border-color: var(--chat-primary);
  color: var(--chat-primary);
  background: var(--chat-primary-light);
  cursor: wait;
}

.chat-mic-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

@keyframes chat-mic-pulse {
  0%, 100% { box-shadow: 0 0 0 0 rgba(220, 38, 38, 0.3); }
  50% { box-shadow: 0 0 0 8px rgba(220, 38, 38, 0); }
}

/* ── 录音波形动画 ── */
.chat-mic-wave {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  height: 16px;
}

.chat-mic-wave__bar {
  width: 2.5px;
  border-radius: 1.5px;
  background: var(--el-color-danger);
  animation: chat-mic-wave-anim 0.6s ease-in-out infinite alternate;
}

.chat-mic-wave__bar:nth-child(1) { height: 30%; animation-delay: 0s; }
.chat-mic-wave__bar:nth-child(2) { height: 70%; animation-delay: 0.1s; }
.chat-mic-wave__bar:nth-child(3) { height: 100%; animation-delay: 0.2s; }
.chat-mic-wave__bar:nth-child(4) { height: 60%; animation-delay: 0.3s; }
.chat-mic-wave__bar:nth-child(5) { height: 40%; animation-delay: 0.4s; }

@keyframes chat-mic-wave-anim {
  0%   { transform: scaleY(0.4); }
  100% { transform: scaleY(1); }
}

/* ── 无障碍：尊重 reduced-motion ── */
@media (prefers-reduced-motion: reduce) {
  .chat-mic-btn--recording { animation: none; box-shadow: 0 0 0 3px rgba(220, 38, 38, 0.2); }
  .chat-mic-wave__bar { animation: none; height: 50% !important; }
  .chat-tts-eq__bar { animation: none; }
  .chat-mic-btn__icon--spin { animation: none; }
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
  box-shadow: inset 0 1px 3px rgba(0, 0, 0, 0.03);
}

.chat-input-wrap :deep(.el-textarea__inner:focus) {
  border-color: var(--chat-primary);
  box-shadow: 0 0 0 2px rgba(12, 92, 84, 0.12);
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
  color: #ffffff;
  box-shadow: 0 2px 6px rgba(12, 92, 84, 0.2);
}

.chat-send-btn--primary:not(:disabled):hover {
  background: var(--chat-user-hover);
  box-shadow: 0 4px 10px rgba(12, 92, 84, 0.25);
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
  background: rgba(0, 0, 0, 0.03);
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
