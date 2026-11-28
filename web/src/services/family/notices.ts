// W-9（令 #024 / 契约 §6.6）：公告/更新说明一次性弹窗（platform 模式；BYOK 零请求）。
// 打开/回前台拉 GET /api/v1/notices?platform=web（仅本人未 ack 的生效条目）→ 圆角居中弹窗一条一弹（排队）→
// 「知道了」POST /notices/ack（幂等；per-user 跨设备只弹一次）；网络失败静默不打扰。
import { create } from 'zustand'
import { apiFetch, isFamilyEdition } from './account.js'
import { getMode } from './byok.js'

export type Notice = { id: string; type: 'announcement' | 'release'; title: string; body: string }

type NoticeState = {
  /** 待弹队列（按发布顺序） */
  queue: Notice[]
}

export const useNotices = create<NoticeState>(() => ({ queue: [] }))

let fetching = false

/** 拉取未读公告（静默；BYOK/非 family 跳过=零请求） */
export const refreshNotices = async (): Promise<void> => {
  if (!isFamilyEdition() || getMode() === 'byok' || fetching) {
    return
  }
  fetching = true
  try {
    const list = (await apiFetch('notices?platform=web', undefined, { silent: true })) as
      | { items?: Notice[] }
      | Notice[]
    const items = Array.isArray(list) ? list : (list.items ?? [])
    const known = new Set(useNotices.getState().queue.map((item) => item.id))
    const fresh = items.filter(
      (item) =>
        typeof item?.id === 'string' &&
        typeof item.title === 'string' &&
        typeof item.body === 'string' &&
        !known.has(item.id)
    )
    if (fresh.length > 0) {
      useNotices.setState((state) => ({ queue: [...state.queue, ...fresh] }))
    }
  } catch {
    // 网络失败静默
  } finally {
    fetching = false
  }
}

/** 当前弹窗（队列头） */
export const currentNotice = (): Notice | null => useNotices.getState().queue[0] ?? null

/** 「知道了」：ack（幂等、静默失败也本端出队，避免反复打扰）→ 弹下一条 */
export const ackCurrentNotice = (): void => {
  const notice = useNotices.getState().queue[0]
  if (!notice) {
    return
  }
  useNotices.setState((state) => ({ queue: state.queue.slice(1) }))
  void apiFetch('notices/ack', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ id: notice.id }),
  }, { silent: true }).catch(() => undefined)
}

let started = false
/** 挂载一次：启动拉一次 + 回前台再拉（不轮询） */
export const startNotices = (): void => {
  if (!isFamilyEdition() || getMode() === 'byok' || started) {
    return
  }
  started = true
  void refreshNotices()
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') {
      void refreshNotices()
    }
  })
}
