// Gravbit BYOK 自带 Key 模式（属主定案）：Key 仅存本设备不上传；聊天/文件/语音直连官方；
// 历史/设置全本地；服务器同步停用；与平台模式可切换（本地记忆，切换即 reload）。
// #227：账号与自带 Key 互斥——平台模式下不得保留本地 Key（登录即删，防止被当作账号凭据回传）。
const MODE_KEY = 'chat-demo:mode'
const API_KEY = 'chat-demo:api-key'
/** BYOK 专用备份：gate 登录态会在 HTML 里覆写 api-key（占位 Key），备份用于 BYOK 启动时恢复用户 Key */
const BYOK_KEY_BACKUP = 'chat-demo:byok-key'
const PLATFORM_PLACEHOLDER_KEY = 'sk-gravbit-family'
export const ACCOUNT_DATA_EPOCH_KEY = 'chat-demo:account-data-epoch'
/** 本次登录已提示过「已清除 Key」；logout/exitByok 时清掉，下次登录再提示 */
export const KEY_CLEAR_NOTIFIED = 'chat-demo:key-clear-notified'
/** 迁移登录成功会整页跳转，用它把「已清除 Key」提示带到下一页 */
export const KEY_CLEAR_PENDING = 'chat-demo:key-clear-pending'

export type GravbitMode = 'platform' | 'byok'

export const getMode = (): GravbitMode =>
  __GRAVBIT_STANDALONE__ ||
  (__JINGLIAO_EDITION__ === 'family' && localStorage.getItem(MODE_KEY) === 'byok')
    ? 'byok' : 'platform'

/** Invalidate in-flight account writes in all tabs before changing shared account data. */
export const invalidateAccountData = (): void => {
  try {
    localStorage.setItem(ACCOUNT_DATA_EPOCH_KEY, crypto.randomUUID())
  } catch {
    // Account cleanup can still proceed when browser storage is unavailable.
  }
}

/** 本机是否存有 Key（/byok 与迁移登录前提示用） */
export const hasSavedKey = (): boolean => {
  try {
    if (__GRAVBIT_STANDALONE__) {
      return [localStorage.getItem(API_KEY), localStorage.getItem(BYOK_KEY_BACKUP)]
        .some((key) => Boolean(key?.trim()) && key !== PLATFORM_PLACEHOLDER_KEY)
    }
    return localStorage.getItem(API_KEY) !== null || localStorage.getItem(BYOK_KEY_BACKUP) !== null
  } catch {
    return false
  }
}

/**
 * #227：平台模式启动时删除本地 Key（含 gate 注入的占位 Key 与 BYOK 备份）。
 * BYOK 模式不动；返回是否确实删除了一条。
 */
export const clearPlatformSavedKey = (): boolean => {
  if (__JINGLIAO_EDITION__ !== 'family' || getMode() === 'byok') {
    return false
  }
  try {
    let removed = false
    for (const key of [API_KEY, BYOK_KEY_BACKUP]) {
      if (localStorage.getItem(key) !== null) {
        localStorage.removeItem(key)
        removed = true
      }
    }
    return removed
  } catch {
    return false
  }
}

/**
 * #227 反向：BYOK 模式启动时从备份恢复用户 Key。
 * gate 登录态会把 api-key 覆写成 sk-gravbit-family；有备份时以备份为准。
 */
export const restoreByokKey = (): string | null => {
  if (__JINGLIAO_EDITION__ !== 'family' || getMode() !== 'byok') {
    return null
  }
  try {
    const backup = localStorage.getItem(BYOK_KEY_BACKUP)
    const current = localStorage.getItem(API_KEY)
    if (backup) {
      if (current !== backup) {
        localStorage.setItem(API_KEY, backup)
      }
      return backup
    }
    // 老版本只有 api-key：补建备份；占位 Key 不补，避免把 gate 占位值当成用户 Key 持久化
    if (current && current !== PLATFORM_PLACEHOLDER_KEY) {
      localStorage.setItem(BYOK_KEY_BACKUP, current)
      return current
    }
    return null
  } catch {
    return null
  }
}

/** 更新 BYOK Key（同时更新备份；调用方负责同步 settings store） */
export const setByokKey = (key: string): void => {
  const previous = localStorage.getItem(API_KEY)
  localStorage.setItem(API_KEY, key)
  try {
    localStorage.setItem(BYOK_KEY_BACKUP, key)
  } catch (error) {
    if (previous === null) localStorage.removeItem(API_KEY)
    else localStorage.setItem(API_KEY, previous)
    throw error
  }
}

/**
 * 进入 BYOK：记 mode+保存 Key（仅本设备）。
 * W-13（令 #040）：BYOK 与平台数据分开——进入前清空本机平台历史与设置（调用方在写 mode 前调用
 * clearAllAccountData；此处保留纯写入语义，清理由 ByokSetup 入口执行）。
 */
export const enterByok = (key: string): void => {
  invalidateAccountData()
  localStorage.setItem(MODE_KEY, 'byok')
  setByokKey(key)
}

/** 迁移登录成功、跳转前登记：下一页显示「已清除本地保存的 Key」 */
export const markKeyClearToastPending = (): void => {
  try {
    sessionStorage.setItem(KEY_CLEAR_PENDING, '1')
  } catch {
    // 存储不可用：跳过
  }
}

/** 退出 BYOK 回平台登录（清 mode+本地 Key+备份；会话数据保留在本地库） */
export const exitByok = (): void => {
  invalidateAccountData()
  localStorage.removeItem(MODE_KEY)
  localStorage.removeItem(API_KEY)
  localStorage.removeItem(BYOK_KEY_BACKUP)
  try {
    sessionStorage.removeItem(KEY_CLEAR_NOTIFIED)
    sessionStorage.removeItem(KEY_CLEAR_PENDING)
  } catch {
    // 存储不可用：跳过
  }
}
