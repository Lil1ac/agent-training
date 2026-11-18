/** 实验台 Dify 执行工作区语音接口 */
import request from '@/utils/request'
import { blobToWav } from '@/utils/audio'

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
  async textToAudio(text: string): Promise<ArrayBuffer> {
    return request.post('/lab/speech/text-to-audio', { text }, {
      responseType: 'arraybuffer'
    })
  },

  async audioToText(file: Blob): Promise<string> {
    const { blob, filename } = await ensureWav(file)
    const form = new FormData()
    form.append('file', blob, filename)
    const result = await request.post<unknown, { text: string }>('/lab/speech/audio-to-text', form)
    return result.text
  }
}

export default labSpeechApi
