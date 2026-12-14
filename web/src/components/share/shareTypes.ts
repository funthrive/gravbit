import type { Source } from '../../services/chat/view.js'

export type ShareMessage = {
  id: string
  role: 'user' | 'assistant'
  content: string
  thinkingSeconds?: number
  sources?: Source[]
}

export type ShareSession = {
  id: string
  title: string
  messages: ShareMessage[]
}

export type ShareDocument =
  | {
      kind: 'reply'
      title: string
      question?: string
      markdown: string
      thinkingSeconds?: number
      sources: Source[]
    }
  | {
      kind: 'excerpt'
      title: string
      html: string
      text: string
      excerptedAt: string
    }
  | {
      kind: 'sessions'
      title: string
      sessions: ShareSession[]
    }
