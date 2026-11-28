package cn.funthrive.gravbit.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image

/**
 * R49（#066）：四种定界符的公式切分与显示。
 * `$…$` / `\(…\)` 行内；`$$…$$` / `\[…\]` 块级；未闭合→占位；失败→原文回退。
 */
object MathText {

    sealed class Seg {
        data class T(val s: String) : Seg()
        data class I(val tex: String, val raw: String) : Seg()
        data class B(val tex: String, val raw: String) : Seg()
        data class P(val raw: String) : Seg()
    }

    fun hasMath(src: String): Boolean = parse(src).any { it is Seg.I || it is Seg.B || it is Seg.P }

    // web #193 对齐：紧跟块公式的独立 `\tag{N}`/`\tag*{N}`/`\nonumber`/`\notag` 行并入该公式
    //（\tag 仅 display 合法，单独成行会原文泄漏/inline 渲染失败）。返回该行结束后的绝对下标，非 tag 行返回 -1。
    private fun tagLineEnd(src: String, lineStart: Int): Int {
        if (lineStart >= src.length || src[lineStart] != '\n') return -1
        var k = lineStart + 1
        while (k < src.length && (src[k] == ' ' || src[k] == '\t')) k++
        val m = Regex("""\\tag\*?\{[^{}\n]*\}|\\nonumber|\\notag""").find(src, k) ?: return -1
        if (m.range.first != k) return -1
        var e = m.range.last + 1
        while (e < src.length && (src[e] == ' ' || src[e] == '\t')) e++
        if (e < src.length && src[e] != '\n') return -1
        return if (e < src.length) e + 1 else e
    }

    fun parse(src: String): List<Seg> {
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
                    '$' -> {
                        buf.append('$'); i += 2; continue
                    }
                    '`' -> {
                        buf.append(src, i, i + 2); i += 2; continue
                    }
                    '\\' -> {
                        buf.append('\\'); i += 2; continue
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
            if (c == '$') {
                var j = i + 1
                var end = -1
                while (j < src.length) {
                    if (src[j] == '\\') {
                        j += 2
                        continue
                    }
                    if (src[j] == '$') {
                        end = j
                        break
                    }
                    j++
                }
                if (end < 0) {
                    flush()
                    out.add(Seg.P(src.substring(i)))
                    return out
                }
                if (end > i + 1) {
                    flush()
                    out.add(Seg.I(src.substring(i + 1, end), src.substring(i, end + 1)))
                    i = end + 1
                    continue
                }
            }
            buf.append(c)
            i++
        }
        flush()
        return out
    }
    /** 行内公式降级为 Unicode（保持行内换行/标点），块级公式仍走服务端 SVG。 */
    fun texToUnicode(tex: String): String {
        var s = tex
        val frac = Regex("""\\frac\{([^{}]+)\}\{([^{}]+)\}""")
        // #241-B：\frac12 / \frac1{n^2} 单字符参数形态（KaTeX 合法），降级同样要出分数而不是残留命令名
        val fracMix = Regex("""\\frac([0-9a-zA-Z])\{([^{}]+)\}""")
        val fracOne = Regex("""\\frac([0-9a-zA-Z]) ?([0-9a-zA-Z])""")
        fun wrap(x: String) = if (x.isNotEmpty() && x.all { it.isLetterOrDigit() || it.isWhitespace() || it in "^_²³₀₁₂" || it == '\\' }) x else "($x)"
        repeat(4) {
            s = s.replace(frac) { m -> wrap(m.groupValues[1]) + "/" + wrap(m.groupValues[2]) }
            s = s.replace(fracMix) { m -> wrap(m.groupValues[1]) + "/" + wrap(m.groupValues[2]) }
            s = s.replace(fracOne) { m -> m.groupValues[1] + "/" + m.groupValues[2] }
        }
        s = s.replace(Regex("""\\sqrt\{([^{}]+)\}"""), "√($1)")
        val map = linkedMapOf(
            """\lambda""" to "λ", """\theta""" to "θ", """\pi""" to "π", """\varepsilon""" to "ε",
            """\epsilon""" to "ε", """\alpha""" to "α", """\beta""" to "β", """\gamma""" to "γ",
            """\Delta""" to "Δ", """\delta""" to "δ", """\omega""" to "ω", """\phi""" to "φ",
            """\varphi""" to "φ", """\rho""" to "ρ", """\sigma""" to "σ", """\tau""" to "τ",
            """\mu""" to "μ", """\infty""" to "∞", """\partial""" to "∂", """\int""" to "∫",
            """\sum""" to "∑", """\cdot""" to "·", """\times""" to "×", """\pm""" to "±",
            """\le""" to "≤", """\ge""" to "≥", """\neq""" to "≠", """\approx""" to "≈",
            """\tan""" to "tan", """\cot""" to "cot", """\csc""" to "csc",
            """\sin""" to "sin", """\cos""" to "cos", """\log""" to "log", """\ln""" to "ln",
        )
        for ((k, v) in map) s = s.replace(k, v)
        s = s.replace(Regex("""(?<=[A-Za-z0-9])(tan|cot|sin|cos|csc|log|ln)""")) { m -> " " + m.value }
        s = s.replace(Regex("""(tan|cot|sin|cos|csc|log|ln)(?=[^\s])""")) { m -> m.value + " " }
        s = s.replace(Regex("""[ \t]+"""), " ")
        s = s.replace("""\left""", "").replace("""\right""", "")
        s = s.replace("""\,""", " ").replace("""\;""", " ").replace("""\!""", "").replace("""\ """, " ")
        s = s.replace("^2", "²").replace("^3", "³")
        s = s.replace("_0", "₀").replace("_1", "₁").replace("_2", "₂")
        s = s.replace("{", "").replace("}", "")
        s = s.replace("\\", "")
        return s.trim()
    }
}

