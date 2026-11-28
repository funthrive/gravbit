import type { Node as MdAstNode, Nodes, Parent, RootContent, Root, Text } from 'mdast'
import { findAndReplace } from 'mdast-util-find-and-replace'
import { fromMarkdown } from 'mdast-util-from-markdown'
import { gfmFromMarkdown } from 'mdast-util-gfm'
import { mathFromMarkdown } from 'mdast-util-math'
import { gfm } from 'micromark-extension-gfm'
import { math } from 'micromark-extension-llm-math'
import type { Source } from '../chat/view.js'
import { LATEX_TEXT_RUN } from './latexSanitize.js'

/** 正文里的 [citation:N]，已换成对应来源 */
export interface CitationNode extends MdAstNode {
  type: 'citation'
  source: Source
}

declare module 'mdast' {
  interface RootContentMap {
    citation: CitationNode
  }

  interface PhrasingContentMap {
    citation: CitationNode
  }
}


/** 流式中把未闭合的粗体/删除线/反引号/公式定界符缓冲掉：保留文字内容，不把控制符铺到正文。
 * 最终（loading=false）不处理，畸形块仍走正式解析/占位。 */
const bufferIncompleteMarkers = (input: string): string => {
  const stripRuns = (line: string, pattern: RegExp): string => {
    const positions = [...line.matchAll(pattern)].map((m) => ({ index: m.index ?? 0, run: m[0] }))
    if (positions.length < 2) {
      return positions.length === 1 ? line.slice(0, positions[0].index) + line.slice(positions[0].index + positions[0].run.length) : line
    }
    const byRun = new Map<string, number[]>()
    positions.forEach((item, index) => {
      const list = byRun.get(item.run) ?? []
      list.push(index)
      byRun.set(item.run, list)
    })
    const remove = new Set<number>()
    for (const list of byRun.values()) {
      if (list.length % 2 === 1) remove.add(list[list.length - 1]!)
    }
    if (remove.size === 0) return line
    let output = ''
    let cursor = 0
    positions.forEach((item, index) => {
      if (!remove.has(index)) return
      output += line.slice(cursor, item.index)
      cursor = item.index + item.run.length
    })
    return output + line.slice(cursor)
  }
  const lines = input.split(/(?<=\n)/)
  const out: string[] = []
  let fence: string | null = null
  for (const line of lines) {
    const marker = /^(\s*)(`{3,}|~{3,})/.exec(line)?.[2]
    if (!fence && marker) {
      fence = marker[0]!
      out.push(line)
      continue
    }
    if (fence && marker && marker[0] === fence) {
      fence = null
      out.push(line)
      continue
    }
    if (fence) {
      out.push(line)
      continue
    }
    let value = line
    value = stripRuns(value, /\*{1,3}/g)
    value = stripRuns(value, /~~/g)
    value = stripRuns(value, /`+/g)
    value = stripRuns(value, /\$\$/g)
    value = stripRuns(value, /\$/g)
    out.push(value)
  }
  if (fence) out.push(`\n${fence}\n`)
  return out.join('')
}

const text = (value: string): Text => ({ type: 'text', value })

/**
 * #276（#275 实锤）：display `$$…$$` 配对体若是散文则不按公式配对、按正文渲染。
 * 未闭合/误配的 $$ 会把大段散文（小节标题、段落）吞进公式块：KaTeX 失败时出「公式源码」灰块
 * （#266 同机制），成功时把散文排版成公式（#275 吞「方括号」标题案例）。与思考路径 #266
 * 的行内 $ 摘除行为对齐：真公式（aligned/cases/长单行数学式）CJK 占比低，不误伤。
 */
const isProseMathBody = (body: string): boolean => {
  const content = body.trim()
  if (!content) {
    return false
  }
  const cjk = (content.match(/[\u4e00-\u9fff]/g) ?? []).length
  if (cjk >= 8) {
    return true
  }
  const compact = content.replace(/\s+/g, '')
  if (cjk >= 1 && cjk / Math.max(1, compact.length) >= 0.15) {
    return true
  }
  // 空行分段（多段落）= markdown 正文特征，合法 display 公式内不会出现空行
  if (/\n[ \t]*\n/.test(content)) {
    return true
  }
  // markdown 块级标记行（标题/列表）= 正文特征
  if (/^#{1,6}\s/m.test(content) || /^[-*+]\s/m.test(content) || /^\d+[.)]\s/m.test(content)) {
    return true
  }
  return false
}

