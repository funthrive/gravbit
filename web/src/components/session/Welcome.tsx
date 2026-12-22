import { useIsMobile } from '../../app/viewport.js'
import { useTranslate } from '../../i18n/index.js'
import { ChatInput } from '../chatInput/ChatInput.js'
import { AccountBadge } from '../family/FamilyAccount.js'
import { MobileHeader } from './MobileHeader.js'
import styles from './Welcome.module.css'

/** 新对话：桌面端居中；移动端输入框吸底 */
export const Welcome = () => {
  const t = useTranslate()
  const isMobile = useIsMobile()
  return (
    <div className={styles.container}>
      {isMobile ? (
        __JINGLIAO_EDITION__ === 'family' ? <MobileHeader brand /> : <MobileHeader />
      ) : null}
      <div className={styles.welcome}>
        {isMobile && __JINGLIAO_EDITION__ === 'family' ? (
          <div className={styles.mobileBadges}>
            <AccountBadge />
          </div>
        ) : null}
        <ChatInput sessionId={null} />
        {isMobile ? <div className={styles.caveat}>{t('contentCaveat')}</div> : null}
      </div>
    </div>
  )
}
