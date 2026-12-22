import { create } from 'zustand'
import type { ChatModel } from './api/types.js'
export type { ChatModel }
import type { TtsVoice } from './api/speech.js'
import { normalizeLocation, type UserLocation } from './location.js'

import {
  DEVICE_LOCALE_KEY,
  LEGACY_LOCALE_KEY,
  isChineseLanguage,
  parseLocale,
  parseLocalePreference,
  resolveLocale,
  type Locale,
  type LocalePreference,
} from './locale.js'

export type { Locale, LocalePreference }

/** 主题偏好；默认跟随系统 */
export type ThemePreference = 'light' | 'dark' | 'system'

/** 本机设置，存 localStorage：API Key、语言、主题、位置、朗读音色、深度思考与智能搜索开关、侧边栏收起状态 */
type Settings = {
  apiKey: string | null
  locale: Locale
  localePreference: LocalePreference
  themePreference: ThemePreference
  location: UserLocation | null
  ttsVoice: TtsVoice
  thinking: boolean
  search: boolean
  safetyCheck: boolean
  userMeta: boolean
  autoSync: boolean
  model: ChatModel
  siderCollapsed: boolean
}

const KEYS = {
  apiKey: 'chat-demo:api-key',
  location: 'chat-demo:location',
  themePreference: 'chat-demo:theme-preference',
  ttsVoice: 'chat-demo:tts-voice',
  thinking: 'chat-demo:thinking',
  search: 'chat-demo:search',
  safetyCheck: 'chat-demo:safety-check',
  userMeta: 'chat-demo:user-meta',
  autoSync: 'chat-demo:auto-sync',
  model: 'chat-demo:model',
  siderCollapsed: 'chat-demo:sider-collapsed',
} as const

const read = (key: string) => {
  try {
    return localStorage.getItem(key)
  } catch {
    return null
  }
}

const write = (key: string, value: string | null) => {
  try {
    if (value === null) {
      localStorage.removeItem(key)
    } else {
      localStorage.setItem(key, value)
    }
  } catch {
    // 存储不可用时只在内存中生效
  }
}

const browserLanguage = (): string =>
  typeof navigator === 'undefined' ? '' : navigator.language

/** Keep region selection based on the browser, independently of the UI setting. */
export const isChineseBrowser = (): boolean => isChineseLanguage(browserLanguage())

let deviceLocale = parseLocalePreference(read(DEVICE_LOCALE_KEY))
const readLocalePreference = (): LocalePreference =>
  deviceLocale ?? parseLocale(read(LEGACY_LOCALE_KEY)) ?? 'system'
const initialLocalePreference = readLocalePreference()

const initialLocation = (): UserLocation | null => {
  try {
    const location = normalizeLocation(JSON.parse(read(KEYS.location) ?? 'null'))
    if (!location) {
      return null
    }
    return isChineseBrowser()
      ? location.region === 'CN' && location.province
        ? location
        : null
      : { region: location.region }
  } catch {
    return null
  }
}

/** 未保存过时跟随系统 */
const initialThemePreference = (): ThemePreference => {
  const saved = read(KEYS.themePreference)
  return saved === 'light' || saved === 'dark' ? saved : 'system'
}

/** 未保存过时使用服务端默认音色 stella（海星） */
const initialTtsVoice = (): TtsVoice => (read(KEYS.ttsVoice) === 'tide' ? 'tide' : 'stella')

