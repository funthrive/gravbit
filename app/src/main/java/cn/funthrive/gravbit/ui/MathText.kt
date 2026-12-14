package cn.funthrive.gravbit.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import kotlinx.coroutines.delay

/**
 * R49（#066）：四种定界符的公式切分与显示。
 * `$…$` / `\(…\)` 行内，`$$…$$` / `\[…\]` 块级。原文用于选择和导出。
 */
object MathText {
    private val tagLine = Regex("""\\tag\*?\{[^{}\n]*\}|\\nonumber|\\notag""")
    private val pendingDollarMath = Regex("""\\[A-Za-z]+|[=^_+{}]|^[A-Za-z]$""")
    private val priceProseStart = Regex(
        """^[0-9][0-9,.]*(?:[ \t]*/[ \t]*[\p{IsHan}A-Za-z]+)?[ \t]*[，。；：、！？（][ \t*]*\p{IsHan}""",
    )
    private val currencyPrefixAtEnd = Regex("""\b(?:US|HK|CA|AU|NZ|SG|NT|USD|CAD|AUD|HKD|NZD|SGD|TWD)$""")

    sealed class Seg {
        data class T(val s: String) : Seg()
        data class I(val tex: String, val raw: String, val complete: Boolean = true) : Seg()
        data class B(val tex: String, val raw: String) : Seg()
        data class P(val raw: String) : Seg() {
            val display: Boolean get() = raw.startsWith("$$") || raw.startsWith("\\[") || '\n' in raw
            val tex: String get() = raw.drop(if (raw.startsWith("$$") || raw.startsWith('\\')) 2 else 1)
        }
    }

    fun hasMath(src: String): Boolean = parse(src).any { it is Seg.I || it is Seg.B || it is Seg.P }

    // web #193 对齐：紧跟块公式的独立 `\tag{N}`/`\tag*{N}`/`\nonumber`/`\notag` 行并入该公式
    //（\tag 仅 display 合法，单独成行会原文泄漏/inline 渲染失败）。返回该行结束后的绝对下标，非 tag 行返回 -1。
    private fun tagLineEnd(src: String, lineStart: Int): Int {
        if (lineStart >= src.length || src[lineStart] != '\n') return -1
        var k = lineStart + 1
        while (k < src.length && (src[k] == ' ' || src[k] == '\t')) k++
        val m = tagLine.matchAt(src, k) ?: return -1
        var e = m.range.last + 1
        while (e < src.length && (src[e] == ' ' || src[e] == '\t')) e++
        if (e < src.length && src[e] != '\n') return -1
        return if (e < src.length) e + 1 else e
    }

