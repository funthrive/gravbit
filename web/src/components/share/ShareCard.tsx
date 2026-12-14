import { useMemo, type CSSProperties } from 'react'
import { useTheme } from '../../app/theme.js'
import { useTranslate } from '../../i18n/index.js'
import { asset } from '../../services/asset.js'
import { useSettings } from '../../services/settings.js'
import type { Source } from '../../services/chat/view.js'
import { Markdown } from '../markdown/Markdown.js'
import type { ShareDocument, ShareSession } from './shareTypes.js'
import styles from './ShareCard.module.css'

const sanitizeExcerpt = (html: string) => {
  const parsed = new DOMParser().parseFromString(html, 'text/html')
  parsed.querySelectorAll('script,style,iframe,object,embed,link,meta,button,input,textarea,select').forEach((node) =>
    node.remove()
  )
  parsed.querySelectorAll('*').forEach((node) => {
    for (const attribute of [...node.attributes]) {
      if (
        attribute.name.startsWith('on') ||
        ((attribute.name === 'href' || attribute.name === 'src') &&
          /^\s*javascript:/i.test(attribute.value))
      ) {
        node.removeAttribute(attribute.name)
      }
    }
  })
  return parsed.body.innerHTML
}

const formatDate = (iso: string, locale: string) => {
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) {
    return iso.slice(0, 10)
  }
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return locale.startsWith('zh') ? `${year}-${month}-${day}` : `${month}/${day}/${year}`
}

const SessionBody = ({ session }: { session: ShareSession }) => (
  <section className={styles.session} data-share-session={session.id}>
    <h2 className={styles.sessionTitle}>{session.title}</h2>
    {session.messages.map((message) =>
      message.role === 'user' ? (
        <div className={styles.question} key={message.id}>
          {message.content}
        </div>
      ) : (
        <div className={styles.answer} key={message.id}>
          {message.thinkingSeconds !== undefined ? (
            <Thinking seconds={message.thinkingSeconds} />
          ) : null}
          <Markdown
            content={message.content}
            loading={false}
            cacheKey={`share-${session.id}-${message.id}`}
            disableLink={false}
            sources={message.sources}
            staticMode
          />
          {message.sources?.length ? <Sources sources={message.sources} /> : null}
        </div>
      )
    )}
  </section>
)

const Thinking = ({ seconds }: { seconds: number }) => {
  const t = useTranslate()
  return <div className={styles.thinking}>{t('messageThinkDurationPlural', { count: seconds })}</div>
}

const Sources = ({ sources }: { sources: Source[] }) => {
  const t = useTranslate()
  return (
    <div className={styles.sources}>
      <div className={styles.sourcesLabel}>
        {t(sources.length === 1 ? 'messageSearchSummary' : 'messageSearchSummaries', {
          count: sources.length,
        })}
      </div>
      <div className={styles.sourceNames}>
        {sources.map((source) => source.siteName).filter(Boolean).join(' · ')}
      </div>
    </div>
  )
}

export const ShareCard = ({
  document,
  page,
  pageCount,
  themeSnapshot,
}: {
  document: ShareDocument
  page?: number
  pageCount?: number
  themeSnapshot?: CSSProperties
}) => {
  const t = useTranslate()
  const locale = useSettings((state) => state.locale)
  const theme = useTheme()
  const excerptHtml = useMemo(
    () => (document.kind === 'excerpt' ? sanitizeExcerpt(document.html) : ''),
    [document]
  )
  return (
    <article className={styles.card} data-share-card={document.kind} style={themeSnapshot}>
      <header className={styles.header}>
        {__JINGLIAO_EDITION__ === 'family' ? (
          <img className={styles.brand} src={asset(`/brand/gravbit-lockup-${theme}.svg`)} alt={t('appName')} />
        ) : (
          <div className={styles.brandText}>Gravbit</div>
        )}
        <div className={styles.kind}>
          {document.kind === 'reply'
            ? t('shareReplyKind')
            : document.kind === 'excerpt'
              ? t('shareExcerptKind')
              : t('shareSessionsKind')}
        </div>
      </header>
      <div className={styles.body} data-share-body>
        {document.kind === 'reply' ? (
          <>
            {document.question ? <div className={styles.question}>{document.question}</div> : null}
            {document.thinkingSeconds !== undefined ? (
              <Thinking seconds={document.thinkingSeconds} />
            ) : null}
            <Markdown
              content={document.markdown}
              loading={false}
              cacheKey="share-reply"
              disableLink={false}
              sources={document.sources}
              staticMode
            />
            {document.sources.length ? <Sources sources={document.sources} /> : null}
          </>
        ) : document.kind === 'excerpt' ? (
          <div className={styles.excerpt}>
            <div className={styles.excerptContext}>
              <div
                className={styles.excerptContent}
                dangerouslySetInnerHTML={{ __html: excerptHtml }}
              />
            </div>
            <div className={styles.excerptDate}>
              {t('shareExcerptDate', { date: formatDate(document.excerptedAt, locale) })}
            </div>
          </div>
        ) : (
          document.sessions.map((session) => <SessionBody key={session.id} session={session} />)
        )}
      </div>
      <footer className={styles.footer}>
        {__JINGLIAO_EDITION__ !== 'family' ? <span className={styles.footerBrand}>Gravbit</span> : null}
        <span>{t('aiDisclaimer')}</span>
        {page !== undefined && pageCount !== undefined ? (
          <span className={styles.pageNumber} data-share-page>
            {t('sharePageNumber', { page, count: pageCount })}
          </span>
        ) : null}
      </footer>
    </article>
  )
}