/** 线性扫描配对 $$ 定界符：散文体摘除定界符（按正文渲染），公式体原样保留 */
const demoteProseDisplayMath = (input: string): string => {
  if (!input.includes('$$')) {
    return input
  }
  let out = ''
  let cursor = 0
  for (;;) {
    const open = input.indexOf('$$', cursor)
    if (open < 0) {
      out += input.slice(cursor)
      break
    }
    const close = input.indexOf('$$', open + 2)
    if (close < 0) {
      out += input.slice(cursor)
      break
    }
    const body = input.slice(open + 2, close)
    out += input.slice(cursor, open)
    out += isProseMathBody(body) ? body : `$$${body}$$`
    cursor = close + 2
  }
  return out
}

/**
 * 令 #085：补齐四种数学定界符。`$$...$$` 由解析器处理；这里把 `\[...\]` 与 `\(...\)`
 * 归一成 $ / $$。代码块与行内代码原样跳过。
 * 2026-11-22 修：`$$\n...\n$$` 才是该 math 扩展的块级形态；`$$...$$` 单行会被当成
 * inlineMath，而 `$$body\n$$` 会解析成空 math。统一输出 `$$\nbody\n$$` 并丢弃空公式，
 * 避免块公式空白、`\(\)` 漏成字面 `$$`。
 * #276：转换后经 demoteProseDisplayMath——散文体 $$ 配对不按公式渲染（防吞行/防灰块）。
 */
const normalizeMathDelimiters = (input: string): string => {
  const display = (body: string): string => {
    const value = body.trim()
    return value ? `$$\n${value}\n$$` : ''
  }
  const segments = input.split(/(```[\s\S]*?```|~~~[\s\S]*?~~~|`[^`\n]*`)/g)
  return segments
    .map((segment, index) => {
      if (index % 2 === 1) {
        return segment
      }
      let value = segment.replace(/\\\[([\s\S]*?)\\\]/g, (_match, body: string) => display(body))
      value = value.replace(/\\\(([\s\S]*?)\\\)/g, (_match, body: string) =>
        body.includes('\n') ? display(body) : body.trim() ? `$${body.trim()}$` : ''
      )
      return demoteProseDisplayMath(value)
    })
    .join('')
}

/**
 * 解析正文，并把渲染器不单独处理的节点提前换掉，渲染时无需再读原文：
 * - 传入 sources 时，[citation:N] 换成角标节点，找不到来源的直接去掉
 * - disableLink 时链接只保留文字
 * - 删除线保留原样的 ~ 定界符，脚注、引用式链接与定义显示原文
 */
export function toMdAst(
  input: string,
  { sources, disableLink, loading = false }: { sources: Source[] | undefined; disableLink: boolean; loading?: boolean }
): Root {
  const source = normalizeMathDelimiters(loading ? bufferIncompleteMarkers(input) : input)
  const ast = fromMarkdown(source, {
    extensions: [
      // codeIndented 语法导致有前导空格的列表无法正常渲染
      { ...gfm(), disable: { null: ['codeIndented'] } },
      math({ singleDollarTextMath: true }),
    ],
    mdastExtensions: [gfmFromMarkdown(), mathFromMarkdown()],
  })
  if (sources) {
    const sourcesByIndex = new Map(sources.map((source) => [source.index, source]))
    findAndReplace(
      ast,
      [
        [
          /\[citation:(\d+)\]/g,
          (_: string, index: string): CitationNode | '' => {
            const source = sourcesByIndex.get(Number(index))
            return source ? { type: 'citation', source } : ''
          },
        ],
        // W-13（令 #040）：裸 [N] 同样可点（1≤N≤来源数；代码块/行内代码/linkReference 内不转）
        [
          /\[(\d{1,3})\]/g,
          (match: string, index: string): CitationNode | string => {
            const n = Number(index)
            const source = n >= 1 && n <= sources.length ? sources[n - 1] : undefined
            return source ? { type: 'citation', source } : match
          },
        ],
      ],
      { ignore: ['linkReference', 'inlineCode', 'code'] }
    )
  }
  const raw = (node: Nodes) => source.slice(node.position?.start.offset, node.position?.end.offset)
  // 先处理子节点，再按需把当前节点换成若干节点
  const simplify = (node: Nodes): Nodes[] => {
    if ('children' in node) {
      ;(node as Parent).children = node.children.flatMap(simplify) as RootContent[]
    }
    switch (node.type) {
      case 'text': {
        // 令 #085：正文里漏出的裸 LaTeX 片段交给公式渲染器（失败显示占位，绝不铺反斜杠原文）
        // 先行清理 `}{` 夹断，避免残留在正文里
        let cleaned = node.value.replace(/\}\{/g, '}')
        // 流式中解析器仍未配对的强调/删除线/行内代码/公式定界符不能铺到正文
        if (loading) {
          cleaned = cleaned.replace(/(^|[^\\])(\*{1,3}|~~|`+|\${1,2})/g, '$1')
        }
        if (!/\\[a-zA-Z]/.test(cleaned)) {
          return cleaned === node.value ? [node] : [text(cleaned)]
        }
        const parts: Nodes[] = []
        let last = 0
        for (const match of cleaned.matchAll(LATEX_TEXT_RUN)) {
          const index = match.index ?? 0
          if (index > last) {
            parts.push(text(cleaned.slice(last, index)))
          }
          parts.push({ type: 'inlineMath', value: match[0] } as Nodes)
          last = index + match[0].length
        }
        if (last < cleaned.length) {
          parts.push(text(cleaned.slice(last)))
        }
        // 片段切分后仍残留的孤立反斜杠不再铺到正文（绝不显示裸 LaTeX）
        for (let i = 0; i < parts.length; i++) {
          const part = parts[i]
          if (part.type === 'text' && part.value.includes('\\')) {
            parts[i] = text(part.value.replace(/\\/g, ''))
          }
        }
        return parts.length > 0 ? parts : [node]
      }
      case 'link':
        return disableLink ? node.children : [node]
      case 'delete':
        // P2（令 #119）：当前 web 不扩展删除线样式，降级为纯文本，不露 ~~ 定界符
        return node.children
      case 'footnoteReference':
      case 'imageReference':
      case 'linkReference':
        return [text(raw(node))]
      case 'footnoteDefinition':
      case 'definition':
        return [{ type: 'paragraph', children: [text(raw(node))] }]
      default:
        return [node]
    }
  }
  simplify(ast)
  mergeTrailingDisplayDirectives(ast)
  return ast
}

