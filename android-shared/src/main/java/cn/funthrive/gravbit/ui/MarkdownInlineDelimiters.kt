package cn.funthrive.gravbit.ui

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em

internal enum class InlineDelimiterKind {
    Star, Underscore, Strike, Superscript, Subscript;

    fun style(length: Int): SpanStyle = when (this) {
        Star, Underscore -> if (length == 2) SpanStyle(fontWeight = FontWeight.Bold)
            else SpanStyle(fontStyle = FontStyle.Italic)
        Strike -> SpanStyle(textDecoration = TextDecoration.LineThrough)
        Superscript -> SpanStyle(fontSize = 0.75.em, baselineShift = BaselineShift.Superscript)
        Subscript -> SpanStyle(fontSize = 0.75.em, baselineShift = BaselineShift.Subscript)
    }
}

internal class InlineDelimiter(
    val kind: InlineDelimiterKind,
    val start: Int,
    val end: Int,
    val canOpen: Boolean,
    val canClose: Boolean,
) {
    val opens = mutableListOf<SpanStyle>()
    var opened = 0
    var closed = 0
    var closes = 0
    var previous: InlineDelimiter? = null
    val remaining: Int get() = end - start - opened - closed
}

internal fun isMarkdownEscape(character: Char?): Boolean = character != null &&
    character in "!\"#\$%&'()*+,-./:;<=>?@[\\]^_`{|}~"

private val scriptTag = Regex("<(/?)(sup|sub)>", RegexOption.IGNORE_CASE)

/** Pair delimiter runs after skipping code and links. Unmatched markers are emitted as text. */
internal fun resolveInlineDelimiters(
    line: String,
    linkEnd: (Int) -> Int?,
): Map<Int, InlineDelimiter> {
    if (line.none { it == '*' || it == '_' || it == '~' || it == '<' }) return emptyMap()
    val delimiters = mutableMapOf<Int, InlineDelimiter>()
    val active = ArrayList<InlineDelimiter>()
    val latest = arrayOfNulls<InlineDelimiter>(InlineDelimiterKind.entries.size)

    fun removeLast() {
        val last = active.removeAt(active.lastIndex)
        latest[last.kind.ordinal] = last.previous
    }

    var index = 0
    var scriptLineStart = 0
    var scriptLineEnd = 0
    while (index < line.length) {
        val character = line[index]
        when {
            character == '\\' && isMarkdownEscape(line.getOrNull(index + 1)) -> {
                index += 2
                continue
            }
            character == '`' -> {
                val openingEnd = markdownBackticksEnd(line, index)
                val length = openingEnd - index
                val close = markdownCodeSpanEnd(line, openingEnd, length)
                index = if (close >= 0) close + length else openingEnd
                continue
            }
            character == '[' -> {
                index = linkEnd(index) ?: (index + 1)
                continue
            }
        }

        val delimiter = when (character) {
            '*', '_', '~' -> {
                var end = index + 1
                while (line.getOrNull(end) == character) end++
                val previous = line.getOrNull(index - 1)
                val next = line.getOrNull(end)
                val wordInterior = character == '_' && previous?.isLetterOrDigit() == true && next?.isLetterOrDigit() == true
                val kind = when (character) {
                    '*' -> InlineDelimiterKind.Star
                    '_' -> InlineDelimiterKind.Underscore
                    else -> InlineDelimiterKind.Strike
                }
                if (wordInterior || (character == '~' && end - index != 2)) {
                    index = end
                    continue
                }
                InlineDelimiter(kind, index, end, next?.isWhitespace() == false, previous?.isWhitespace() == false)
            }
            '<' -> {
                val tag = scriptTag.matchAt(line, index)
                if (tag == null) {
                    index++
                    continue
                }
                if (index >= scriptLineEnd) {
                    scriptLineStart = line.lastIndexOf('\n', index - 1) + 1
                    scriptLineEnd = line.indexOf('\n', index).takeIf { it >= 0 } ?: line.length
                }
                val kind = if (tag.groupValues[2].equals("sup", ignoreCase = true)) InlineDelimiterKind.Superscript
                    else InlineDelimiterKind.Subscript
                InlineDelimiter(kind, index, tag.range.last + 1, tag.groupValues[1].isEmpty(), tag.groupValues[1].isNotEmpty())
            }
            else -> {
                index++
                continue
            }
        }
        delimiters[index] = delimiter
        index = delimiter.end
        val kind = delimiter.kind.ordinal
        if (delimiter.canClose) {
            while (delimiter.remaining > 0) {
                val opening = latest[kind] ?: break
                if (opening.end == delimiter.start) break
                if (character == '<' && opening.start < scriptLineStart) break
                val emphasis = delimiter.kind == InlineDelimiterKind.Star || delimiter.kind == InlineDelimiterKind.Underscore
                if (emphasis && (opening.canClose || delimiter.canOpen) &&
                    (opening.remaining + delimiter.remaining) % 3 == 0 &&
                    (opening.remaining % 3 != 0 || delimiter.remaining % 3 != 0)
                ) break
                while (active.last() !== opening) removeLast()
                val length = if (emphasis) minOf(2, opening.remaining, delimiter.remaining) else delimiter.remaining
                opening.opens.add(opening.kind.style(length))
                opening.opened += if (emphasis) length else opening.remaining
                delimiter.closed += length
                delimiter.closes++
                if (opening.remaining == 0) removeLast()
            }
        }
        if (delimiter.canOpen && delimiter.remaining > 0) {
            delimiter.previous = latest[kind]
            latest[kind] = delimiter
            active.add(delimiter)
        }
    }
    return delimiters
}
