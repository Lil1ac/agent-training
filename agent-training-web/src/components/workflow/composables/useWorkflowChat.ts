/**
 * 工作流聊天状态，管理本轮输入、已确认的会话和父消息。
 * 只承载 chat 运行态 UI 状态，不发起工作流执行请求。
 */
import { ref, shallowRef } from 'vue'

export interface ChatMessage {
  role: 'user' | 'assistant'
  content: string
  [key: string]: any
}

export function useWorkflowChat() {

  /** 对话消息列表 */
  const chatMessages = ref<ChatMessage[]>([])
  /** 输入框文本 */
  const chatInput = ref('')
  /** 引擎确认的会话 ID */
  const conversationId = ref<string | null>(null)
  /** 成功返回的父消息 ID */
  const parentMessageId = ref<string | null>(null)
  /** 中断控制器（聊天终止） */
  const abortController = shallowRef<AbortController | null>(null)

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
    abortController.value = null
  }

  return {
    chatMessages,
    chatInput,
    conversationId,
    parentMessageId,
    abortController,
    pushUserMessage,
    pushAssistantPlaceholder,
    clearChat
  }
}
