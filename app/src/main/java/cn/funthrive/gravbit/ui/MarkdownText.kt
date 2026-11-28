package cn.funthrive.gravbit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.PointerEventPass
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun citationBadgeBounds(
    layout: TextLayoutResult,
    citation: AnnotatedString.Range<String>,
    horizontalPadding: Float,
    paint: android.graphics.Paint,
): Rect? {
    if (citation.start >= citation.end || citation.end > layout.layoutInput.text.length) return null
    val line = layout.getLineForOffset(citation.start)
    if (line !in 0 until layout.lineCount || citation.start >= layout.getLineEnd(line, visibleEnd = true)) return null
    val lineTop = layout.getLineTop(line)
    val lineBottom = layout.getLineBottom(line)
    val lineHeight = lineBottom - lineTop
    if (lineHeight <= 0f) return null
    val height = lineHeight * 0.58f
    val centerY = (layout.getLineBaseline(line) - lineHeight * 0.35f)
        .coerceIn(lineTop + height / 2f, lineBottom - height / 2f)
    val first = layout.getBoundingBox(citation.start)
    val last = layout.getBoundingBox(minOf(citation.end, layout.getLineEnd(line)) - 1)
    val centerX = (minOf(first.left, last.left) + maxOf(first.right, last.right)) / 2f
    paint.textSize = height * 0.65f
    val label = layout.layoutInput.text.substring(citation.start, citation.end)
    val width = maxOf(height, paint.measureText(label) + horizontalPadding)
    return Rect(centerX - width / 2f, centerY - height / 2f, centerX + width / 2f, centerY + height / 2f)
}

internal fun citationAt(layout: TextLayoutResult, point: Offset, density: Density): Int? {
    val text = layout.layoutInput.text
    val citations = text.getStringAnnotations("cite", 0, text.length)
    if (citations.isEmpty()) return null
    val padding = with(density) { 6.dp.toPx() }
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    return citations.firstOrNull {
        citationBadgeBounds(layout, it, padding, paint)?.contains(point) == true
    }?.item?.toIntOrNull()
}