    fun parse(src: String): List<Seg> {
        if (src.isEmpty()) return emptyList()
        if ('$' !in src && '\\' !in src) return listOf(Seg.T(src))
        val out = ArrayList<Seg>()
        val buf = StringBuilder()
        fun flush() {
            if (buf.isNotEmpty()) {
                out.add(Seg.T(buf.toString()))
                buf.clear()
            }
        }
        var i = 0
        while (i < src.length) {
            val c = src[i]
            // 与 web demo 一致：代码块/行内代码内不解析公式
            val atLineStart = i == 0 || src[i - 1] == '\n'
            if (atLineStart && (c == ' ' || c == '\t' || c == '`' || c == '~')) {
                var lineEnd = src.indexOf('\n', i).takeIf { it >= 0 } ?: src.length
                val fence = codeFenceAtLine(src.substring(i, lineEnd))
                if (fence != null) {
                    while (lineEnd < src.length) {
                        val lineStart = lineEnd + 1
                        lineEnd = src.indexOf('\n', lineStart).takeIf { it >= 0 } ?: src.length
                        if (fence.closes(src.substring(lineStart, lineEnd))) break
                    }
                    buf.append(src, i, lineEnd)
                    i = lineEnd
                    continue
                }
            }
            if (c == '`') {
                val openingEnd = markdownBackticksEnd(src, i)
                val delimiterLength = openingEnd - i
                val close = markdownCodeSpanEnd(src, openingEnd, delimiterLength)
                val next = if (close >= 0) close + delimiterLength else openingEnd
                buf.append(src, i, next)
                i = next
                continue
            }
            if (c == '\\' && i + 1 < src.length) {
                when (src[i + 1]) {
                    '[' -> {
                        val end = src.indexOf("\\]", i + 2)
                        if (end < 0) {
                            flush()
                            out.add(Seg.P(src.substring(i)))
                            return out
                        }
                        flush()
                        val after = end + 2
                        val tagEnd = tagLineEnd(src, after)
                        if (tagEnd > 0) {
                            val raw = src.substring(i, tagEnd).trimEnd()
                            val tagLine = src.substring(after + 1, tagEnd).trim()
                            out.add(Seg.B(src.substring(i + 2, end) + "\n" + tagLine, raw))
                            i = tagEnd
                        } else {
                            out.add(Seg.B(src.substring(i + 2, end), src.substring(i, after)))
                            i = after
                        }
                        continue
                    }
                    '(' -> {
                        val end = src.indexOf("\\)", i + 2)
                        if (end < 0) {
                            flush()
                            out.add(Seg.P(src.substring(i)))
                            return out
                        }
                        flush()
                        val body = src.substring(i + 2, end)
                        if (body.contains('\n')) {
                            out.add(Seg.B(body, src.substring(i, end + 2)))
                        } else {
                            out.add(Seg.I(body, src.substring(i, end + 2)))
                        }
                        i = end + 2
                        continue
                    }
                    '$', '`', '\\' -> {
                        buf.append(src, i, i + 2); i += 2; continue
                    }
                }
            }
            if (c == '$' && i + 1 < src.length && src[i + 1] == '$') {
                val end = src.indexOf("$$", i + 2)
                if (end < 0) {
                    flush()
                    out.add(Seg.P(src.substring(i)))
                    return out
                }
                flush()
                val after = end + 2
                val tagEnd = tagLineEnd(src, after)
                if (tagEnd > 0) {
                    val raw = src.substring(i, tagEnd).trimEnd()
                    val tagLine = src.substring(after + 1, tagEnd).trim()
                    out.add(Seg.B(src.substring(i + 2, end) + "\n" + tagLine, raw))
                    i = tagEnd
                } else {
                    out.add(Seg.B(src.substring(i + 2, end), src.substring(i, after)))
                    i = after
                }
                continue
            }
            if (c == '$' && src.getOrNull(i + 1)?.isWhitespace() == false) {
                var j = i + 1
                var end = -1
                while (j < src.length && src[j] != '\n') {
                    if (src[j] == '\\') {
                        j += if (src.getOrNull(j + 1) == '\n') 1 else 2
                        continue
                    }
                    if (src[j] == '$') {
                        if (!src[j - 1].isWhitespace() && src.getOrNull(j + 1)?.isDigit() != true &&
                            src.getOrNull(j + 1) != '$'
                        ) end = j
                        break
                    }
                    j++
                }
                if (end > i + 1 || j >= src.length) {
                    val tex = src.substring(i + 1, if (end >= 0) end else src.length)
                    // A price at the head of prose must not swallow that prose or the next formula opener.
                    val currencyProse = tex.isNotEmpty() && tex[0] in '0'..'9' &&
                        (priceProseStart.containsMatchIn(tex) || (end >= 0 && currencyPrefixAtEnd.containsMatchIn(tex)))
                    if (!currencyProse && end >= 0) {
                        flush()
                        out.add(Seg.I(tex, src.substring(i, end + 1)))
                        i = end + 1
                        continue
                    }
                    if (!currencyProse && end < 0 && pendingDollarMath.containsMatchIn(tex)) {
                        flush()
                        out.add(Seg.P(src.substring(i)))
                        return out
                    }
                }
            }
            buf.append(c)
            i++
        }
        flush()
        return out
    }
    fun texToUnicode(tex: String): String = formulaPreview(tex)
}

internal sealed interface MathRow {
    val text: String

    data class Line(
        val annotated: AnnotatedString,
        val formulas: List<InlineFormula>,
        override val text: String,
    ) : MathRow {
        fun slice(start: Int, end: Int): Line {
            val offset = textOffset(start)
            return Line(
                annotated.subSequence(start, end),
                formulas.filter { it.marker.first >= start && it.marker.last < end }.map {
                    it.copy(marker = (it.marker.first - start)..(it.marker.last - start), offset = it.offset - offset)
                },
                text.substring(offset, textOffset(end)),
            )
        }

        fun textOffset(annotatedOffset: Int): Int {
            var shift = 0
            for (placement in formulas) {
                if (annotatedOffset <= placement.marker.first) break
                if (annotatedOffset <= placement.marker.last) return placement.offset
                shift += placement.formula.raw.length - (placement.marker.last - placement.marker.first + 1)
            }
            return annotatedOffset + shift
        }
    }