internal sealed interface MathRow {
    val text: String

    data class Line(
        val annotated: AnnotatedString,
        val formulas: List<InlineFormula>,
        override val text: String,
    ) : MathRow {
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
        val request = MathRender.Formula(formula.tex, display = true)
    }

    data class Pending(override val text: String) : MathRow
}

internal fun List<MathRow>.formulaRequests(): List<MathRender.Formula> = flatMap { row ->
    when (row) {
        is MathRow.Line -> row.formulas.map { it.request }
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
    val request = MathRender.Formula(formula.tex, display = false)
}

internal fun mathRows(
    segments: List<MathText.Seg>,
    style: TextStyle,
    citeResolver: ((Int) -> String?)?,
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
    fun flushLine() {
        val annotated = MarkdownRender.toAnnotated(line.toString(), style, emptyList(), citeResolver)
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
                        if (!afterBlock) flushLine()
                        afterBlock = false
                    }
                }
            }
            is MathText.Seg.I -> {
                line.append(marker).append(formulas.size).append(marker)
                formulas.add(segment)
                afterBlock = false
            }
            is MathText.Seg.B, is MathText.Seg.P -> {
                if (line.isNotEmpty()) flushLine()
                rows.add(if (segment is MathText.Seg.B) MathRow.Block(segment) else MathRow.Pending((segment as MathText.Seg.P).raw))
                afterBlock = true
            }
        }
    }
    if (line.isNotEmpty()) flushLine()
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
    val cached = remember(formulas) {
        formulas.mapNotNull { formula -> MathRender.cached(formula)?.let { formula to it } }.toMap()
    }
    // Keep already laid-out formulas visible while a streaming paragraph grows around them.
    var settled by remember { mutableStateOf<Map<MathRender.Formula, MathRender.Rendered?>>(emptyMap()) }
    LaunchedEffect(context, formulas) { settled = MathRender.render(context, formulas) }
    val rendered = remember(cached, settled) { cached + settled }
    BoxWithConstraints(modifier) {
        val maxWidthSp = with(LocalDensity.current) { maxWidth.toSp().value }
        Column {
            var offset = 0
            for (row in rows) {
                val binding = selectionBinding?.shifted(offset)
                when (row) {
                    is MathRow.Line -> MathLine(row, style, rendered, maxWidthSp, binding, onCiteClick)
                    is MathRow.Block -> BlockMath(
                        row.text, style, rendered[row.request], row.request in rendered, binding,
                    )
                    is MathRow.Pending -> PendingMath(row.text, streaming, style, binding)
                }
                offset += row.text.length + 1
            }
        }
    }
}

