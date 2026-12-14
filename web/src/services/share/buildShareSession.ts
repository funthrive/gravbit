import { describeReply } from '../chat/describe.js'
import { getVisibleMessages } from '../chat/branches.js'
import type { Session } from '../chat/types.js'
import { buildReplyView, getTotalThinkingSeconds } from '../chat/view.js'
import type { ShareSession } from '../../components/share/shareTypes.js'

export const buildShareSession = (session: Session, fallbackTitle: string): ShareSession => {
  const messages = getVisibleMessages(session)
  const shared: ShareSession['messages'] = []
  for (const message of messages) {
    if (message.role === 'user') {
      if (message.content) {
        shared.push({ id: message.id, role: 'user', content: message.content })
      }
      continue
    }
    const view = buildReplyView(message, false)
    const notice = describeReply(message)
    const content = [
      ...view.steps.filter((step) => step.type === 'text').map((step) => step.markdown),
      view.answer?.markdown,
      notice?.presentation === 'response' ? notice.text : null,
    ]
      .filter((part): part is string => Boolean(part))
      .join('\n\n')
    if (!content) {
      continue
    }
    shared.push({
      id: message.id,
      role: 'assistant',
      content,
      thinkingSeconds: getTotalThinkingSeconds(view.steps, Date.now()) ?? undefined,
      sources: view.sources.map((source) => ({ ...source })),
    })
  }
  return {
    id: session.id,
    title: session.title || fallbackTitle,
    messages: shared,
  }
}
