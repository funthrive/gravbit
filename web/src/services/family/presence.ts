// W-8（令 #023 / 契约 §6.5）：在线状态心跳（platform 模式；BYOK 零请求）。
// 可见期间每 30s POST /api/v1/presence {state:'idle'|'chatting'}；页面隐藏停止（30s 自然过期）。
// 对话开始/结束即时切换 state 并立刻补发一次心跳。仅上报状态与时间戳，不含任何内容/页面细节。
import { apiFetch, isFamilyEdition } from './account.js'
import { getMode } from './byok.js'
import { useChatStore } from '../chat/store.js'

type PresenceState = 'idle' | 'chatting'

const HEARTBEAT_MS = 30_000

let started = false
let timer: ReturnType<typeof setInterval> | null = null

const currentState = (): PresenceState => {
  const streaming = useChatStore.getState().streaming
  return Object.keys(streaming).length > 0 ? 'chatting' : 'idle'
}

const beat = (): void => {
  if (typeof document !== 'undefined' && document.visibilityState !== 'visible') {
    return
  }
  // 静默失败：心跳不打扰用户（401 由 apiFetch platform 路径处理登录跳转）
  void apiFetch('presence', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ state: currentState() }),
  }, { silent: true }).catch(() => undefined)
}

const stopTimer = (): void => {
  if (timer !== null) {
    clearInterval(timer)
    timer = null
  }
}

const startTimer = (): void => {
  stopTimer()
  beat()
  timer = setInterval(beat, HEARTBEAT_MS)
}

/** 挂载一次：family 构建 + platform 模式才启动；BYOK 不挂任何定时器（零请求） */
export const startPresence = (): void => {
  if (!isFamilyEdition() || getMode() === 'byok' || started) {
    return
  }
  started = true
  if (typeof document === 'undefined') {
    return
  }
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') {
      startTimer()
    } else {
      stopTimer()
    }
  })
  // 对话开始/结束：streaming 键数变化 → 立即补发一次（不等 30s 心跳）
  let lastChatting = currentState() === 'chatting'
  useChatStore.subscribe((state) => {
    const chatting = Object.keys(state.streaming).length > 0
    if (chatting !== lastChatting) {
      lastChatting = chatting
      beat()
    }
  })
  startTimer()
}
