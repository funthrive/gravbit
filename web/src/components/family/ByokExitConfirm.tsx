import { useEffect, useRef, useState } from 'react'
import { useTranslate } from '../../i18n/index.js'
import { Button } from '../base/Button.js'
import { Modal } from '../base/Modal.js'
import styles from './ByokExitConfirm.module.css'

type ExitKind = 'clear-device' | 'switch-account'
type Phase = 'idle' | 'exporting' | 'download' | 'export-error' | 'confirming' | 'confirm-error'

export const ByokExitConfirm = ({
  kind,
  onCancel,
  onConfirm,
}: {
  kind: ExitKind
  onCancel: () => void
  onConfirm: () => void | Promise<void>
}) => {
  const t = useTranslate()
  const [phase, setPhase] = useState<Phase>('idle')
  const action = useRef<null | 'export' | 'confirm'>(null)
  const active = useRef(true)
  const clearDevice = kind === 'clear-device'
  const cancel = () => {
    if (action.current !== 'confirm') {
      active.current = false
      onCancel()
    }
  }

  useEffect(() => {
    active.current = true
    return () => { active.current = false }
  }, [])

  const prepareDownload = async () => {
    if (!active.current || action.current) return
    action.current = 'export'
    setPhase('exporting')
    try {
      const { exportHistory } = await import('../../services/chat/backup.js')
      const { name, blob } = await exportHistory()
      if (!active.current) return
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url
      link.download = name
      link.click()
      window.setTimeout(() => URL.revokeObjectURL(url), 10_000)
      setPhase('download')
    } catch {
      if (active.current) setPhase('export-error')
    } finally {
      action.current = null
    }
  }

  const confirm = async () => {
    if (!active.current || action.current) return
    action.current = 'confirm'
    setPhase('confirming')
    try {
      await onConfirm()
    } catch {
      action.current = null
      if (active.current) setPhase('confirm-error')
    }
  }

  return (
    <Modal
      title={t(clearDevice ? 'byokExitClearTitle' : 'byokExitSwitchTitle')}
      onClose={cancel}
      className={styles.dialog}
      footer={
        <>
          <Button variant="outlined" size="m" autoFocus disabled={phase === 'confirming'} onClick={cancel}>
            {t('cancel')}
          </Button>
          <Button
            variant={clearDevice ? 'danger' : 'primary'}
            size="m"
            disabled={phase === 'exporting' || phase === 'confirming'}
            onClick={() => void confirm()}
          >
            {t(clearDevice ? 'byokExitClearAction' : 'byokExitSwitchAction')}
          </Button>
        </>
      }
    >
      <p className={styles.text}>{t(clearDevice
        ? (__GRAVBIT_STANDALONE__ ? 'byokExitStandaloneClearText' : 'byokExitClearText')
        : 'byokExitSwitchText')}</p>
      <p className={styles.text}>{t('byokExitExportDetails')}</p>
      <Button
        variant="outlined"
        size="m"
        disabled={phase === 'exporting' || phase === 'confirming'}
        onClick={() => void prepareDownload()}
      >
        {t(phase === 'exporting' ? 'byokExporting' : 'byokExitExport')}
      </Button>
      {phase === 'download' ? <p className={styles.notice} role="status">{t('byokExitDownloadStarted')}</p> : null}
      {phase === 'export-error' ? <p className={styles.notice} role="alert">{t('byokExportFailed')}</p> : null}
      {phase === 'confirm-error' ? <p className={styles.notice} role="alert">{t('byokExitError')}</p> : null}
    </Modal>
  )
}
