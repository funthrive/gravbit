import { create } from 'zustand'
import { useSettings } from '../settings.js'
import { getVisibleMessages } from '../chat/branches.js'
import { getDraft, setDraftText } from '../chat/drafts.js'
import { sendMessage, stopReply, useChatStore } from '../chat/store.js'
import { transcribe, synthesize } from '../api/speech.js'
import { ApiError } from '../api/client.js'
import { stopReadAloud } from './readAloud.js'
import { CallAudio } from './callAudio.js'
import { SpokenSentences } from './voiceCore.js'

export type VoiceStage = 'off' | 'ready' | 'listen' | 'voice' | 'recognize' | 'answer' | 'read' | 'muted' | 'error'
type CallState = {
  stage: VoiceStage
  muted: boolean
  level: number
  caption: string
  started: number
  issue: 'permission' | 'quiet' | 'sound' | 'connection' | 'auth' | 'balance' | 'busy' | 'response' | 'unavailable'
}
const initial: CallState = {
  stage:'off', muted:false, level:0, caption:'', started:0, issue:'unavailable',
}
export const useVoiceCall = create<CallState>(() => initial)
const state = useVoiceCall.getState
const set = useVoiceCall.setState
let audio: CallAudio | null = null
let cancel: AbortController | null = null
let owner: string | null = null
let ownedReply: string | null = null
let unsubscribe: (() => void) | undefined

const draftEmpty = (id: string | null) => {
  const draft = getDraft(id)
  return !draft.text && draft.attachments.length === 0
}
const eligible = () => {
  const s = useChatStore.getState()
  return s.ready && !s.importingHistory && s.activeId === owner && !document.hidden
}
const alive = (ctl: AbortController) => cancel === ctl && !ctl.signal.aborted && eligible()
const pause = (ms: number) => new Promise<void>(resolve => setTimeout(resolve,ms))

export function openVoiceCall(id: string | null) {
  const s = useChatStore.getState()
  if (state().stage !== 'off' || s.activeId !== id || !draftEmpty(id) || (id && s.streaming[id])) return
  stopReadAloud()
  owner = id
  set({ ...initial, stage:'ready' })
  unsubscribe = useChatStore.subscribe(() => {
    // Creating the first session replaces the welcome composer. Its new ID is owned by this call.
    queueMicrotask(() => {
      if (state().stage !== 'off' && !eligible()) hangUp()
    })
  })
}

function invalidate() {
  cancel?.abort()
  cancel = null
  audio?.stopOutput()
  ownedReply = null
}

export function hangUp() {
  unsubscribe?.()
  unsubscribe = undefined
  invalidate()
  audio?.close()
  audio = null
  owner = null
  set(initial)
}

export function toggleCallMute() {
  const { muted,stage } = state()
  if (stage === 'off' || stage === 'ready' || stage === 'error') return
  set({muted:!muted})
  if (!muted) {
    audio?.releaseMic()
    if (stage === 'voice' || stage === 'listen' || stage === 'recognize') {
      invalidate()
      set({stage:'muted',level:0})
    }
  } else if (stage === 'muted') beginCall()
}

export function interruptCall() {
  if (state().stage === 'voice') return audio?.submit()
  if (!['answer','read','recognize'].includes(state().stage)) return
  const s = useChatStore.getState()
  if (owner && owner === s.activeId && ownedReply && s.streaming[owner]) {
    const session = s.sessionCache[owner]
    if (session && getVisibleMessages(session).at(-1)?.id === ownedReply) stopReply(owner)
  }
  invalidate()
  if (state().muted) set({stage:'muted',level:0})
  else beginCall(true)
}

const cause = (error: unknown): CallState['issue'] => {
  if (error instanceof DOMException && ['NotAllowedError','SecurityError'].includes(error.name)) return 'permission'
  if (error instanceof DOMException && error.name === 'TimeoutError') return 'quiet'
  if (error instanceof ApiError) {
    if (error.status === 401 || error.status === 403) return 'auth'
    if (error.status === 402) return 'balance'
    if (error.status === 429) return 'busy'
  }
  if (state().stage === 'listen' || state().stage === 'voice') return 'sound'
  if (state().stage === 'answer') return 'response'
  return 'connection'
}