    data class Block(val formula: MathText.Seg.B) : MathRow {
        override val text: String get() = formula.raw
        val request = MathRender.Formula(formula.tex.trim(), display = true)
    }

    data class Pending(val formula: MathText.Seg.P) : MathRow {
        override val text: String get() = formula.raw
    }
}

internal fun List<MathRow>.formulaRequests(): List<MathRender.Formula> = flatMap { row ->
    when (row) {
        is MathRow.Line -> row.formulas.filter { it.formula.complete }.map { it.request }
        is MathRow.Block -> listOf(row.request)
        is MathRow.Pending -> emptyList()
    }
}.distinct()

internal data class InlineFormula(
    val formula: MathText.Seg.I,
    val marker: IntRange,
    val offset: Int,
) {
    val displayedRange: IntRange get() = offset until offset + formula.raw.length
    val request = MathRender.Formula(formula.tex.trim(), display = false)
}

internal fun mathRows(
    segments: List<MathText.Seg>,
    style: TextStyle,
    citeResolver: ((Int) -> String?)?,
    citeLabels: List<String> = emptyList(),
): List<MathRow> {
    // Parse formatting around a formula with Markdown, then substitute its
    // original LaTeX as the accessible and copyable text of the inline image.
    val literalText = segments.filterIsInstance<MathText.Seg.T>().joinToString("") { it.s }
    var marker = "\uFFFC"
    while (marker in literalText) marker += "\uFFFC"
    val formulaMarker = Regex(Regex.escape(marker) + "(\\d+)" + Regex.escape(marker))
    val rows = mutableListOf<MathRow>()
    val line = StringBuilder()
    val formulas = mutableListOf<MathText.Seg.I>()
    fun flushLine(labels: List<String> = emptyList()) {
        val annotated = MarkdownRender.toAnnotated(line.toString(), style, labels, citeResolver, preserveBlankLines = true)
        val displayed = StringBuilder()
        var previousEnd = 0
        val projected = if (formulas.isEmpty()) emptyList() else {
            formulaMarker.findAll(annotated.text).map { match ->
                val formula = formulas[match.groupValues[1].toInt()]
                displayed.append(annotated.text, previousEnd, match.range.first)
                previousEnd = match.range.last + 1
                InlineFormula(formula, match.range, displayed.length).also {
                    displayed.append(formula.raw)
                }
            }.toList()
        }
        displayed.append(annotated.text, previousEnd, annotated.length)
        rows.add(MathRow.Line(annotated, projected, displayed.toString()))
        line.clear()
        formulas.clear()
    }
    var afterBlock = false
    fun appendInline(formula: MathText.Seg.I) {
        line.append(marker).append(formulas.size).append(marker)
        formulas.add(formula)
        afterBlock = false
    }
    for (segment in segments) {
        when (segment) {
            is MathText.Seg.T -> {
                val parts = segment.s.replace("\r\n", "\n").split('\n')
                for ((index, part) in parts.withIndex()) {
                    if (part.isNotEmpty()) {
                        line.append(part)
                        afterBlock = false
                    }
                    if (index < parts.lastIndex) {
                        if (!afterBlock) line.append('\n')
                        afterBlock = false
                    }
                }
            }
            is MathText.Seg.I -> appendInline(segment)
            is MathText.Seg.B -> {
                if (line.isNotEmpty()) {
                    if (line.last() == '\n') line.setLength(line.length - 1)
                    flushLine()
                }
                rows.add(MathRow.Block(segment))
                afterBlock = true
            }
            is MathText.Seg.P -> if (segment.display) {
                if (line.isNotEmpty()) {
                    if (line.last() == '\n') line.setLength(line.length - 1)
                    flushLine()
                }
                rows.add(MathRow.Pending(segment))
                afterBlock = true
            } else {
                appendInline(MathText.Seg.I(segment.tex, segment.raw, complete = false))
            }
        }
    }
    if (line.isNotEmpty() || citeLabels.isNotEmpty()) flushLine(citeLabels)
    return rows
}

