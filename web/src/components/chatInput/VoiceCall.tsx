import { useEffect, useRef, useState } from 'react'
import type { CSSProperties } from 'react'
import { useSettings } from '../../services/settings.js'
import { beginCall, hangUp, interruptCall, toggleCallMute, useVoiceCall } from '../../services/speech/call.js'
import styles from './VoiceCall.module.css'

const phrases = {
  zh: {
    ready:'连续对话', listen:'正在听', voice:'请说', recognize:'正在转写', answer:'正在回答', read:'正在朗读',
    muted:'已静音', permission:'需要麦克风权限', quiet:'没有听清或长时间无声，已暂停', sound:'麦克风不可用，请检查录音设备',
    connection:'语音中断，请检查网络后重试', auth:'请检查账号或 API Key', balance:'语音服务余额不足',
    busy:'请等待当前回答完成后再试', response:'本轮未完成，请查看会话', unavailable:'请使用 HTTPS 或本机地址打开',
    title:'语音通话', start:'开始通话', retry:'重新聆听', stop:'挂断', mute:'静音', unmute:'取消静音',
    interrupt:'打断', send:'说完了', close:'关闭', info:'每段语音由 DeepSeek 转写并自动发送，识别和朗读按用量计费。',
  },
  en: {
    ready:'Talk hands-free', listen:'Listening', voice:'Hearing you', recognize:'Transcribing', answer:'Thinking', read:'Speaking',
    muted:'Muted', permission:'Microphone permission required', quiet:'No clear speech. Listening paused.', sound:'Microphone unavailable',
    connection:'Audio interrupted. Check your connection.', auth:'Check your account or API key', balance:'Insufficient balance for voice',
    busy:'Please wait for the current reply', response:'Turn incomplete. Check your chat.', unavailable:'Open over HTTPS or localhost',
    title:'Voice call', start:'Start call', retry:'Listen again', stop:'End call', mute:'Mute', unmute:'Unmute',
    interrupt:'Interrupt', send:'Send', close:'Close', info:'DeepSeek transcribes each turn. Messages send automatically. Voice services may incur charges.',
  },
}

export const CallWave = () => (
  <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeLinecap="round" strokeWidth="2.2" aria-hidden="true">
    <path d="M3 10v4m4.5-8v12M12 3v18m4.5-14v10M21 10v4" />
  </svg>
)

function Duration({start}: { start: number }) {
  const [seconds,setSeconds] = useState(0)
  useEffect(() => {
    const t = setInterval(() => setSeconds(Math.floor((Date.now()-start)/1000)),1000)
    return () => clearInterval(t)
  },[start])
  return <span>{String(Math.floor(seconds / 60)).padStart(2,'0')}:{String(seconds%60).padStart(2,'0')}</span>
}

export function VoiceCallLayer() {
  const { stage, muted, level, caption, issue, started } = useVoiceCall()
  const active = stage !== 'off'
  const language = useSettings(s => s.locale)
  const t = language === 'zh-CN' ? phrases.zh : phrases.en
  const dialog = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const element = dialog.current
    if (!active || !element) return
    element.showModal()
    const leave = () => { if (document.hidden) hangUp() }
    document.addEventListener('visibilitychange',leave)
    window.addEventListener('pagehide',hangUp)
    return () => {
      document.removeEventListener('visibilitychange',leave)
      window.removeEventListener('pagehide',hangUp)
      element.close()
    }
  }, [active])
  useEffect(() => () => hangUp(),[])
  if (stage === 'off') return null
  const title = stage === 'error' ? t[issue] : t[stage]
  const capture = stage === 'voice'
  const intensity = stage === 'listen' || capture ? level : stage === 'read' ? 1 : .45
  return (
    <dialog ref={dialog} className={styles.dialog} onCancel={(event) => { event.preventDefault(); hangUp() }} aria-label={t.title}>
      <div className={styles.surface}>
        <header>
          <strong>{t.title}</strong>
          {started ? <Duration start={started}/> : <button type="button" aria-label={t.close} onClick={hangUp}>×</button>}
        </header>
        <div className={styles.center}>
          <div className={styles.orb} data-stage={stage} style={{'--volume':String(.32+intensity*.68)} as CSSProperties}>
            <CallWave/>
          </div>
          <strong role="status" aria-live="polite">{title}</strong>
          <p>{stage === 'ready' ? t.info : stage === 'muted' || stage === 'error' ? '' : caption}</p>
        </div>
        <footer>
          {stage === 'ready' || stage === 'error' ? (
            <>
              <button className={styles.primary} type="button" onClick={() => beginCall()}>{stage === 'ready' ? t.start : t.retry}</button>
              {stage === 'error' && <button type="button" onClick={hangUp}>{t.stop}</button>}
            </>
          ) : (
            <>
              <button className={styles.control} type="button" aria-pressed={muted} onClick={toggleCallMute}>
                <span>
                  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" aria-hidden="true">
                    <rect x="9" y="2" width="6" height="13" rx="3"/>
                    <path d="M5 11a7 7 0 0 0 14 0M12 18v4M9 22h6"/>
                    {muted && <path d="M2 3L22 21"/>}
                  </svg>
                </span>
                {muted ? t.unmute : t.mute}
              </button>
              <button className={styles.interrupt} type="button" onClick={interruptCall}
                disabled={!capture && !['recognize','answer','read'].includes(stage)}>
                {capture ? t.send : t.interrupt}
              </button>
              <button className={styles.control} data-end type="button" onClick={hangUp}>
                <span>
                  <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                    <path d="M2 15.5c-1-.1-1.6-1-1.4-2.2C1.7 7.1 8 6.5 12 6.5s10.3.6 11.4 6.8c.2 1.2-.4 2.1-1.4 2.2l-4.4.3c-1.1 0-1.7-.7-1.8-1.6l-.2-2.1c-1.8-.6-5.4-.6-7.2 0l-.2 2.1c-.1.9-.7 1.6-1.8 1.6z"/>
                  </svg>
                </span>
                {t.stop}
              </button>
            </>
          )}
        </footer>
      </div>
    </dialog>
  )
}