function fail(issue: CallState['issue']) {
  invalidate()
  audio?.close()
  audio = null
  set({stage:'error',issue,muted:false,level:0})
}

function commitSpeech(text: string): boolean {
  const id = owner
  const s = useChatStore.getState()
  if (!eligible() || !draftEmpty(id) || (id && s.streaming[id]) || !navigator.onLine) return false
  setDraftText(id,text)
  if (!sendMessage(id)) {
    if (getDraft(id).text === text) setDraftText(id,'')
    return false
  }
  const current = useChatStore.getState()
  owner = current.activeId
  const chat = owner && current.sessionCache[owner]
  const answer = chat ? getVisibleMessages(chat).at(-1) : null
  ownedReply = answer?.role === 'assistant' ? answer.id : null
  return !!ownedReply
}

async function speakReply(ctl: AbortController, output: CallAudio) {
  const sentences = new SpokenSentences()
  let spoken = false
  const start = performance.now()
  while (alive(ctl)) {
    const s = useChatStore.getState()
    const chat = owner ? s.sessionCache[owner] : undefined
    const reply = chat ? getVisibleMessages(chat).at(-1) : null
    if (!reply || reply.role !== 'assistant' || reply.id !== ownedReply ||
        reply.status === 'error' || reply.status === 'stopped' || performance.now() - start > 300000) {
      fail('response')
      return
    }
    const done = reply.status === 'done'
    const text = reply.blocks.map(b => b.type === 'text' && !b.isTemplate ? b.text : '').join('')
    const part = sentences.next(text,done)
    if (part !== null) {
      if (!part) continue
      set({stage:'read',caption:part})
      const {apiKey,ttsVoice} = useSettings.getState()
      const stream = await synthesize(apiKey ?? '',part,ttsVoice,ctl.signal)
      if (!alive(ctl)) { void stream.cancel().catch(() => {}); return }
      await output.play(stream,ctl.signal)
      spoken = true
      continue
    }
    if (done) {
      if (!spoken) fail('response')
      return
    }
    if (state().stage !== 'answer') set({stage:'answer'})
    await pause(90)
  }
}

async function conversation(ctl: AbortController, media: CallAudio, interrupted: boolean) {
  await media.resume()
  if (interrupted) await pause(230)
  let missed = 0
  while (alive(ctl)) {
    if (state().muted) { set({stage:'muted',level:0}); return }
    set({stage:'listen',level:0})
    const clip = await media.listen(ctl.signal,(active,level) => {
      if (alive(ctl)) set({stage:active?'voice':'listen',level})
    })
    if (!alive(ctl)) return
    set({stage:'recognize',level:0})
    const text = (await transcribe(useSettings.getState().apiKey ?? '',clip,ctl.signal)).trim()
    if (!alive(ctl)) return
    if (!text) {
      if (++missed >= 2) { fail('quiet'); return }
      continue
    }
    missed = 0
    if (!commitSpeech(text)) { fail('response'); return }
    set({stage:'answer',caption:text})
    await speakReply(ctl,media)
    if (!alive(ctl)) return
    ownedReply = null
    await pause(240)
  }
}

export function beginCall(interrupted = false) {
  if (state().stage === 'off' || !eligible()) return
  if (!window.isSecureContext || !navigator.mediaDevices?.getUserMedia) return fail('unavailable')
  if (!interrupted && owner && useChatStore.getState().streaming[owner]) return fail('busy')
  invalidate()
  stopReadAloud()
  const ctl = new AbortController()
  cancel = ctl
  set({stage:'listen',started:state().started || Date.now(),muted:false,caption:'',level:0})
  try {
    audio ??= new CallAudio()
    void conversation(ctl,audio,interrupted).catch(error => {
      if (cancel !== ctl || ctl.signal.aborted) return
      if (!eligible()) return hangUp()
      fail(cause(error))
    })
  } catch (error) {
    if (cancel === ctl) fail(cause(error))
  }
}
