export type Locale = 'zh-CN' | 'en-US'
export type LocalePreference = Locale | 'system'

export const DEVICE_LOCALE_KEY = 'gravbit:ui-language'
export const LEGACY_LOCALE_KEY = 'chat-demo:locale'

export const parseLocale = (value: unknown): Locale | null =>
  value === 'zh-CN' || value === 'en-US' ? value : null

export const parseLocalePreference = (value: unknown): LocalePreference | null =>
  value === 'system' ? value : parseLocale(value)

export const isChineseLanguage = (language: string): boolean =>
  /^zh(?:-|$)/i.test(language.trim())

export const resolveLocale = (choice: LocalePreference, language: string): Locale =>
  choice === 'system' ? (isChineseLanguage(language) ? 'zh-CN' : 'en-US') : choice
