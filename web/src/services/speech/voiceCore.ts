export const FRAME = 320
export const SAMPLE_RATE = 16000

/** 20 ms PCM frames. Ignore isolated clicks and retain the beginning of each phrase. */
export class VoiceSegments {
  private frames: Float32Array[] = []
  private onset = 0
  private voiced = 0
  private trailing = 0
  speaking = false
  level = 0

  accept(frame: Float32Array, voice: boolean): Float32Array[] | undefined {
    if (frame.length !== FRAME) throw new Error('Expected 320 samples')
    let power = 0
    for (const sample of frame) power += sample * sample
    const rms = Math.sqrt(power / FRAME)
    this.level = Math.min(1, rms * 11)
    const hit = voice && rms >= 0.003
    this.frames.push(frame)
    if (!this.speaking) {
      if (this.frames.length > 14) this.frames.shift()
      this.onset = ((this.onset << 1) | Number(hit)) & 255
      let hits = 0
      for (let bits = this.onset; bits > 0; bits &= bits - 1) hits++
      if (hits < 5) return
      this.speaking = true
      this.voiced = hits
    } else if (hit) {
      this.voiced++
      this.trailing = 0
    } else {
      this.trailing++
    }
    if (this.trailing >= 36 || this.frames.length >= 110 * 50) return this.finish()
    return undefined
  }

  finish(): Float32Array[] | undefined {
    const keep = this.voiced >= 9
    const frames = this.frames
    frames.length = Math.max(0, frames.length - Math.max(0, this.trailing - 8))
    this.frames = []
    this.onset = this.voiced = this.trailing = 0
    this.speaking = false
    return keep && frames.length ? frames : undefined
  }
}

/** Only complete response text is supplied here. Thinking and tools never go to synthesis. */
export class SpokenSentences {
  private offset = 0
  private tail = ''
  private fenced = false

  next(text: string, done: boolean): string | null {
    if (text.length <= this.offset || !text.startsWith(this.tail, this.offset - this.tail.length)) return null
    const start = this.offset
    const cap = Math.min(text.length, start + 380)
    const min = start === 0 ? 8 : 66
    let end = start
    let ended = false
    while (end < cap) {
      const ch = text.charAt(end++)
      if (end - start >= min && (/[。！？!?\n；]/.test(ch) || (ch === '.' && /\s/.test(text.charAt(end))))) {
        ended = true
        break
      }
    }
    if (!done && !ended && end - start < 380) return null
    if (/[\ud800-\udbff]/.test(text.charAt(end - 1))) end--
    if (end <= start) return null
    const chunk = text.slice(start, end)
    this.offset = end
    this.tail = text.slice(Math.max(0, end - 32), end)
    return chunk.split('\x60\x60\x60').filter((_, i) => {
      if (i > 0) this.fenced = !this.fenced
      return !this.fenced
    }).join('').replace(/〔资料\d+〕|\[citation:\d+\]|https?:\/\/\S+/g, '').trim()
  }
}
