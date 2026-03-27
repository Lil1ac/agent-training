/** 实验台 Dify Console 语音代理（Pool App），路径 /api/lab/speech。使用 fetch 避免 axios 统一 JSON 包装与二进制冲突。 */

import { blobToWav } from '@/composables/useSpeech'

function parseError(text: string, fallback: string): Error {
  try {
    const obj = JSON.parse(text)
    const code = obj?.error?.code || obj?.code
    const message = obj?.error?.message || obj?.message || fallback
    const err: any = new Error(message)
    err.code = code
    return err
  } catch {
    return new Error(text || fallback)
  }
}

function authHeaders(): HeadersInit {
  const token = localStorage.getItem('custom_auth_token')
  const h: Record<string, string> = {}
  if (token) h.Authorization = `Bearer ${token}`
  try {
    const userStr = localStorage.getItem('custom_user')
    const user = userStr ? JSON.parse(userStr) : null
    if (user?.id) h['X-User-Id'] = user.id
  } catch {
    /* ignore */
  }
  return h
}

const WAV_TYPES = ['audio/wav', 'audio/wave', 'audio/x-wav', 'audio/mp3', 'audio/mpeg']

async function ensureWav(blob: Blob): Promise<{ blob: Blob; filename: string }> {
  if (WAV_TYPES.includes(blob.type)) {
    return { blob, filename: 'recording.wav' }
  }
  try {
    const wav = await blobToWav(blob)
    return { blob: wav, filename: 'recording.wav' }
  } catch {
    return { blob, filename: 'recording.webm' }
  }
}

const labSpeechApi = {
  async textToAudio(userId: string, text: string): Promise<ArrayBuffer> {
    const res = await fetch('/api/lab/speech/text-to-audio', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', ...authHeaders() },
      body: JSON.stringify({ userId, text }),
      credentials: 'include'
    })
    if (!res.ok) {
      const t = await res.text().catch(() => '')
      throw parseError(t, `TTS 请求失败: ${res.status}`)
    }
    return res.arrayBuffer()
  },

  async audioToText(userId: string, file: Blob): Promise<string> {
    const { blob, filename } = await ensureWav(file)
    const form = new FormData()
    form.append('file', blob, filename)
    form.append('userId', userId)
    const res = await fetch('/api/lab/speech/audio-to-text', {
      method: 'POST',
      headers: authHeaders(),
      body: form,
      credentials: 'include'
    })
    if (!res.ok) {
      const t = await res.text().catch(() => '')
      throw parseError(t, `STT 请求失败: ${res.status}`)
    }
    const json = (await res.json()) as { text?: string; data?: { text?: string } }
    return json.data?.text ?? json.text ?? ''
  }
}

export default labSpeechApi
