import type { MouseEvent } from 'react'
import type { Source } from '../../services/chat/view.js'
import { HoverCard, type HoverCardTrigger } from './HoverCard.js'
import { openCitationPanel } from './CitationPanel.js'
import { SourceCard } from './SourceCard.js'
import { useMarkdownStaticMode } from '../markdown/MarkdownStaticMode.js'

/**
 * 正文里 [citation:N] / 裸 [N] 的数字角标：悬停预览来源，**点击打开来源面板**（W-13 令 #040：
 * 面板显示标题/站点/URL/摘要，可继续打开原文）。角标使用带 link 角色的 span，样式由 .ds-markdown-cite 提供。
 */
export const CitationLink = ({ source }: { source: Source }) => {
  const staticMode = useMarkdownStaticMode()
  if (staticMode) {
    return <span className="ds-markdown-cite">{source.index}</span>
  }
  const open = (event: MouseEvent<HTMLElement>) => {
    event.preventDefault()
    event.stopPropagation()
    openCitationPanel(source)
  }
  const renderTrigger: HoverCardTrigger = ({ domRef, domProps }) => (
    <span ref={domRef} className="ds-markdown-cite" {...domProps} role="link" onClick={open}>
      {source.index}
    </span>
  )
  return (
    <HoverCard renderTrigger={renderTrigger}>
      <SourceCard source={source} />
    </HoverCard>
  )
}
