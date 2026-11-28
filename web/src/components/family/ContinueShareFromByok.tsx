import { useTranslate } from '../../i18n/index.js'
import { useTheme } from '../../app/theme.js'
import { asset } from '../../services/asset.js'
import styles from './ByokSetup.module.css'

export const ContinueShareFromByok = ({ shareId }: { shareId: string }) => {
  const t = useTranslate()
  const theme = useTheme()

  return (
    <main className={styles.byokPage}>
      <img src={asset(`/brand/gravbit-lockup-${theme}.svg`)} alt={t('appName')} className={styles.byokLockup} />
      <section className={styles.byokCard} aria-labelledby="continue-share-title">
        <h1 id="continue-share-title" className={styles.byokTitle}>
          {t('continueShareByokTitle')}
        </h1>
        <p className={styles.byokDesc}>{t('continueShareByokDescription')}</p>
        <a className={styles.byokPlatformLink} href={`/share/${shareId}`}>
          {t('continueShareByokBack')}
        </a>
      </section>
    </main>
  )
}
