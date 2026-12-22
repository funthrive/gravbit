import { test } from 'node:test'
import assert from 'node:assert/strict'
import { VoiceSegments, SpokenSentences, FRAME } from '../src/services/speech/voiceCore.ts'
import { jpegOrientation } from '../src/services/photoOrientation.ts'

test('silence and short impulses do not create requests', () => {
  const gate = new VoiceSegments()
  const silence = new Float32Array(FRAME)
  const click = new Float32Array(FRAME).fill(.4)
  for (let i = 0; i < 3000; i++) assert.equal(gate.accept(i % 30 === 0 ? click : silence,true), undefined)
  assert.equal(gate.finish(), undefined)
})

test('preserves onset, tolerates a short pause, ends one turn then re-arms', () => {
  const gate = new VoiceSegments()
  const voice = new Float32Array(FRAME).fill(.06)
  const silence = new Float32Array(FRAME)
  for (let turn = 0; turn < 2; turn++) {
    for (let i = 0; i < 20; i++) gate.accept(silence,false)
    for (let i = 0; i < 11; i++) gate.accept(voice,true)
    assert.equal(gate.speaking,true)
    for (let i = 0; i < 25; i++) assert.equal(gate.accept(silence,false),undefined)
    gate.accept(voice,true)
    for (let i = 0; i < 35; i++) assert.equal(gate.accept(silence,false),undefined)
    const sent = gate.accept(silence,false)
    assert.equal(sent.length,9 + 11 + 25 + 1 + 8)
    assert.equal(gate.speaking,false)
    assert.equal(gate.finish(),undefined)
  }
})

test('sentence delivery never repeats a prefix or speaks fenced code', () => {
  const q = new SpokenSentences()
  const intro = '先说第一句，这里结束。'
  assert.equal(q.next('先说第一',false),null)
  assert.equal(q.next(intro,false),intro)
  assert.equal(q.next(intro,false),null)
  const answer = intro + '\x60\x60\x60ts\nprivateExample()\n\x60\x60\x60最后一句〔资料2〕。'
  assert.equal(q.next(answer,true),'最后一句。')
  assert.equal(q.next(answer,true),null)
  const final = new SpokenSentences()
  assert.equal(final.next('OK',false),null)
  assert.equal(final.next('OK',true),'OK')
})

test('JPEG orientation decoding handles both byte orders, all transforms and truncated data', () => {
  for (const le of [true,false]) for (let tag = 1; tag <= 8; tag++) {
    const a = Uint8Array.of(255,216,255,225,0,34,69,120,105,102,0,0,
      le ? 73 : 77,le ? 73 : 77,...new Array(24).fill(0))
    const v = new DataView(a.buffer)
    v.setUint16(14,42,le)
    v.setUint32(16,8,le)
    v.setUint16(20,1,le)
    v.setUint16(22,274,le)
    v.setUint16(24,3,le)
    v.setUint32(26,1,le)
    v.setUint16(30,tag,le)
    assert.equal(jpegOrientation(v),tag)
    for (let n=0; n<36; n++) assert.equal(jpegOrientation(new DataView(a.buffer,0,n)),1)
  }
})