export const useSettings = create<Settings>(() => ({
  apiKey: read(KEYS.apiKey),
  locale: resolveLocale(initialLocalePreference, browserLanguage()),
  localePreference: initialLocalePreference,
  location: initialLocation(),
  themePreference: initialThemePreference(),
  ttsVoice: initialTtsVoice(),
  thinking: read(KEYS.thinking) === 'true',
  search: read(KEYS.search) === 'true',
  safetyCheck: read(KEYS.safetyCheck) !== 'false',
  userMeta: read(KEYS.userMeta) !== 'false',
  // 账号（family）模式同步恒开，忽略旧的本地 false；BYOK 由同步层单独门控
  autoSync: __JINGLIAO_EDITION__ === 'family' ? true : read(KEYS.autoSync) !== 'false',
  model: read(KEYS.model) === 'deepseek-v4-pro' ? 'deepseek-v4-pro' : 'deepseek-flash',
  siderCollapsed: read(KEYS.siderCollapsed) === 'true',
}))

const applyLocalePreference = (localePreference: LocalePreference) => {
  const locale = resolveLocale(localePreference, browserLanguage())
  const current = useSettings.getState()
  if (localePreference !== current.localePreference || locale !== current.locale) {
    useSettings.setState({ localePreference, locale })
  }
}

export const setLocalePreference = (preference: LocalePreference) => {
  deviceLocale = preference
  write(DEVICE_LOCALE_KEY, preference)
  applyLocalePreference(preference)
}

export const applySyncedLocale = (value: unknown) => {
  const locale = parseLocale(value)
  if (locale && deviceLocale === null) {
    write(LEGACY_LOCALE_KEY, locale)
    applyLocalePreference(locale)
  }
}

export const bindDocumentLocale = (): void => {
  const syncDocument = () => {
    document.documentElement.lang = useSettings.getState().locale
  }
  syncDocument()
  useSettings.subscribe((state, previous) => {
    if (state.locale !== previous.locale) syncDocument()
  })
  window.addEventListener('languagechange', () => {
    // Explicit choices are used as-is, so an OS change cannot override them.
    if (useSettings.getState().localePreference === 'system') applyLocalePreference('system')
  })
  window.addEventListener('storage', (event) => {
    if (event.key !== DEVICE_LOCALE_KEY && event.key !== LEGACY_LOCALE_KEY && event.key !== null) return
    if (event.storageArea !== localStorage || (event.key === LEGACY_LOCALE_KEY && deviceLocale !== null)) return
    deviceLocale = parseLocalePreference(read(DEVICE_LOCALE_KEY))
    applyLocalePreference(readLocalePreference())
  })
}

export const setLocation = (value: UserLocation | null) => {
  const location = normalizeLocation(value)
  write(KEYS.location, location ? JSON.stringify(location) : null)
  useSettings.setState({ location })
}

export const setThemePreference = (themePreference: ThemePreference) => {
  write(KEYS.themePreference, themePreference)
  useSettings.setState({ themePreference })
}

export const setTtsVoice = (ttsVoice: TtsVoice) => {
  write(KEYS.ttsVoice, ttsVoice)
  useSettings.setState({ ttsVoice })
}

export const setApiKey = (apiKey: string | null) => {
  write(KEYS.apiKey, apiKey)
  useSettings.setState({ apiKey })
}

export const setThinking = (thinking: boolean) => {
  write(KEYS.thinking, String(thinking))
  useSettings.setState({ thinking })
}

export const setSearch = (search: boolean) => {
  write(KEYS.search, String(search))
  useSettings.setState({ search })
}

export const setSafetyCheck = (safetyCheck: boolean) => {
  write(KEYS.safetyCheck, String(safetyCheck))
  useSettings.setState({ safetyCheck })
}

export const setUserMeta = (userMeta: boolean) => {
  write(KEYS.userMeta, String(userMeta))
  useSettings.setState({ userMeta })
}

export const setAutoSync = (autoSync: boolean) => {
  write(KEYS.autoSync, String(autoSync))
  useSettings.setState({ autoSync })
}

export const setModel = (model: ChatModel) => {
  write(KEYS.model, model)
  useSettings.setState({ model })
}



export const setSiderCollapsed = (siderCollapsed: boolean) => {
  write(KEYS.siderCollapsed, String(siderCollapsed))
  useSettings.setState({ siderCollapsed })
}