@Composable
internal fun CitationNumberBadge(label: String, style: TextStyle, modifier: Modifier = Modifier) {
    val bubbleHeight = (style.fontSize.value * 1.25f * 0.58f).dp
    Box(
        modifier = modifier
            .height(bubbleHeight)
            .widthIn(min = bubbleHeight)
            .background(cn.funthrive.gravbit.ui.theme.gravbitRowBg(), RoundedCornerShape(42))
            .padding(horizontal = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = (bubbleHeight.value * 0.65f).sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/**
 * 最小 Markdown 渲染（零三方依赖，AnnotatedString）。
 * R11：对齐 chat-demo 渲染规则（services/markdown/parse.ts + markdown.css）：
 *  - 正文 `[citation:N]` → 行内数字角标（小号上标浅底；未知来源直接丢弃=demo 同款）；
 *  - 裸 `[N]` 可解析时同样转角标（兼容上游已改写形态），不可解析则原样保留；
 *  - 围栏代码块整块等宽渲染（``` 语言标注行丢弃）；引用块 `>` → 左竖线灰字；
 *    分割线 `---/***/___` → 细线；标题 #~######；无序/有序列表两级内收；链接只留文字。
 * 未配对标记原样保留（宁可见不可丢内容）。
 */
@Composable
fun MarkdownText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    citeLabels: List<String> = emptyList(),
    citeResolver: ((Int) -> String?)? = null,
    onCiteClick: ((Int) -> Unit)? = null,
    maxLines: Int = Int.MAX_VALUE,
    onTextLayout: ((androidx.compose.ui.text.TextLayoutResult) -> Unit)? = null,
    plain: Boolean = false,
    renderedText: AnnotatedString? = null,
    inlineContent: Map<String, androidx.compose.foundation.text.InlineTextContent> = emptyMap(),
) {
    // R9-1/2：系统文本选择弃用（长按菜单+双击选段自实现，SelectionContainer 会双浮层同屏）
    // #137 D1：解析结果按内容缓存；流式时只有变化的最后一块会重解析，滚动/选段重组不再全量扫描。
    val annotated = renderedText ?: remember(text, style, citeLabels, citeResolver, plain) {
        if (plain) AnnotatedString(text)
        else MarkdownRender.toAnnotated(text, style, citeLabels, citeResolver)
    }
    val citations = remember(annotated) { annotated.getStringAnnotations("cite", 0, annotated.length) }
    val hasCites = citations.isNotEmpty()
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    // 引用角标盒高跟随文字行高，绘制和点击使用相同的边界。
    val bubbleBg = cn.funthrive.gravbit.ui.theme.gravbitRowBg()
    val bubbleFg = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
    val citeBg = if (hasCites) Modifier.drawBehind {
        val textLayout = layout ?: return@drawBehind
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color = bubbleFg.toArgb()
        for (citation in citations) {
            val bounds = citationBadgeBounds(textLayout, citation, 6.dp.toPx(), paint) ?: continue
            val label = textLayout.layoutInput.text.substring(citation.start, citation.end)
            val radius = bounds.height * 0.42f
            drawRoundRect(
                color = bubbleBg,
                topLeft = bounds.topLeft,
                size = bounds.size,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
            )
            val metrics = paint.fontMetrics
            val textBaseline = bounds.center.y - (metrics.ascent + metrics.descent) / 2f
            drawContext.canvas.nativeCanvas.drawText(
                label, bounds.center.x - paint.measureText(label) / 2f, textBaseline, paint,
            )
        }
    } else Modifier
    val currentCiteClick = rememberUpdatedState(onCiteClick)
    val tapMod = if (onCiteClick != null && hasCites) {
        // 等待双击窗口后才打开来源，保留会话父层的选择与滚动手势。
        modifier.pointerInput(citations) {
            val slop = viewConfiguration.touchSlop
            val longPressTimeout = viewConfiguration.longPressTimeoutMillis
            val doubleTapTimeout = viewConfiguration.doubleTapTimeoutMillis
            fun hit(point: Offset): Int? = layout?.let { citationAt(it, point, this) }
            coroutineScope {
                var pendingTap: Job? = null
                awaitPointerEventScope {
                    var down: PointerInputChange? = null
                    var downCitation: Int? = null
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.singleOrNull()
                        if (event.changes.any { it.changedToDown() }) {
                            val secondTap = pendingTap?.isActive == true
                            pendingTap?.cancel()
                            down = change?.takeUnless { secondTap }
                            downCitation = down?.position?.let(::hit)
                        }
                        val start = down ?: continue
                        if (change == null || change.id != start.id ||
                            (change.position - start.position).getDistance() > slop
                        ) {
                            down = null
                            continue
                        }
                        if (!change.changedToUp()) continue
                        down = null
                        val index = downCitation ?: continue
                        if (change.uptimeMillis - start.uptimeMillis >= longPressTimeout ||
                            hit(change.position) != index
                        ) continue
                        pendingTap = launch {
                            delay(doubleTapTimeout)
                            currentCiteClick.value?.invoke(index)
                        }
                    }
                }
            }
        }
    } else modifier
    Text(
        annotated,
        style = style,
        modifier = tapMod.then(citeBg),
        inlineContent = inlineContent,
        maxLines = maxLines,
        overflow = androidx.compose.ui.text.style.TextOverflow.Clip,
        onTextLayout = {
            if (hasCites) layout = it
            onTextLayout?.invoke(it)
        },
    )
}

internal fun markdownBackticksEnd(source: String, start: Int): Int {
    var end = start
    while (end < source.length && source[end] == '`') end++
    return end
}

internal fun markdownCodeSpanEnd(source: String, openingEnd: Int, delimiterLength: Int): Int {
    var index = openingEnd
    while (index < source.length && source[index] != '\n' && source[index] != '\r') {
        if (source[index] != '`') {
            index++
            continue
        }
        val runEnd = markdownBackticksEnd(source, index)
        if (runEnd - index == delimiterLength) return index
        index = runEnd
    }
    return -1
}

object MarkdownRender {

    private val HEAD = Regex("^(#{1,6})\\s+(.*)$")
    private val UL = Regex("^(\\s*)([-*+])\\s+(.*)$")
    private val OL = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)$")
    private val HR = Regex("^\\s*(-{3,}|\\*{3,}|_{3,})\\s*$")
    private val CITE = Regex("\\[(citation:)?(\\d{1,4})]")
    private val LINK = Regex("\\[([^\\]]+)]\\(([^)]*)\\)")

    fun toAnnotated(
        src: String,
        base: TextStyle,
        citeLabels: List<String> = emptyList(),
        citeResolver: ((Int) -> String?)? = null,
        preserveBlankLines: Boolean = false,
    ): AnnotatedString = buildAnnotatedString {
        val lines = src.replace("\r\n", "\n").split('\n')
        var i = 0
        var first = true
        fun nl() {
            if (!first) append('\n')
            first = false
        }
        while (i < lines.size) {
            val raw = lines[i]
            // ResponseBody 已按块处理空行。思考保留空行作为选段边界。
            if (raw.isBlank()) {
                if (preserveBlankLines) {
                    nl()
                    append(raw)
                }
                i++
                continue
            }
            val fence = codeFenceAtLine(raw)
            if (fence != null) {
                i++
                val codeStart = i
                while (i < lines.size && !fence.closes(lines[i])) i++
                val code = lines.subList(codeStart, i).joinToString("\n")
                if (i < lines.size) i++
                nl()
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = base.fontSize * 0.92f,
                        background = base.color.copy(alpha = 0.10f),
                    ),
                ) { append(code) }
                continue
            }
            if (HR.matches(raw)) {
                nl()
                withStyle(SpanStyle(color = base.color.copy(alpha = 0.28f))) { append("────────────") }
                i++
                continue
            }
            if (raw.trimStart().startsWith(">")) {
                val buf = StringBuilder()
                while (i < lines.size && lines[i].trimStart().startsWith(">")) {
                    val t = lines[i].trimStart().removePrefix(">").removePrefix(" ")
                    if (buf.isNotEmpty()) buf.append('\n')
                    buf.append(t)
                    i++
                }
                nl()
                withStyle(SpanStyle(color = base.color.copy(alpha = 0.35f))) { append("│ ") }
                withStyle(SpanStyle(color = base.color.copy(alpha = 0.75f))) {
                    inlineSpans(buf.toString().replace("\n", "\n│ "), base, citeResolver)
                }
                continue
            }
            nl()
            val heading = HEAD.find(raw)
            if (heading != null) {
                val level = heading.value.substringBefore(' ').length
                val scale = when (level) {
                    1 -> 1.32f
                    2 -> 1.26f
                    3 -> 1.12f
                    4 -> 1.04f
                    else -> 1.0f
                }
                withStyle(base.toSpanStyle().copy(fontWeight = FontWeight.Bold, fontSize = base.fontSize * scale)) {
                    inlineSpans(heading.groupValues[2], base, citeResolver)
                }
                i++
                continue
            }
            val ul = UL.find(raw)
            if (ul != null) {
                val depth = ul.groupValues[1].length / 2
                val indent = (14 * depth).sp
                // DeepSeek 口径：项目符号在正文左侧空白，续行与正文起点对齐（悬挂缩进）
                withStyle(
                    SpanStyle(
                        color = base.color.copy(alpha = 0.42f),
                        fontSize = base.fontSize * 0.86f,
                    ),
                ) { append("•") }
                append("   ")
                inlineSpans(ul.groupValues[3], base, citeResolver)
                i++
                continue
            }
            val ol = OL.find(raw)
            if (ol != null) {
                val depth = ol.groupValues[1].length / 2
                val indent = (14 * depth).sp
                withStyle(
                    SpanStyle(
                        color = base.color.copy(alpha = 0.55f),
                        fontSize = base.fontSize * 0.94f,
                    ),
                ) { append(ol.groupValues[2] + ".") }
                append("  ")
                inlineSpans(ol.groupValues[3], base, citeResolver)
                i++
                continue
            }
            inlineSpans(raw, base, citeResolver)
            i++
        }
        // 段末引用小数字（citations_delta 落点；正文无 [citation:N] 标记时的兜底形态）
        if (citeLabels.isNotEmpty()) {
            append(" ")
            for (l in citeLabels) {
                val st = length
                withStyle(citeStyle(base)) { append(l) }
                val idx = l.trim().toIntOrNull()
                if (idx != null) addStringAnnotation("cite", idx.toString(), st, length)
                append(" ")
            }
        }
    }

    private fun citeStyle(base: TextStyle): SpanStyle = SpanStyle(
        fontSize = base.fontSize * 0.62f,
        fontWeight = FontWeight.Medium,
        color = Color.Transparent,
    )

    /** 行内：引用角标 / 链接文字 / **b** / `code`；未配对原样输出 */
    private fun androidx.compose.ui.text.AnnotatedString.Builder.inlineSpans(
        line: String,
        base: TextStyle,
        citeResolver: ((Int) -> String?)?,
    ) {
        var i = 0
        val n = line.length
        while (i < n) {
            val c = line[i]
            if (c == '[') {
                val lm = LINK.find(line, i)
                if (lm != null && lm.range.first == i) {
                    // demo disableLink 同口径：链接只保留文字；先于 citation 识别，避免裸链接不解析。
                    inlineSpans(lm.groupValues[1], base, citeResolver)
                    i = lm.range.last + 1
                    continue
                }
                if (citeResolver != null) {
                    val m = CITE.find(line, i)
                    if (m != null && m.range.first == i) {
                        val explicit = m.groupValues[1].isNotEmpty()
                        val idx = m.groupValues[2].toIntOrNull() ?: 0
                        val label = citeResolver(idx)
                        if (label != null) {
                            val st = length
                            withStyle(citeStyle(base)) { append(label) }
                            addStringAnnotation("cite", idx.toString(), st, length)
                        } else if (!explicit) {
                            // 裸 [N] 不可解析=普通文本（避免误杀 [2026]/[0] 等）
                            append(m.value)
                        }
                        i = m.range.last + 1
                        continue
                    }
                }
            }
            if (c == '~' && i + 1 < n && line[i + 1] == '~') {
                val close = line.indexOf("~~", i + 2)
                if (close > i + 2) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        append(line.substring(i + 2, close))
                    }
                    i = close + 2
                    continue
                }
            }
            if (c == '*' && (i + 1 >= n || line[i + 1] != '*')) {
                val close = line.indexOf('*', i + 1)
                if (close > i + 1) {
                    withStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) {
                        append(line.substring(i + 1, close))
                    }
                    i = close + 1
                    continue
                }
            }
            if (c == '*' && i + 1 < n && line[i + 1] == '*') {
                val close = line.indexOf("**", i + 2)
                if (close > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(line.substring(i + 2, close)) }
                    i = close + 2
                    continue
                }
            }
            if (c == '\\' && line.getOrNull(i + 1) == '`') {
                append('`')
                i += 2
                continue
            }
            if (c == '`') {
                val openingEnd = markdownBackticksEnd(line, i)
                val delimiterLength = openingEnd - i
                val close = markdownCodeSpanEnd(line, openingEnd, delimiterLength)
                if (close >= 0) {
                    val content = line.substring(openingEnd, close)
                    val code = if (content.startsWith(' ') && content.endsWith(' ') && content.any { it != ' ' }) {
                        content.substring(1, content.length - 1)
                    } else content
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = base.color.copy(alpha = 0.08f),
                        ),
                    ) { append(code) }
                    i = close + delimiterLength
                } else {
                    append(line.substring(i, openingEnd))
                    i = openingEnd
                }
                continue
            }
            append(c)
            i++
        }
    }
}
