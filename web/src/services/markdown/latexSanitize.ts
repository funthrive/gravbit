// 令 #085：模型输出的畸形 LaTeX 清洗。
// 目标：常见笔误/夹断先修复；修不了的交给 KaTeX(throwOnError:false) 判定，
// 仍失败则由渲染层显示「公式无法显示」占位，绝不把反斜杠原文铺到正文。
const TYPO_REPLACEMENTS: [RegExp, string][] = [
  [/\\qquuad\b/g, '\\quad'],
  [/\\qquadd\b/g, '\\quad'],
  [/\\qqquadd\b/g, '\\quad'],
  [/\\qqad\b/g, '\\quad'],
  [/\\qqud\b/g, '\\quad'],
  [/\\qaud\b/g, '\\quad'],
  [/\\quadd\b/g, '\\quad'],
  [/\\qquad\b/g, '\\qquad'],
]

/** 去掉控制字符/零宽字符与全角反斜杠 */
const normalizeChars = (input: string): string =>
  input
    .replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u200b-\u200f\u2028\u2029\ufeff]/g, '')
    .replace(/＼/g, '\\')

/** `\int_` / `\int^` 后面缺内容时补空组，避免 KaTeX 解析失败 */
const fixMissingGroups = (input: string): string =>
  input.replace(/\\(int|sum|prod|lim)([_^])(?!\s*\{)/g, '\\$1$2{}')

/** `\sim,` 这类命令后紧跟标点的常见畸形 */
const fixCommandPunctuation = (input: string): string =>
  input.replace(/\\(sim|approx|neq|le|ge|to|rightarrow|infty)\s*([,，;；])/g, '\\$1')

/** 花括号配平：丢弃多余的 `}`，结尾补齐缺失的 `}`（跳过转义 \{ \}） */
const balanceBraces = (input: string): string => {
  let depth = 0
  let output = ''
  for (let i = 0; i < input.length; i++) {
    const char = input[i]
    if (char === '\\') {
      output += char
      if (i + 1 < input.length) {
        output += input[i + 1]
        i++
      }
      continue
    }
    if (char === '{') {
      depth++
      output += char
      continue
    }
    if (char === '}') {
      if (depth === 0) {
        continue
      }
      depth--
      output += char
      continue
    }
    output += char
  }
  if (depth > 0) {
    output += '}'.repeat(depth)
  }
  return output
}

/** \left/\right 配对修正：数量不等或 \left 后缺定界符时去掉该命令，保留原括号 */
const fixLeftRight = (input: string): string => {
  let output = input.replace(/\\left(?=\s*\\right)/g, '')
  const leftCount = (output.match(/\\left\b/g) ?? []).length
  const rightCount = (output.match(/\\right\b/g) ?? []).length
  if (leftCount !== rightCount) {
    output = output.replace(/\\left\b/g, '').replace(/\\right\b/g, '')
  }
  // \left 后必须跟定界符；跟字母/数字属于畸形
  output = output.replace(/\\left(?=\s*[A-Za-z0-9])/g, '')
  return output
}

export const sanitizeLatex = (raw: string): string => {
  let value = normalizeChars(raw)
  for (const [pattern, replacement] of TYPO_REPLACEMENTS) {
    value = value.replace(pattern, replacement)
  }
  // 令 #085 明确要求：\1 按 \left 处理，再走配对修正把无效的 \left 去掉
  value = value.replace(/\\1\b/g, '\\left')
  value = fixCommandPunctuation(value)
  value = fixMissingGroups(value)
  value = fixLeftRight(value)
  value = balanceBraces(value)
  // 结尾孤立反斜杠
  value = value.replace(/\\\s*$/, '')
  return value.trim()
}

/** 文本节点里可识别的 LaTeX 片段（命令 + ASCII 数学 token，遇到中文/空白边界停止） */
export const LATEX_TEXT_RUN =
  /\\[a-zA-Z0-9]+(?:[ \t]*(?:\\[a-zA-Z0-9]+|[{}\[\]()+\-*/=^_.0-9A-Za-z,|<>!])*)*/g
