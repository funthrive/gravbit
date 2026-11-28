import { createId } from '../../utils/id.js'
import { translate } from '../../i18n/index.js'
import { appendBranch } from '../chat/branches.js'
import { loadSession } from '../chat/db.js'
import { addAndOpenSession } from '../chat/store.js'
import { pushImportedSessions, restoreShareFork } from '../chat/syncRemote.js'
import { apiFetch } from './account.js'
import { ACCOUNT_DATA_EPOCH_KEY, getMode } from './byok.js'
import { getShareForkId } from './conversationShareLink.js'

export const continueConversationShare = async (
  shareId: string,
  signal: AbortSignal
): Promise<'opened' | 'unavailable'> => {
  const epoch = localStorage.getItem(ACCOUNT_DATA_EPOCH_KEY)
  const assertCurrent = () => {
    signal.throwIfAborted()
    if (getMode() !== 'platform' || localStorage.getItem(ACCOUNT_DATA_EPOCH_KEY) !== epoch) {
      throw new Error('Account mode or data changed')
    }
  }
  assertCurrent()
  const account = (await apiFetch('me', { cache: 'no-store', signal })) as { id?: unknown }
  assertCurrent()
  if (typeof account.id !== 'string' || !account.id) {
    throw new Error('Current account is unavailable')
  }
  const response = await fetch(`/api/v1/conversation-shares/${shareId}`, {
    cache: 'no-store',
    credentials: 'omit',
    signal,
  })
  if (response.status === 404 || response.status === 410) {
    return 'unavailable'
  }
  if (!response.ok) {
    throw new Error('Could not load the conversation share')
  }
  const share = (await response.json()) as { question?: unknown; answer?: unknown }
  if (
    typeof share.question !== 'string' ||
    !share.question.trim() ||
    typeof share.answer !== 'string' ||
    !share.answer.trim()
  ) {
    throw new Error('Invalid conversation share payload')
  }
  const id = await getShareForkId(account.id, shareId)
  if (!(await loadSession(id))) {
    // 只有云端没有已有副本时，才在这台设备新建。
    await restoreShareFork(id, signal, assertCurrent)
  }
  assertCurrent()

  const now = Date.now()
  const title = share.question.replace(/\s+/g, ' ').trim().slice(0, 80) || translate('untitledChat')
  const session = appendBranch(
    { id, title, createdAt: now, updatedAt: now, rootMessageId: null, messages: [] },
    null,
    [
      { id: createId(), role: 'user', content: share.question, files: [], createdAt: now },
      {
        id: createId(),
        role: 'assistant',
        model: null,
        prefix: false,
        status: 'done',
        blocks: [{ type: 'text', text: share.answer }],
        createdAt: now,
      },
    ]
  )
  const created = await addAndOpenSession(session)
  assertCurrent()
  if (created) {
    // 复用同一账户的私有会话导入同步。后续发送沿用普通会话同步。
    void pushImportedSessions([id])
  }
  return 'opened'
}
