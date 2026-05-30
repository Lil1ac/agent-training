/**
 * 将多段 base64 拼成 MP3 Blob 并播放（Dify SSE tts_message 分片）
 */
export function base64ChunksToAudioBlob(chunks: string[], mimeType = 'audio/mpeg'): Blob {
  const bytes: number[] = []
  for (const b64 of chunks) {
    if (!b64) continue
    try {
      const bin = atob(b64)
      for (let i = 0; i < bin.length; i++) bytes.push(bin.charCodeAt(i))
    } catch {
      // skip invalid chunk
    }
  }
  return new Blob([new Uint8Array(bytes)], { type: mimeType })
}

export function playAudioBlob(blob: Blob): HTMLAudioElement {
  const url = URL.createObjectURL(blob)
  const audio = new Audio(url)
  audio.addEventListener('ended', () => URL.revokeObjectURL(url), { once: true })
  audio.addEventListener('error', () => URL.revokeObjectURL(url), { once: true })
  void audio.play()
  return audio
}

export function playArrayBuffer(buffer: ArrayBuffer, mimeType = 'audio/mpeg'): HTMLAudioElement {
  return playAudioBlob(new Blob([buffer], { type: mimeType }))
}

/**
 * 将浏览器录制的 webm/ogg 音频 Blob 转为 WAV 格式。
 * 部分 Dify 版本不支持 webm，WAV (PCM) 是所有 STT 模型都兼容的格式。
 */
export async function blobToWav(blob: Blob): Promise<Blob> {
  const audioCtx = new AudioContext()
  try {
    const arrayBuffer = await blob.arrayBuffer()
    const audioBuffer = await audioCtx.decodeAudioData(arrayBuffer)
    const numChannels = audioBuffer.numberOfChannels
    const sampleRate = audioBuffer.sampleRate
    const length = audioBuffer.length
    const bytesPerSample = 2
    const blockAlign = numChannels * bytesPerSample
    const dataSize = length * blockAlign
    const buffer = new ArrayBuffer(44 + dataSize)
    const v = new DataView(buffer)

    const writeStr = (off: number, s: string) => {
      for (let i = 0; i < s.length; i++) v.setUint8(off + i, s.charCodeAt(i))
    }

    writeStr(0, 'RIFF')
    v.setUint32(4, 36 + dataSize, true)
    writeStr(8, 'WAVE')
    writeStr(12, 'fmt ')
    v.setUint32(16, 16, true)
    v.setUint16(20, 1, true)
    v.setUint16(22, numChannels, true)
    v.setUint32(24, sampleRate, true)
    v.setUint32(28, sampleRate * blockAlign, true)
    v.setUint16(32, blockAlign, true)
    v.setUint16(34, 16, true)
    writeStr(36, 'data')
    v.setUint32(40, dataSize, true)

    let offset = 44
    for (let i = 0; i < length; i++) {
      for (let ch = 0; ch < numChannels; ch++) {
        const sample = Math.max(-1, Math.min(1, audioBuffer.getChannelData(ch)[i]))
        v.setInt16(offset, sample < 0 ? sample * 0x8000 : sample * 0x7fff, true)
        offset += 2
      }
    }

    return new Blob([buffer], { type: 'audio/wav' })
  } finally {
    await audioCtx.close()
  }
}
