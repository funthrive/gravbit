const SHARE_ID = /^[A-Za-z0-9_-]{32}$/
const SHARE_FORK_PREFIX = 'share-fork-'

export const getContinuationShareId = (url: URL): string | null => {
  const id = url.pathname === '/' ? url.searchParams.get('continueShare') : null
  return id && SHARE_ID.test(id) ? id : null
}

export const consumeContinuationShareId = (id: string): void => {
  const url = new URL(location.href)
  if (getContinuationShareId(url) === id) {
    url.searchParams.delete('continueShare')
    history.replaceState(history.state, '', url)
  }
}

export const getShareForkId = async (recipientId: string, shareId: string): Promise<string> => {
  const key = new TextEncoder().encode(JSON.stringify([recipientId, shareId]))
  const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', key))
  return SHARE_FORK_PREFIX + Array.from(digest, (byte) => byte.toString(16).padStart(2, '0')).join('')
}

export const isShareFork = (id: string): boolean => id.startsWith(SHARE_FORK_PREFIX)