@Composable
internal fun MathRichText(
    rows: List<MathRow>,
    style: TextStyle,
    modifier: Modifier = Modifier,
    streaming: Boolean = false,
    selectionBinding: TextSelectionBinding? = null,
    onCiteClick: ((Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val formulas = remember(rows) { rows.formulaRequests() }
    val rendered = remember(context) { mutableStateMapOf<MathRender.Formula, MathRender.Rendered?>() }
    LaunchedEffect(context, formulas) {
        rendered.keys.retainAll(formulas.toSet())
        MathRender.renderEach(context, formulas.filterNot(rendered::containsKey)) { formula, image ->
            rendered[formula] = image
        }
    }
    BoxWithConstraints(modifier) {
        val maxWidthSp = with(LocalDensity.current) { maxWidth.toSp().value }
        Column {
            var offset = 0
            for (row in rows) {
                val binding = selectionBinding?.shifted(offset)
                when (row) {
                    is MathRow.Line -> MathLineWithOverflow(row, style, rendered, maxWidthSp, streaming, binding, onCiteClick)
                    is MathRow.Block -> BlockMath(
                        row.text,
                        style,
                        rendered[row.request] ?: MathRender.cached(row.request),
                        previewTex = row.formula.tex.takeUnless { row.request in rendered },
                        binding = binding,
                    )
                    is MathRow.Pending -> PendingMath(row.formula, streaming, style, binding)
                }
                offset += row.text.length + 1
            }
        }
    }
}

private fun TextStyle.fontSizeSp(): Float = fontSize.value.takeIf { it.isFinite() && it > 0f } ?: 16f

private fun MathRow.Line.formulaSpans(placement: InlineFormula) = annotated.spanStyles.filter {
    it.start <= placement.marker.first && it.end > placement.marker.last
}

private fun MathRow.Line.formulaStyle(placement: InlineFormula, style: TextStyle): TextStyle =
    formulaSpans(placement).fold(style) { value, range ->
        val span = range.item
        value.merge(if (span.fontSize.isEm) span.copy(fontSize = (value.fontSizeSp() * span.fontSize.value).sp) else span)
    }

@Composable
private fun MathLineWithOverflow(
    row: MathRow.Line,
    style: TextStyle,
    rendered: Map<MathRender.Formula, MathRender.Rendered?>,
    maxWidthSp: Float,
    streaming: Boolean,
    binding: TextSelectionBinding?,
    onCiteClick: ((Int) -> Unit)?,
) {
    var start = 0
    for (placement in row.formulas) {
        if (!placement.formula.complete) continue
        val image = rendered[placement.request] ?: MathRender.cached(placement.request) ?: continue
        val formulaStyle = row.formulaStyle(placement, style)
        if (image.naturalSizeFor(formulaStyle.fontSizeSp()).width <= maxWidthSp) continue
        if (start < placement.marker.first) {
            val before = row.slice(start, placement.marker.first)
            MathLine(before, style, rendered, maxWidthSp, streaming, binding?.shifted(row.textOffset(start)), onCiteClick)
        }
        BlockMath(placement.formula.raw, formulaStyle, image, null, binding?.shifted(placement.offset))
        start = placement.marker.last + 1
    }
    if (start == 0) {
        MathLine(row, style, rendered, maxWidthSp, streaming, binding, onCiteClick)
    } else if (start < row.annotated.length) {
        val after = row.slice(start, row.annotated.length)
        MathLine(after, style, rendered, maxWidthSp, streaming, binding?.shifted(row.textOffset(start)), onCiteClick)
    }
}

@Composable
private fun MathLine(
    row: MathRow.Line,
    style: TextStyle,
    rendered: Map<MathRender.Formula, MathRender.Rendered?>,
    maxWidthSp: Float,
    streaming: Boolean,
    binding: TextSelectionBinding?,
    onCiteClick: ((Int) -> Unit)?,
) {
    if (row.text.isEmpty()) {
        Spacer(Modifier.height(14.dp))
        return
    }
    val ranges = remember(row) { row.formulas.map { it.displayedRange } }
    val selection = rememberTextSelection(binding, atomicRanges = ranges)
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val previewWidth = if (maxWidthSp.isFinite()) with(density) { maxWidthSp.sp.roundToPx().coerceAtLeast(1) }
        else Constraints.Infinity
    val inlineContent = HashMap<String, InlineTextContent>()
    val annotated = if (row.formulas.isEmpty()) row.annotated else buildAnnotatedString {
        var previousEnd = 0
        for ((index, placement) in row.formulas.withIndex()) {
            append(row.annotated.subSequence(previousEnd, placement.marker.first))
            val from = length
            val formula = placement.formula
            val image = if (formula.complete) rendered[placement.request] ?: MathRender.cached(placement.request)
                else provisionalMathImage(formula.tex, display = false, streaming)
            val styles = row.formulaSpans(placement)
            val formulaStyle = row.formulaStyle(placement, style)
            val id = "math_$index"
            val pending = if (formula.complete) placement.request !in rendered else streaming
            if (image == null && pending) {
                val preview = remember(formula) { formulaPreview(formula.tex).ifBlank { formula.raw } }
                val size = remember(measurer, preview, formulaStyle, previewWidth) {
                    measurer.measure(
                        AnnotatedString(preview), formulaStyle, constraints = Constraints(maxWidth = previewWidth),
                    ).size
                }
                inlineContent[id] = InlineTextContent(
                    Placeholder(
                        width = with(density) { size.width.coerceAtLeast(1).toSp() }.value.coerceAtMost(maxWidthSp).sp,
                        height = with(density) { size.height.coerceAtLeast(1).toSp() },
                        placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                    ),
                ) {
                    Text(preview, style = formulaStyle)
                }
                appendInlineContent(id, formula.raw)
            } else if (image != null) {
                val natural = image.naturalSizeFor(formulaStyle.fontSizeSp())
                val scale = minOf(1f, maxWidthSp / natural.width)
                val size = MathRender.Size(natural.width * scale, natural.height * scale)
                inlineContent[id] = InlineTextContent(
                    Placeholder(size.width.sp, size.height.sp, PlaceholderVerticalAlign.AboveBaseline),
                ) {
                    Image(
                        bitmap = image.bitmap.asImageBitmap(),
                        contentDescription = formula.raw,
                        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                appendInlineContent(id, formula.raw)
            } else {
                append(formula.raw)
            }
            for (range in styles) addStyle(range.item, from, length)
            previousEnd = placement.marker.last + 1
        }
        append(row.annotated.subSequence(previousEnd, row.annotated.length))
    }
    MarkdownText(
        row.text,
        style,
        modifier = Modifier.fillMaxWidth().then(selection.modifier),
        onCiteClick = if (binding == null) onCiteClick else null,
        onTextLayout = selection.onTextLayout,
        renderedText = annotated,
        inlineContent = inlineContent,
    )
}

@Composable
private fun BlockMath(
    raw: String,
    style: TextStyle,
    rendered: MathRender.Rendered?,
    previewTex: String?,
    binding: TextSelectionBinding?,
) {
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            rendered != null -> {
                val natural = rendered.naturalSizeFor(style.fontSizeSp())
                val rawWidth = with(density) { natural.width.sp.toDp() }
                val rawHeight = with(density) { natural.height.sp.toDp() }
                val maxDimension = with(density) { 8_192.toDp() }
                val scale = minOf(1f, maxDimension / maxOf(rawWidth, rawHeight))
                val width = rawWidth * scale
                val height = rawHeight * scale
                val scroll = if (width > maxWidth) {
                    val state = rememberScrollState()
                    Modifier.fillMaxWidth().hScrollClaim(state).horizontalScroll(state)
                } else Modifier
                Box(scroll) {
                    Image(
                        bitmap = rendered.bitmap.asImageBitmap(),
                        contentDescription = raw,
                        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(width, height).selectionAtom(binding, raw),
                    )
                }
            }
            previewTex == null -> MathRawText(raw, style, binding, Modifier.fillMaxWidth())
            else -> {
                val preview = remember(previewTex, raw) { formulaPreview(previewTex).ifBlank { raw } }
                Text(
                    preview, style = style, color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.selectionAtom(binding, raw),
                )
            }
        }
    }
}

@Composable
private fun PendingMath(formula: MathText.Seg.P, streaming: Boolean, style: TextStyle, binding: TextSelectionBinding?) {
    val image = provisionalMathImage(formula.tex, display = true, streaming)
    BlockMath(formula.raw, style, image, previewTex = formula.tex.takeIf { streaming }, binding = binding)
}

@Composable
private fun provisionalMathImage(tex: String, display: Boolean, streaming: Boolean): MathRender.Rendered? {
    if (!streaming) return null
    val context = LocalContext.current
    val image = remember(tex, display, context) { mutableStateOf<MathRender.Rendered?>(null) }
    LaunchedEffect(image) {
        // Keep the live text stable during a burst and only lay out a partial formula during a pause.
        delay(260)
        val request = provisionalFormula(tex, display) ?: return@LaunchedEffect
        image.value = MathRender.renderPreview(context, request)
    }
    return image.value
}

@Composable
private fun MathRawText(raw: String, style: TextStyle, binding: TextSelectionBinding?, modifier: Modifier) {
    val text = remember(raw) { AnnotatedString(raw) }
    val selection = rememberTextSelection(binding)
    Text(
        text,
        style = style,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.then(selection.modifier),
        onTextLayout = selection.onTextLayout,
    )
}
