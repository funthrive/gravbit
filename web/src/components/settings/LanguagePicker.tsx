import { useTranslate } from '../../i18n/index.js'
import { setLocalePreference, useSettings } from '../../services/settings.js'
import { parseLocalePreference } from '../../services/locale.js'
import styles from './LanguagePicker.module.css'

/** Native select keeps Language discoverable and fully keyboard/touch operable before key setup. */
export const LanguagePicker = ({ showLabel = false }: { showLabel?: boolean }) => {
  const t = useTranslate()
  const value = useSettings((state) => state.localePreference)
  return (
    <label className={styles.field}>
      {showLabel ? <span>{t('settingsLocalePreference')}</span> : null}
      <select
        aria-label={t('settingsLocalePreference')}
        className={styles.choice}
        value={value}
        onChange={(event) => {
          const preference = parseLocalePreference(event.currentTarget.value)
          if (preference) setLocalePreference(preference)
        }}
      >
        <option value="system">{t('settingsLocaleSystem')}</option>
        <option value="zh-CN" lang="zh-CN">简体中文</option>
        <option value="en-US" lang="en-US">English</option>
      </select>
    </label>
  )
}
