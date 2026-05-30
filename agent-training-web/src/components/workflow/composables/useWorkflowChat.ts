/**
 * 工作流聊天状态组合逻辑：维护消息列表、会话 ID、语音输入/输出和中止控制器。
 * 只承载 advanced-chat 运行态 UI 状态，不发起工作流执行请求。
 */
import { ref, shallowRef } from 'vue'
import { useChatTtsPlayback } from './useChatTtsPlayback'

export interface ChatMessage {
  role: 'user' | 'assistant'
  content: string
  [key: string]: any
}

export interface UseWorkflowChatOptions {
  getUserId: () => string
}

export function useWorkflowChat(options: UseWorkflowChatOptions) {
  const { getUserId } = options

  /** 对话消息列表 */
  const chatMessages = ref<ChatMessage[]>([])
  /** 输入框文本 */
  const chatInput = ref('')
  /** Dify 会话 ID */
  const conversationId = ref<string | null>(null)
  /** Dify 父消息 ID */
  const parentMessageId = ref<string | null>(null)
  /** TTS 音频分块（流式合成） */
  const ttsAudioChunks = ref<string[]>([])
  /** 语音转文字加载中 */
  const chatSttLoading = ref(false)
  /** 中断控制器（聊天终止） */
  const abortController = shallowRef<AbortController | null>(null)

  /** TTS 播放控制 */
  const {
    chatSpeechAudioPlayingIndex,
    handleChatPlayAudio,
    handleChatStopAudio,
    clearTtsCache,
    playBlobForIndex
  } = useChatTtsPlayback({ getUserId, getMessages: () => chatMessages.value })

  /** 推入用户消息 */
  function pushUserMessage(content: string) {
    chatMessages.value.push({ role: 'user', content })
  }

  /** 推入空的 assistant 消息占位 */
  function pushAssistantPlaceholder(content = '') {
    chatMessages.value.push({ role: 'assistant', content })
  }

  /** 清空聊天状态 */
  function clearChat() {
    chatMessages.value = []
    conversationId.value = null
    parentMessageId.value = null
    chatInput.value = ''
    ttsAudioChunks.value = []
    clearTtsCache()
    abortController.value = null
  }

  /** 停止生成 */
  function stopGeneration() {
    abortController.value?.abort()
  }

  return {
    chatMessages,
    chatInput,
    conversationId,
    parentMessageId,
    ttsAudioChunks,
    chatSttLoading,
    abortController,
    chatSpeechAudioPlayingIndex,
    handleChatPlayAudio,
    handleChatStopAudio,
    clearTtsCache,
    playBlobForIndex,
    pushUserMessage,
    pushAssistantPlaceholder,
    clearChat,
    stopGeneration
  }
}