@Composable
private fun MathLine(
    row: MathRow.Line,
    style: TextStyle,
    rendered: Map<MathRender.Formula, MathRender.Rendered?>,
    maxWidthSp: Float,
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
    val inlineContent = HashMap<String, InlineTextContent>()
    val annotated = if (row.formulas.isEmpty()) row.annotated else buildAnnotatedString {
        var previousEnd = 0
        for ((index, placement) in row.formulas.withIndex()) {
            append(row.annotated.subSequence(previousEnd, placement.marker.first))
            val from = length
            val formula = placement.formula
            val image = rendered[placement.request]
            val styles = row.annotated.spanStyles.filter {
                it.start <= placement.marker.first && it.end > placement.marker.last
            }
            val formulaStyle = styles.fold(style) { value, range -> value.merge(range.item) }
            val id = "math_$index"
            if (placement.request !in rendered) {
                val preview = MathText.texToUnicode(formula.tex).ifBlank { formula.raw }
                val size = measurer.measure(AnnotatedString(preview), formulaStyle, maxLines = 1).size
                inlineContent[id] = InlineTextContent(
                    Placeholder(
                        width = with(density) { size.width.coerceAtLeast(1).toSp() }.value.coerceAtMost(maxWidthSp).sp,
                        height = with(density) { size.height.coerceAtLeast(1).toSp() },
                        placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                    ),
                ) {
                    Text(preview, style = formulaStyle, maxLines = 1)
                }
                appendInlineContent(id, formula.raw)
            } else if (image != null) {
                val baseSp = formulaStyle.fontSize.value.takeIf { it.isFinite() && it > 0f } ?: 16f
                val size = image.sizeFor(baseSp, display = false, widthLimit = maxWidthSp)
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
    settled: Boolean,
    binding: TextSelectionBinding?,
) {
    val baseSp = style.fontSize.value.takeIf { it.isFinite() && it > 0f } ?: 16f
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            rendered != null -> {
                val size = rendered.sizeFor(baseSp, display = true, widthLimit = with(LocalDensity.current) { maxWidth.toSp().value })
                val width = with(LocalDensity.current) { size.width.sp.toDp() }
                val height = with(LocalDensity.current) { size.height.sp.toDp() }
                Image(
                    bitmap = rendered.bitmap.asImageBitmap(),
                    contentDescription = raw,
                    colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(width, height).selectionAtom(binding, raw),
                )
            }
            settled -> MathRawText(raw, style, binding)
            else -> Box(
                Modifier.size(90.dp, 24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
            )
        }
    }
}

@Composable
private fun PendingMath(raw: String, streaming: Boolean, style: TextStyle, binding: TextSelectionBinding?) {
    if (!streaming) {
        // #192：定界符未闭合且消息已结束=真失败，原文纯文本展示（可选中/复制），不做按钮。
        MathRawText(raw, style, binding)
    } else {
        // 流式中的未闭合公式：等流补全，短暂占位。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "公式生成中…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MathRawText(raw: String, style: TextStyle, binding: TextSelectionBinding?) {
    val text = remember(raw) { AnnotatedString(raw) }
    val selection = rememberTextSelection(binding)
    Text(
        text,
        style = style,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).then(selection.modifier),
        onTextLayout = selection.onTextLayout,
    )
}
