import { encodeWav } from './recorder.js'
import { FRAME, SAMPLE_RATE, VoiceSegments } from './voiceCore.js'
import { TTS_SAMPLE_RATE } from '../api/speech.js'

let builder: Promise<Awaited<ReturnType<typeof import('@ozymandiasthegreat/vad').default>>> | undefined

async function makeDetector() {
  const mod = await import('@ozymandiasthegreat/vad')
  const Constructor = await (builder ??= mod.default().catch(error => {
    builder = undefined
    throw error
  }))
  return new Constructor(mod.VADMode.AGGRESSIVE, SAMPLE_RATE)
}

const aborted = () => new DOMException('Voice turn cancelled', 'AbortError')

export class CallAudio {
  private readonly context: AudioContext
  private stream?: MediaStream
  private closed = false
  private worklet?: Promise<boolean>
  private finishInput?: () => void
  private sources = new Set<AudioBufferSourceNode>()

  constructor() {
    this.context = new AudioContext({ sampleRate: SAMPLE_RATE, latencyHint: 'interactive' })
  }

  async resume() {
    if (this.context.state !== 'running') await this.context.resume()
    if (this.context.sampleRate !== SAMPLE_RATE || this.context.state !== 'running') throw new Error('Audio context unavailable')
  }

  private async microphone(signal: AbortSignal) {
    if (!this.stream?.getAudioTracks().some(t => t.readyState === 'live')) {
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: { channelCount: 1, echoCancellation: true, noiseSuppression: true, autoGainControl: true },
      })
      if (this.closed || signal.aborted) {
        stream.getTracks().forEach(t => t.stop())
        throw aborted()
      }
      this.stream = stream
    }
    return this.stream
  }

  submit() { this.finishInput?.() }

  releaseMic() {
    this.stream?.getTracks().forEach(t => t.stop())
    this.stream = undefined
  }

  stopOutput() {
    for (const source of this.sources) {
      try { source.stop() } catch { /* playback ended */ }
      source.disconnect()
    }
    this.sources.clear()
  }

  close() {
    this.closed = true
    this.releaseMic()
    this.stopOutput()
    void this.context.close().catch(() => {})
  }

  async listen(signal: AbortSignal, meter: (active: boolean, level: number) => void): Promise<Blob> {
    const ctx = this.context
    const stream = await this.microphone(signal)
    const tracks = stream.getAudioTracks()
    const vad = await makeDetector().catch(error => { this.releaseMic(); throw error })
    let source: MediaStreamAudioSourceNode | undefined
    let node: AudioWorkletNode | ScriptProcessorNode | undefined
    try {
      if (signal.aborted || this.closed) throw aborted()
      this.worklet ??= ctx.audioWorklet
        ? ctx.audioWorklet.addModule(new URL('./call-frames.js', import.meta.url)).then(() => true, () => false)
        : Promise.resolve(false)
      const worklet = await this.worklet
      if (signal.aborted || this.closed) throw aborted()
      for (const track of tracks) track.enabled = true
      source = ctx.createMediaStreamSource(stream)
      const detector = new VoiceSegments()
      const i16 = new Int16Array(FRAME)
      let lastMeter = 0
      const started = performance.now()
      let lastFrame = started
      return await new Promise<Blob>((resolve, reject) => {
        let ended = false
        const done = (frames?: Float32Array[], error?: unknown) => {
          if (ended) return
          ended = true
          clearInterval(timeout)
          signal.removeEventListener('abort',cancel)
          if (frames?.length) resolve(encodeWav(frames, frames.length * FRAME))
          else reject(error ?? aborted())
        }
        const cancel = () => done()
        const timeout = setInterval(() => {
          const now = performance.now()
          if (now - lastFrame > 4500 || !tracks.some(t => t.readyState === 'live')) {
            done(undefined, new Error('Microphone unavailable'))
          } else if (!detector.speaking && now - started > 45000) {
            done(undefined, new DOMException('No speech', 'TimeoutError'))
          }
        }, 500)
        signal.addEventListener('abort',cancel,{ once:true })
        this.finishInput = () => {
          const samples = detector.finish()
          if (samples) done(samples)
        }
        const consume = (frame: Float32Array) => {
          if (ended || signal.aborted) return
          try {
            lastFrame = performance.now()
            for (let i = 0; i < FRAME; i++) i16[i] = Math.min(32767, Math.max(-32768, (frame[i] ?? 0) * 32768))
            const speech = vad.processFrame(i16)
            if (speech < 0) throw new Error('Invalid voice frame')
            const samples = detector.accept(frame, speech === 1)
            if (samples) return done(samples)
            if (lastFrame - lastMeter > 65) {
              meter(detector.speaking, detector.level)
              lastMeter = lastFrame
            }
          } catch (error) { done(undefined,error) }
        }
        try {
          if (worklet) {
            const capture = new AudioWorkletNode(ctx,'gravbit-call-frames')
            node = capture
            capture.port.onmessage = event => consume(event.data)
            capture.onprocessorerror = () => done(undefined, new Error('Audio worklet stopped'))
          } else {
            const capture = ctx.createScriptProcessor(1024,1,1)
            node = capture
            let frame = new Float32Array(FRAME)
            let offset = 0
            capture.onaudioprocess = event => {
              for (const v of event.inputBuffer.getChannelData(0)) {
                frame[offset++] = v
                if (offset === FRAME) {
                  consume(frame)
                  frame = new Float32Array(FRAME)
                  offset = 0
                }
              }
            }
          }
          source?.connect(node)
          node.connect(ctx.destination)
        } catch (error) { done(undefined,error) }
      })
    } finally {
      this.finishInput = undefined
      for (const track of tracks) track.enabled = false
      if (node && 'port' in node) {
        node.port.onmessage = null
        node.port.close()
      } else if (node) node.onaudioprocess = null
      node?.disconnect()
      source?.disconnect()
      vad.destroy()
    }
  }

  async play(stream: ReadableStream<Uint8Array>, signal: AbortSignal) {
    const ctx = this.context
    if (signal.aborted || this.closed) throw aborted()
    const reader = stream.getReader()
    let end = 0
    let trailing = -1
    let received = false
    let last: Promise<void> | undefined
    let failed: Error | undefined
    const cancel = () => {
      void reader.cancel().catch(() => {})
      this.stopOutput()
    }
    signal.addEventListener('abort',cancel,{ once:true })
    let lastData = performance.now()
    const stall = setInterval(() => {
      if (performance.now() - lastData > 35000 || ctx.state !== 'running') {
        failed = new Error('Audio output interrupted')
        cancel()
      }
    },1000)
    try {
      for (;;) {
        const { done, value } = await reader.read()
        if (signal.aborted || this.closed) throw aborted()
        if (failed) throw failed
        if (done) break
        if (!value.length) continue
        lastData = performance.now()
        const bytes = new Uint8Array(value.length + Number(trailing >= 0))
        if (trailing >= 0) bytes[0] = trailing
        bytes.set(value, Number(trailing >= 0))
        trailing = bytes.length % 2 ? bytes[bytes.length - 1]! : -1
        const frames = bytes.length >> 1
        if (!frames) continue
        received = true
        const view = new DataView(bytes.buffer)
        const buffer = ctx.createBuffer(1,frames,TTS_SAMPLE_RATE)
        const floats = buffer.getChannelData(0)
        for (let i = 0; i < frames; i++) floats[i] = view.getInt16(i*2,true) / 32768
        const player = ctx.createBufferSource()
        player.buffer = buffer
        player.connect(ctx.destination)
        this.sources.add(player)
        last = new Promise(resolve => {
          player.onended = () => {
            player.disconnect()
            this.sources.delete(player)
            resolve()
          }
        })
        const at = Math.max(end,ctx.currentTime + (end ? .012 : .07))
        player.start(at)
        end = at + buffer.duration
      }
      if (!received || trailing !== -1) throw new Error('No complete PCM')
      clearInterval(stall)
      await new Promise<void>((resolve,reject) => {
        const stop = () => finish(aborted())
        const finish = (error?: Error) => {
          clearTimeout(timer)
          signal.removeEventListener('abort', stop)
          if (error) reject(error)
          else resolve()
        }
        const timer = setTimeout(() => finish(new Error('Playback timeout')),Math.max(0,end-ctx.currentTime)*1000+2500)
        signal.addEventListener('abort',stop,{ once:true })
        void last?.then(() => finish())
        if (signal.aborted) stop()
      })
    } finally {
      clearInterval(stall)
      signal.removeEventListener('abort',cancel)
      reader.releaseLock()
    }
  }
}
