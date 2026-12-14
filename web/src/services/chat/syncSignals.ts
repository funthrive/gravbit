// 同步 v2 本地信令（令 #063）：服务端会话版本 + 协议能力标记。
// 独立小模块（不依赖 store/db），供 store、syncRemote 双向引用而不形成循环。
const KEY_VERSIONS = 'chat-demo:session-versions'
const KEY_PROTOCOL = 'chat-demo:sync-protocol'

const readVersions = (): Record<string, number> => {
  try {
    const parsed: unknown = JSON.parse(localStorage.getItem(KEY_VERSIONS) ?? '{}')
    return parsed && typeof parsed === 'object' ? (parsed as Record<string, number>) : {}
  } catch {
    return {}
  }
}

/** 本机会话版本（下一次聊天请求要带的 X-Gravbit-Session-Version）；未知=0 */
export const getSessionVersion = (id: string): number => {
  const value = readVersions()[id]
  return typeof value === 'number' && Number.isFinite(value) && value > 0 ? value : 0
}

export const setSessionVersion = (id: string, version: number): void => {
  if (!Number.isFinite(version) || version < 0) {
    return
  }
  try {
    const versions = readVersions()
    if (versions[id] === version) {
      return
    }
    versions[id] = version
    localStorage.setItem(KEY_VERSIONS, JSON.stringify(versions))
  } catch {
    // 存储不可用时仅本次会话内失效
  }
}

/** v2 能力：一旦探测到就保持（本页+持久化），避免灰度期在 v1/v2 行为间摆动 */
let protocolV2 = ((): boolean => {
  try {
    return localStorage.getItem(KEY_PROTOCOL) === '2'
  } catch {
    return false
  }
})()

export const isSyncV2 = (): boolean => protocolV2

export const markSyncV2 = (): void => {
  if (protocolV2) {
    return
  }
  protocolV2 = true
  try {
    localStorage.setItem(KEY_PROTOCOL, '2')
  } catch {
    // 忽略
  }
  console.info('[sync] 同步 v2 已启用（服务端版本信令）')
}
