import { IconMenuOutline20, IconNewChatOutline20 } from '../base/icons.js'
import { useTranslate } from '../../i18n/index.js'
import { useTheme } from '../../app/theme.js'
import { asset } from '../../services/asset.js'
import { newChat } from '../../services/chat/store.js'
import { shellAttr } from '../../services/family/account.js'
import { IconButton } from '../base/IconButton.js'
import { openMobileSider } from '../sider/mobileSiderState.js'
import styles from './MobileHeader.module.css'

/** 移动端顶栏：左侧菜单打开侧边栏；会话页显示标题，欢迎页显示品牌与开启新对话 */
export const MobileHeader = ({ title, brand = false }: { title?: string; brand?: boolean }) => {
  const t = useTranslate()
  const theme = useTheme()
  const showActions = title !== undefined || brand
  return (
    <div className={styles.header} {...shellAttr('header')}>
      <IconButton
        size="xl"
        tone="primary"
        icon={<IconMenuOutline20 />}
        aria-label={t('expandSiderbarButton')}
        onClick={openMobileSider}
        {...shellAttr('sidebar-toggle')}
      />
      {title !== undefined ? (
        <div className={styles.title}>{title}</div>
      ) : brand ? (
        <div className={styles.brandTitle}>
          <img
            className={styles.brand}
            src={asset(
              theme === 'dark' ? '/brand/gravbit-lockup-dark.svg' : '/brand/gravbit-lockup-light.svg'
            )}
            alt={t('appName')}
            draggable={false}
          />
        </div>
      ) : null}
      {showActions ? (
        <IconButton
          size="xl"
          tone="primary"
          icon={<IconNewChatOutline20 />}
          aria-label={t('newChat')}
          onClick={newChat}
        />
      ) : null}
    </div>
  )
}
