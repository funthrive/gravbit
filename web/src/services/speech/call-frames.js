// The AudioContext resamples the capture to 16 kHz. Only a 20 ms frame crosses the worklet boundary.
class GravbitCallFrames extends AudioWorkletProcessor {
  constructor() {
    super()
    this.frame = new Float32Array(320)
    this.offset = 0
  }
  process(inputs) {
    const samples = inputs[0]?.[0]
    if (!samples) return true
    let i = 0
    while (i < samples.length) {
      const n = Math.min(this.frame.length - this.offset, samples.length - i)
      this.frame.set(samples.subarray(i, i + n), this.offset)
      this.offset += n
      i += n
      if (this.offset === this.frame.length) {
        this.port.postMessage(this.frame, [this.frame.buffer])
        this.frame = new Float32Array(320)
        this.offset = 0
      }
    }
    return true
  }
}
registerProcessor('gravbit-call-frames', GravbitCallFrames)
