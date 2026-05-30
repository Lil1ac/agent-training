/**
 * 工作流聊天 TTS 播放组合逻辑：清洗回答文本、分段合成语音并维护播放状态。
 * 只处理聊天面板的语音播放流程，底层音频转换放在 utils/audio。
 */
import { ref } from 'vue'
import labSpeechApi from '@/api/labSpeechApi'
import { playAudioBlob } from '@/utils/audio'
import { getDisplayableResultText } from '@/utils/traceOutput'
import { ElMessage } from 'element-plus'

export function normalizeTtsText(raw: string): string {
  const display = getDisplayableResultText(raw || '')
  const plain = (display || '')
    .replace(/```[\s\S]*?```/g, ' ')
    .replace(/`([^`]+)`/g, '$1')
    .replace(/!\[[^\]]*]\([^)]*\)/g, ' ')
    .replace(/\[([^\]]+)\]\([^)]*\)/g, '$1')
    .replace(/[#>*_~]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
  return plain
}

export function splitForTts(text: string, maxLen = 260): string[] {
  const t = (text || '').trim()
  if (!t) return []
  if (t.length <= maxLen) return [t]
  const parts: string[] = []
  let rest = t
  while (rest.length > maxLen) {
    const chunk = rest.slice(0, maxLen + 1)
    const breakPos = Math.max(
      chunk.lastIndexOf('。'),
      chunk.lastIndexOf('！'),
      chunk.lastIndexOf('？'),
      chunk.lastIndexOf('.'),
      chunk.lastIndexOf('!'),
      chunk.lastIndexOf('?'),
      chunk.lastIndexOf('，'),
      chunk.lastIndexOf(',')
    )
    const cut = breakPos > maxLen * 0.4 ? breakPos + 1 : maxLen
    parts.push(rest.slice(0, cut).trim())
    rest = rest.slice(cut).trim()
  }
  if (rest) parts.push(rest)
  return parts.filter(Boolean)
}

export async function synthesizeTtsBlob(userId: string, text: string): Promise<Blob> {
  const segments = splitForTts(text)
  if (segments.length === 0) return new Blob([], { type: 'audio/mpeg' })
  const chunks: Uint8Array[] = []
  let total = 0
  for (const seg of segments) {
    const ab = await labSpeechApi.textToAudio(userId, seg)
    const u8 = new Uint8Array(ab)
    chunks.push(u8)
    total += u8.length
  }
  const merged = new Uint8Array(total)
  let offset = 0
  for (const c of chunks) {
    merged.set(c, offset)
    offset += c.length
  }
  return new Blob([merged], { type: 'audio/mpeg' })
}

export interface ChatMessage {
  role: string
  content: string
  [key: string]: any
}

export interface UseChatTtsPlaybackOptions {
  getUserId: () => string
  getMessages: () => ChatMessage[]
}

export function useChatTtsPlayback(options: UseChatTtsPlaybackOptions) {
  const { getUserId, getMessages } = options

  const chatSpeechAudioPlayingIndex = ref(-1)
  const ttsBlobCache = ref<Map<number, Blob>>(new Map())
  let currentSpeechAudio: HTMLAudioElement | null = null

  function handleChatStopAudio() {
    currentSpeechAudio?.pause()
    currentSpeechAudio = null
    chatSpeechAudioPlayingIndex.value = -1
  }

  async function handleChatPlayAudio(idx: number) {
    const messages = getMessages()
    const msg = messages[idx]
    if (!msg || msg.role !== 'assistant') return
    const content = normalizeTtsText(msg.content)
    const userId = getUserId()
    if (!content || !userId) return
    handleChatStopAudio()
    const cached = ttsBlobCache.value.get(idx)
    if (cached) {
      currentSpeechAudio = playAudioBlob(cached)
      chatSpeechAudioPlayingIndex.value = idx
      currentSpeechAudio.addEventListener(
        'ended',
        () => {
          chatSpeechAudioPlayingIndex.value = -1
          currentSpeechAudio = null
        },
        { once: true }
      )
      return
    }
    try {
      chatSpeechAudioPlayingIndex.value = idx
      const blob = await synthesizeTtsBlob(userId, content)
      const m = new Map(ttsBlobCache.value)
      m.set(idx, blob)
      ttsBlobCache.value = m
      currentSpeechAudio = playAudioBlob(blob)
      currentSpeechAudio.addEventListener(
        'ended',
        () => {
          chatSpeechAudioPlayingIndex.value = -1
          currentSpeechAudio = null
        },
        { once: true }
      )
    } catch (e: any) {
      ElMessage.error(e?.message || '朗读失败')
      chatSpeechAudioPlayingIndex.value = -1
    }
  }

  function clearTtsCache() {
    ttsBlobCache.value = new Map()
  }

  /**
   * 直接播放并追踪指定 blob（供流式 TTS 等外部场景使用），
   * 同时写入缓存以便后续 handleChatPlayAudio 命中。
   */
  function playBlobForIndex(idx: number, blob: Blob) {
    handleChatStopAudio()
    const m = new Map(ttsBlobCache.value)
    m.set(idx, blob)
    ttsBlobCache.value = m
    currentSpeechAudio = playAudioBlob(blob)
    chatSpeechAudioPlayingIndex.value = idx >= 0 ? idx : -1
    currentSpeechAudio.addEventListener(
      'ended',
      () => {
        chatSpeechAudioPlayingIndex.value = -1
        currentSpeechAudio = null
      },
      { once: true }
    )
  }

  return {
    chatSpeechAudioPlayingIndex,
    handleChatPlayAudio,
    handleChatStopAudio,
    clearTtsCache,
    playBlobForIndex
  }
}
