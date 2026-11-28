import clsx from 'clsx'
import { useIsMobile } from '../../app/viewport.js'
import { useTranslate } from '../../i18n/index.js'
import type { Session } from '../../services/chat/types.js'
import { ChatInput } from '../chatInput/ChatInput.js'
import { MessageList } from '../messages/MessageList.js'
import { MobileHeader } from './MobileHeader.js'
import { SpendBadge } from './SpendBadge.js'
import { AccountBadge } from '../family/FamilyAccount.js'
import styles from './SessionView.module.css'

/** W-10（令 #026）：峰谷/今日/余额胶囊（两模式同款视觉；BYOK 下 AccountBadge 自门控） */
const StatusBadges = () => (__JINGLIAO_EDITION__ === 'family' ? <AccountBadge /> : <SpendBadge />)

/** 会话页：标题栏（移动端为顶栏）+ 消息列表，输入框吸底 */
export const SessionView = ({
  session,
  streaming,
  siderCollapsed,
}: {
  session: Session
  streaming: boolean
  siderCollapsed: boolean
}) => {
  const t = useTranslate()
  const isMobile = useIsMobile()
  const title = session.title || t('untitledChat')
  return (
    <div className={styles.view}>
      {isMobile ? (
        <>
          <MobileHeader title={title} />
          {/* W-10：移动端空间不足——胶囊放 header 下方独立窄行（左对齐，不压标题/按钮） */}
          <div className={styles.badgeRow}>
            <StatusBadges />
          </div>
        </>
      ) : (
        <div className={styles.header} data-shell="header">
          <div className={clsx(styles.title, siderCollapsed && styles.withCollapsedSider)}>
            {title}
          </div>
          {/* W-10：桌面端胶囊与标题同一行、右侧垂直居中 */}
          <div className={styles.badges}>
            <StatusBadges />
          </div>
        </div>
      )}
      <MessageList
        session={session}
        streaming={streaming}
        footer={
          <div className={styles.inputContainer}>
            <ChatInput sessionId={session.id} />
            <div className={styles.caveat}>{t('contentCaveat')}</div>
          </div>
        }
      />
    </div>
  )
}