/** `\tag{1}` / `\tag*{1}` / `\nonumber` / `\notag` 是 display math 指令；模型常把它们写在
 * `$$...$$` 之后单独一行。解析后会变成独立的 inlineMath 并在 inline 模式抛错（旧版即
 * “公式渲染成功 + 后面跟一个公式无法显示 chip”）。这里把它们并回前一个显示公式。 */
const DISPLAY_DIRECTIVE = /^(?:\\tag\*?\{[^{}]*\}|\\nonumber|\\notag)$/
const directiveOf = (node: RootContent): string | null => {
  if (node.type !== 'paragraph' || node.children.length !== 1) {
    return null
  }
  const only = node.children[0]!
  const value = only.type === 'inlineMath' || only.type === 'text' ? only.value.trim() : ''
  return DISPLAY_DIRECTIVE.test(value) ? value : null
}
const mergeTrailingDisplayDirectives = (parent: Parent): void => {
  const children = parent.children as Nodes[]
  // 先递归到子层（列表项/引用块/表格单元格），再处理当前层
  for (const child of children) {
    if ('children' in child) {
      mergeTrailingDisplayDirectives(child as Parent)
    }
  }
  let index = 0
  while (index < children.length - 1) {
    const child = children[index]!
    const directive = directiveOf(children[index + 1] as RootContent)
    if (!directive) {
      index += 1
      continue
    }
    if (child.type === 'math') {
      child.value = `${child.value.trim()} ${directive}`
      children.splice(index + 1, 1)
      continue
    }
    // 单行 `$$...$$` 会解析成 paragraph > inlineMath；带 tag 时升级为块公式
    if (
      child.type === 'paragraph' &&
      child.children.length === 1 &&
      child.children[0]!.type === 'inlineMath' &&
      child.children[0]!.value.trim()
    ) {
      const math = {
        type: 'math',
        value: `${child.children[0]!.value.trim()} ${directive}`,
      } as Nodes
      children.splice(index, 2, math)
      continue
    }
    index += 1
  }
}
