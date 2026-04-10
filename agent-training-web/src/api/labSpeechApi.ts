/** 实验台 Dify Console 语音代理（Pool App），路径 /api/lab/speech */
import request from '@/utils/request'
import { blobToWav } from '@/composables/useSpeech'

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
    return request.post('/lab/speech/text-to-audio', { userId, text }, {
      responseType: 'arraybuffer'
    })
  },

  async audioToText(userId: string, file: Blob): Promise<string> {
    const { blob, filename } = await ensureWav(file)
    const form = new FormData()
    form.append('file', blob, filename)
    form.append('userId', userId)
    return request.post('/lab/speech/audio-to-text', form)
  }
}

export default labSpeechApi
