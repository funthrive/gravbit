import { memo, useEffect, useMemo, useRef, useState } from 'react'
import { ensureKatex, type Katex } from '../../services/markdown/katex.js'
import { sanitizeLatex } from '../../services/markdown/latexSanitize.js'

/** renderToString 外层包裹的标签，组件自己渲染外层，这里切掉 */
const KATEX_WRAPPER = {
  inline: ['<span class="katex">', '</span>'],
  display: ['<span class="katex-display"><span class="katex">', '</span></span>'],
} as const

type MathHtmlResult = {
  html: string
  renderMode: 'katex' | 'fallback'
}

const noop = () => {}

const stripWrapper = (html: string, isInline: boolean): string => {
  const [prefix, suffix] = KATEX_WRAPPER[isInline ? 'inline' : 'display']
  return html.startsWith(prefix) && html.endsWith(suffix)
    ? html.slice(prefix.length, -suffix.length)
    : html
}

/** 渲染结果里若仍能看到反斜杠（KaTeX 把不认识的命令当文本输出），一律改占位 */
const showsLatexSource = (html: string): boolean => {
  if (html.includes('katex-error')) {
    return true
  }
  const visible = html
    .replace(/<annotation[\s\S]*?<\/annotation>/g, '')
    .replace(/<[^>]*>/g, '')
    .replace(/&nbsp;/g, ' ')
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
  return visible.includes('\\')
}

const renderMath = (katex: Katex, input: string, isInline: boolean): MathHtmlResult => {
  const safe = sanitizeLatex(input)
  const options = { strict: false as const, displayMode: !isInline }
  try {
    // #193：KaTeX 抛错才视为真失败；成功渲染即使含反斜杠字形（\backslash / \textbackslash）也照常出公式。
    const html = katex.renderToString(safe, { ...options, throwOnError: true })
    return { html: stripWrapper(html, isInline), renderMode: 'katex' }
  } catch {
    // 修不了的畸形片段：让 KaTeX 以非抛错模式再试一次；
    // 输出里一旦出现 katex-error（会把原文渲染出来）就降级为原文纯文本，绝不把 KaTeX 错误红字铺到正文。
    try {
      const html = katex.renderToString(safe, { ...options, throwOnError: false })
      if (!showsLatexSource(html)) {
        return { html: stripWrapper(html, isInline), renderMode: 'katex' }
      }
    } catch {
      // 落入原文纯文本
    }
    return { html: '', renderMode: 'fallback' }
  }
}

/** KaTeX 渲染公式；流式中公式未写完时保留上次成功结果，最终失败给可读占位 */
const useMathHtml = (input: string, isInline: boolean, loading: boolean): MathHtmlResult => {
  const previousResultRef = useRef<MathHtmlResult | null>(null)
  const katexRef = useRef(ensureKatex())
  const [katex, setKatex] = useState<Katex | null>(
    katexRef.current instanceof Promise ? null : katexRef.current
  )

  useEffect(() => {
    if (katexRef.current instanceof Promise) {
      katexRef.current.then(setKatex, noop)
    }
  }, [])

  return useMemo((): MathHtmlResult => {
    if (!katex) {
      return { html: '', renderMode: 'fallback' }
    }
    const result = renderMath(katex, input, isInline)
    if (result.renderMode === 'katex') {
      previousResultRef.current = result
      return result
    }
    // 流式中未写完的公式保留上次成功结果；最终失败必须给占位，不能复用旧成功结果
    return loading ? (previousResultRef.current ?? result) : result
  }, [input, isInline, katex, loading])
}

/** KaTeX 真失败时的降级：原文纯文本，可选中复制，按代码样式展示（不做按钮/chip） */
const MathSource = ({ value, block }: { value: string; block: boolean }) =>
  block ? (
    <pre className="ds-math-source">
      <code>{value}</code>
    </pre>
  ) : (
    <code className="ds-math-source-inline">{value}</code>
  )

export const MathBlock = memo(function MathBlock({ value, loading = false }: { value: string; loading?: boolean }) {
  const { html, renderMode } = useMathHtml(value, false, loading)
  if (renderMode === 'fallback') {
    return <MathSource value={value} block />
  }
  return (
    <span className="katex-display ds-markdown-math">
      <span className="katex" dangerouslySetInnerHTML={{ __html: html }}></span>
    </span>
  )
})

export const InlineMath = memo(function InlineMath({ value, loading = false }: { value: string; loading?: boolean }) {
  const { html, renderMode } = useMathHtml(value, true, loading)
  if (renderMode === 'fallback') {
    return <MathSource value={value} block={false} />
  }
  return <span className="katex" dangerouslySetInnerHTML={{ __html: html }}></span>
})
