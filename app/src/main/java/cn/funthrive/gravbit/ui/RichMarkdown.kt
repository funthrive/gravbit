package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import java.text.SimpleDateFormat
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material3.Surface
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.content.pm.ActivityInfo
import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape

/** #118：pipe table 数据与渲染。 */
internal enum class MdAlign { Start, Center, End }

internal data class MdTableData(
    val header: List<String>,
    val aligns: List<MdAlign>,
    val rows: List<List<String>>,
)

/** Unescaped pipes delimit cells, except inside a matched code span. */
internal fun splitPipeRow(line: String): List<String>? {
    val source = line.trim()
    if ('|' !in source) return null
    val cells = ArrayList<String>()
    val cell = StringBuilder()
    var codeEnd = -1
    var escaped = false
    var sawDelimiter = false
    var trailingDelimiter = false
    var i = 0
    while (i < source.length) {
        val c = source[i]
        if (i == codeEnd) {
            val end = markdownBackticksEnd(source, i)
            cell.append(source, i, end)
            codeEnd = -1
            escaped = false
            i = end
            continue
        }
        if (c == '\\') {
            escaped = !escaped
            cell.append(c)
            i++
            continue
        }
        if (c == '`' && codeEnd < 0 && !escaped) {
            val end = markdownBackticksEnd(source, i)
            codeEnd = markdownCodeSpanEnd(source, end, end - i)
            cell.append(source, i, end)
            i = end
            continue
        }
        if (c == '|' && escaped) {
            cell.setLength(cell.length - 1)
            cell.append(c)
        } else if (c == '|' && codeEnd < 0) {
            sawDelimiter = true
            trailingDelimiter = i == source.lastIndex
            if (i > 0) cells.add(cell.toString().trim())
            cell.clear()
        } else {
            cell.append(c)
        }
        escaped = false
        i++
    }
    if (!sawDelimiter) return null
    if (!trailingDelimiter || cells.isEmpty()) cells.add(cell.toString().trim())
    return cells
}

private fun parseAlignCell(cell: String): MdAlign? {
    val t = cell.trim()
    if (!Regex("^:?-{3,}:?$").matches(t)) return null
    return when {
        t.startsWith(":") && t.endsWith(":") -> MdAlign.Center
        t.endsWith(":") -> MdAlign.End
        else -> MdAlign.Start
    }
}

/** A valid header and separator start the table. Leave ambiguous or overflowing rows to the caller. */
internal fun parsePipeTable(lines: List<String>, start: Int): Pair<MdTableData, Int>? {
    if (start + 1 >= lines.size) return null
    val header = splitPipeRow(lines[start]) ?: return null
    if (header.isEmpty()) return null
    val sep = splitPipeRow(lines[start + 1]) ?: return null
    if (sep.size != header.size) return null
    val aligns = ArrayList<MdAlign>(sep.size)
    for (cell in sep) aligns.add(parseAlignCell(cell) ?: return null)
    val rows = ArrayList<List<String>>()
    var i = start + 2
    while (i < lines.size) {
        val line = lines[i]
        val cells = splitPipeRow(line) ?: break
        val missing = header.size - cells.size
        if (missing < 0 || (missing > 0 && !line.trimStart().startsWith('|'))) break
        rows.add(if (missing == 0) cells else cells + List(missing) { "" })
        i++
    }
    return MdTableData(header, aligns, rows) to i
}

private fun visualWidth(s: String): Int {
    var w = 0
    for (c in s) w += if (c.code >= 0x2E80) 2 else 1
    return w
}

internal fun tableColumnWidths(table: MdTableData, maxWidth: androidx.compose.ui.unit.Dp): List<androidx.compose.ui.unit.Dp> {
    val cols = table.header.size
    if (cols == 0) return emptyList()
    val sample = ArrayList<List<String>>(table.rows.size + 1)
    sample.add(table.header)
    sample.addAll(table.rows.take(60))
    // 列宽下限看“最长不可断词”，避免 800ms / English 这类单词被裁切；
    // 剩余宽度再按平均内容长度分配，长说明列优先变宽（换行而不是整表横向滚动）。
    val minWeights = IntArray(cols) { 3 }
    val formulaWidthsDp = FloatArray(cols)
    val avgWeights = IntArray(cols)
    for (row in sample) for (i in 0 until cols) {
        val plain = row.getOrElse(i) { "" }.replace("**", "").replace("`", "")
        // #241：数学格按 tex 估宽——KaTeX 渲染宽度显著宽于同长文本，且溢出会被相邻格压字/裁切
        if (cn.funthrive.gravbit.ui.MathText.hasMath(plain)) {
            val texChars = cn.funthrive.gravbit.ui.MathText.parse(plain)
                .filterIsInstance<cn.funthrive.gravbit.ui.MathText.Seg.I>()
                .joinToString("") { it.tex }
                .length + plain.length * 0.3
            val estDp = (texChars * 8.2).toFloat().coerceIn(96f, 320f)
            formulaWidthsDp[i] = maxOf(formulaWidthsDp[i], estDp)
            avgWeights[i] += (estDp * 0.5).toInt().coerceIn(20, 90)
            continue
        }
        val longest = plain.split(Regex("\\s+")).maxOfOrNull { visualWidth(it) } ?: 1
        // 短单元格按整格宽度保底（如 `≤ 800ms` 不应折成两行）；长文本仍按最长词保底。
        val full = visualWidth(plain).coerceIn(1, 12)
        minWeights[i] = maxOf(minWeights[i], longest.coerceIn(1, 28), full)
        avgWeights[i] += visualWidth(plain).coerceIn(3, 40)
    }
    for (i in 0 until cols) avgWeights[i] = (avgWeights[i] / sample.size.coerceAtLeast(1)).coerceAtLeast(3)
    var widths = minWeights.mapIndexed { i, weight ->
        (maxOf(weight * 9f, formulaWidthsDp[i]).dp + 20.dp).coerceIn(72.dp, 320.dp)
    }
    val sum = widths.fold(0.dp) { a, b -> a + b }
    if (sum < maxWidth) {
        val extra = maxWidth.value - sum.value
        val totalAvg = avgWeights.sum().coerceAtLeast(1)
        widths = widths.mapIndexed { i, w ->
            (w.value + extra * (avgWeights[i].toFloat() / totalAvg)).dp.coerceAtMost(320.dp)
        }
    }
    return widths
}

private fun MdAlign.textAlign(): TextAlign = when (this) {
    MdAlign.Start -> TextAlign.Start
    MdAlign.Center -> TextAlign.Center
    MdAlign.End -> TextAlign.End
}

internal data class PreparedTable(
    val rows: List<List<ConversationParagraph>>,
    val text: String,
    val rowOffsets: List<List<Int>>,
)

internal fun prepareTable(
    table: MdTableData,
    style: TextStyle,
    citeResolver: ((Int) -> String?)?,
): PreparedTable {
    val rows = (listOf(table.header) + table.rows).mapIndexed { index, row ->
        val rowStyle = if (index == 0) style.copy(fontWeight = FontWeight.Bold) else style
        row.map { prepareParagraph(it, rowStyle, citeResolver) }
    }
    val text = StringBuilder()
    val rowOffsets = rows.mapIndexed { rowIndex, row ->
        if (rowIndex > 0) text.append('\n')
        row.mapIndexed { cellIndex, paragraph ->
            if (cellIndex > 0) text.append('\t')
            val start = text.length
            text.append(paragraph.text)
            start
        }
    }
    return PreparedTable(rows, text.toString(), rowOffsets)
}

/** #118：结构化表格 + 工具条（复制/下载/放大图标）；>30 行默认收起。 */
@Composable
internal fun RichTable(
    table: MdTableData,
    style: TextStyle,
    citeResolver: ((Int) -> String?)? = null,
    onCiteClick: ((Int) -> Unit)? = null,
    showToolbar: Boolean = true,
    alwaysExpanded: Boolean = false,
    selectionBinding: TextSelectionBinding? = null,
    content: PreparedTable = remember(table, style, citeResolver) { prepareTable(table, style, citeResolver) },
) {
    val strings = interfaceStrings()
    val divider = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
    val headerBg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.045f)
    val stripe = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.022f)
    var expanded by rememberSaveable(table.header) {
        mutableStateOf(false)
    }
    var zoom by rememberSaveable(table.header) {
        mutableStateOf(false)
    }
    val showAll = alwaysExpanded || expanded || table.rows.size <= 30
    val visible = if (showAll) content.rows else content.rows.take(31)
    val rowOffsets = content.rowOffsets.takeIf { selectionBinding != null }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var pendingCsv by remember { mutableStateOf<Pair<String, String>?>(null) }
    val downloadLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        val p = pendingCsv
        pendingCsv = null
        if (uri != null && p != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(("\uFEFF" + p.first).toByteArray(Charsets.UTF_8))
                } ?: error("open failed")
            }.onSuccess { GravitToast.show(strings.text(R.string.advanced_table_saved)) }
                .onFailure { GravitToast.show(strings.text(R.string.advanced_download_failed)) }
        }
    }
    fun copyTable() {
        clipboard.setText(AnnotatedString(table.toTsv()))
        GravitToast.show(strings.text(R.string.advanced_table_copied))
    }
    fun downloadTable() {
        val name = "表格-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(java.util.Date()) + ".csv"
        pendingCsv = table.toCsv() to name
        downloadLauncher.launch(name)
    }
    if (zoom) {
        TableZoomDialog(
            table = table,
            style = style,
            content = content,
            onCopy = { copyTable() },
            onDownload = { downloadTable() },
            onDismiss = { zoom = false },
        )
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxW = maxWidth
        val widths = remember(table, maxW) { tableColumnWidths(table, maxW) }
        val total = widths.fold(0.dp) { a, b -> a + b }
        val rowWidth = if (total > maxW) total else maxW
        val scroll = rememberScrollState()
        val shape = SafeRoundedShape(12.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, divider, shape),
        ) {
            if (showToolbar) {
                TableToolbar(
                    label = strings.text(R.string.advanced_table),
                    onCopy = { copyTable() },
                    onDownload = { downloadTable() },
                    onExpand = { zoom = true },
                )
                Box(Modifier.fillMaxWidth().height(1.dp).background(divider))
            }
            Column(Modifier.hScrollClaim(scroll).horizontalScroll(scroll)) {
                RichTableRow(
                    cells = visible.first(),
                    aligns = table.aligns,
                    widths = widths,
                    rowWidth = rowWidth,
                    style = style.copy(fontWeight = FontWeight.Bold),
                    bg = headerBg,
                    divider = divider,
                    onCiteClick = onCiteClick,
                    selectionBinding = selectionBinding,
                    cellOffsets = rowOffsets?.firstOrNull(),
                )
                for (idx in 1 until visible.size) {
                    Box(Modifier.width(rowWidth).height(1.dp).background(divider))
                    RichTableRow(
                        cells = visible[idx],
                        aligns = table.aligns,
                        widths = widths,
                        rowWidth = rowWidth,
                        style = style,
                        bg = if (idx % 2 == 0) stripe else Color.Transparent,
                        divider = divider,
                        onCiteClick = onCiteClick,
                        selectionBinding = selectionBinding,
                        cellOffsets = rowOffsets?.get(idx),
                    )
                }
                if (!alwaysExpanded && table.rows.size > 30) {
                    Box(Modifier.width(rowWidth).height(1.dp).background(divider))
                    Row(
                        Modifier
                            .width(rowWidth)
                            .clickable { expanded = !expanded }
                            .padding(vertical = 9.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (expanded) strings.text(R.string.export_ui_table_collapse) else strings.text(R.string.advanced_table_expand, table.rows.size),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TableToolbar(
    label: String,
    onCopy: () -> Unit,
    onDownload: () -> Unit,
    onExpand: () -> Unit,
) {
    val strings = interfaceStrings()
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.028f))
            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        TableIconButton(strings.text(R.string.advanced_table_copy), {
            cn.funthrive.gravbit.ui.icons.IconLine.IcCopyLines(
                Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }, onCopy)
        TableIconButton(strings.text(R.string.advanced_table_download), {
            cn.funthrive.gravbit.ui.icons.IconLine.IcDownload(
                Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }, onDownload)
        TableIconButton(strings.text(R.string.advanced_table_zoom), {
            cn.funthrive.gravbit.ui.icons.IconLine.IcExpand(
                Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }, onExpand)
    }
}

@Composable
private fun TableIconButton(
    desc: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(32.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .clickable { onClick() }
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) { icon() }
}

@Composable
private fun TableZoomDialog(
    table: MdTableData,
    style: TextStyle,
    content: PreparedTable,
    onCopy: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = interfaceStrings()
    val context = LocalContext.current
    val activity = context as? Activity
    var landscape by remember { mutableStateOf(true) }
    DisposableEffect(Unit) {
        val old = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        onDispose {
            activity?.requestedOrientation = old ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TableIconButton(strings.text(R.string.flow_back), {
                        cn.funthrive.gravbit.ui.icons.IconLine.IcChevronLeft(
                            Modifier.size(22.dp), MaterialTheme.colorScheme.onSurface,
                        )
                    }, onDismiss)
                    Spacer(Modifier.weight(1f))
                    TableIconButton(strings.text(R.string.advanced_table_copy), {
                        cn.funthrive.gravbit.ui.icons.IconLine.IcCopyLines(
                            Modifier.size(20.dp), MaterialTheme.colorScheme.onSurface,
                        )
                    }, onCopy)
                    TableIconButton(strings.text(R.string.advanced_table_download), {
                        cn.funthrive.gravbit.ui.icons.IconLine.IcDownload(
                            Modifier.size(20.dp), MaterialTheme.colorScheme.onSurface,
                        )
                    }, onDownload)
                    TableIconButton(strings.text(R.string.advanced_table_rotate), {
                        cn.funthrive.gravbit.ui.icons.IconLine.IcRotate(
                            Modifier.size(20.dp), MaterialTheme.colorScheme.onSurface,
                        )
                    }) {
                        landscape = !landscape
                        activity?.requestedOrientation = if (landscape) {
                            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }
                    }
                }
                Box(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    RichTable(
                        table = table,
                        style = style,
                        showToolbar = false,
                        alwaysExpanded = true,
                        content = content,
                    )
                }
            }
        }
    }
}

private fun cleanCell(s: String): String =
    s.replace("**", "").replace("`", "").replace("\\|", "|").trim()

internal fun MdTableData.toTsv(): String =
    (listOf(header) + rows).joinToString("\n") { row ->
        row.joinToString("\t") { cleanCell(it) }
    }

internal fun MdTableData.toCsv(): String =
    (listOf(header) + rows).joinToString("\n") { row ->
        row.joinToString(",") { cell ->
            val v = cleanCell(cell)
            if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
                "\"" + v.replace("\"", "\"\"") + "\""
            } else v
        }
    }

@Composable
private fun RichTableRow(
    cells: List<ConversationParagraph>,
    aligns: List<MdAlign>,
    widths: List<androidx.compose.ui.unit.Dp>,
    rowWidth: androidx.compose.ui.unit.Dp,
    style: TextStyle,
    bg: Color,
    divider: Color,
    onCiteClick: ((Int) -> Unit)?,
    selectionBinding: TextSelectionBinding?,
    cellOffsets: List<Int>?,
) {
    Row(
        Modifier
            .width(rowWidth)
            .background(bg)
            .drawBehind {
                var x = 0f
                val stroke = 1.dp.toPx()
                for (i in 0 until widths.lastIndex) {
                    x += widths[i].toPx()
                    drawLine(
                        divider,
                        androidx.compose.ui.geometry.Offset(x, 0f),
                        androidx.compose.ui.geometry.Offset(x, size.height),
                        stroke,
                    )
                }
            },
    ) {
        for (i in cells.indices) {
            Box(
                Modifier
                    .width(widths.getOrElse(i) { 72.dp })
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                ParagraphContent(
                    cells[i],
                    style.copy(textAlign = aligns.getOrElse(i) { MdAlign.Start }.textAlign()),
                    onCiteClick = onCiteClick,
                    selectionBinding = cellOffsets?.get(i)?.let { selectionBinding?.shifted(it) },
                )
            }
        }
    }
}

/** #118：代码块（圆角 + 12dp + 等宽 0.92× + 横向滚动 + IDE 语法着色 + 图标复制）。 */
@Composable
internal fun RichCodeBlock(
    code: String,
    lang: String?,
    style: TextStyle,
    selectionBinding: TextSelectionBinding? = null,
) {
    val strings = interfaceStrings()
    val clipboard = LocalClipboardManager.current
    val divider = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
    val dark = cn.funthrive.gravbit.ui.theme.LocalGravbitDark.current
    val baseColor = MaterialTheme.colorScheme.onSurface
    val highlighted = remember(code, lang, dark, baseColor) {
        highlightCode(code, lang, baseColor, dark)
    }
    val scroll = rememberScrollState()
    val shape = SafeRoundedShape(12.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.045f))
            .border(1.dp, divider, shape),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.02f))
                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                lang?.trim()?.takeIf { it.isNotBlank() } ?: strings.text(R.string.advanced_code),
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            TableIconButton(strings.text(R.string.advanced_code_copy), {
                cn.funthrive.gravbit.ui.icons.IconLine.IcCopyLines(
                    Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }) {
                clipboard.setText(AnnotatedString(code))
                GravitToast.show(strings.text(R.string.chat_copied))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(divider))
        Row(Modifier.fillMaxWidth().hScrollClaim(scroll).horizontalScroll(scroll).padding(12.dp)) {
            val selection = rememberTextSelection(selectionBinding)
            Text(
                highlighted,
                modifier = Modifier.width(IntrinsicSize.Max).then(selection.modifier),
                style = style.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = style.fontSize * 0.92f,
                ),
                softWrap = false,
                onTextLayout = selection.onTextLayout,
            )
        }
    }
}

private val CODE_KEYWORDS: Map<String, Set<String>> = mapOf(
    "kotlin" to setOf(
        "fun", "val", "var", "if", "else", "when", "for", "while", "return", "class", "object",
        "interface", "data", "sealed", "enum", "is", "in", "as", "by", "import", "package",
        "typealias", "override", "private", "public", "internal", "protected", "lateinit",
        "suspend", "companion", "init", "constructor", "null", "true", "false", "this", "super",
        "throw", "try", "catch", "finally", "break", "continue", "do", "typeof",
    ),
    "typescript" to setOf(
        "type", "interface", "const", "let", "var", "function", "return", "if", "else", "for",
        "while", "class", "extends", "implements", "new", "import", "export", "from", "as",
        "async", "await", "throw", "try", "catch", "finally", "switch", "case", "default",
        "break", "continue", "null", "true", "false", "this", "super", "enum", "public",
        "private", "protected", "readonly", "static", "typeof", "instanceof", "in", "of",
        "void", "never", "unknown", "any", "string", "number", "boolean",
    ),
    "python" to setOf(
        "def", "class", "return", "if", "elif", "else", "for", "while", "import", "from", "as",
        "try", "except", "finally", "with", "lambda", "pass", "break", "continue", "in", "is",
        "not", "and", "or", "None", "True", "False", "async", "await", "yield", "global",
        "nonlocal", "raise", "assert",
    ),
    "sql" to setOf(
        "select", "from", "where", "join", "on", "as", "and", "or", "not", "null", "insert",
        "into", "values", "update", "set", "delete", "create", "table", "index", "group", "by",
        "order", "having", "limit", "offset", "inner", "left", "right", "primary", "key",
        "foreign", "references", "distinct", "count", "sum", "avg", "min", "max",
    ),
    "json" to setOf("true", "false", "null"),
)

private fun keywordsFor(lang: String?): Set<String> {
    val l = (lang ?: "").lowercase()
    return when {
        l in setOf("kt", "kotlin") -> CODE_KEYWORDS.getValue("kotlin")
        l in setOf("ts", "tsx", "typescript", "js", "jsx", "javascript") -> CODE_KEYWORDS.getValue("typescript")
        l in setOf("py", "python") -> CODE_KEYWORDS.getValue("python")
        l in setOf("sql", "mysql", "postgres", "postgresql", "sqlite") -> CODE_KEYWORDS.getValue("sql")
        l in setOf("json") -> CODE_KEYWORDS.getValue("json")
        l in setOf("java", "c", "cpp", "c++", "cs", "csharp", "go", "rust", "swift", "dart") ->
            CODE_KEYWORDS.getValue("kotlin") + CODE_KEYWORDS.getValue("typescript")
        else -> CODE_KEYWORDS.getValue("kotlin") + CODE_KEYWORDS.getValue("typescript")
    }
}

private fun highlightCode(code: String, lang: String?, base: Color, dark: Boolean): AnnotatedString {
    val l = (lang ?: "").lowercase()
    val keywords = keywordsFor(lang)
    val kwColor = if (dark) Color(0xFFC792EA) else Color(0xFF7C3AED)
    val typeColor = if (dark) Color(0xFF82AAFF) else Color(0xFF1565C0)
    val strColor = if (dark) Color(0xFFC3E88D) else Color(0xFF2E7D32)
    val comColor = if (dark) Color(0xFF7A7A85) else Color(0xFF8A8A8E)
    val numColor = if (dark) Color(0xFFF78C6C) else Color(0xFFB45309)
    val hashComment = l in setOf("py", "python", "sh", "bash", "shell", "yaml", "yml", "ruby", "rb")
    fun ident(c: Char) = c.isLetterOrDigit() || c == '_'
    return buildAnnotatedString {
        var i = 0
        while (i < code.length) {
            val c = code[i]
            if (c == '/' && i + 1 < code.length && code[i + 1] == '/') {
                val e = code.indexOf('\n', i).let { if (it < 0) code.length else it }
                withStyle(SpanStyle(color = comColor)) { append(code.substring(i, e)) }
                i = e
                continue
            }
            if (c == '/' && i + 1 < code.length && code[i + 1] == '*') {
                val e = code.indexOf("*/", i + 2)
                val end = if (e < 0) code.length else e + 2
                withStyle(SpanStyle(color = comColor)) { append(code.substring(i, end)) }
                i = end
                continue
            }
            if (c == '#' && hashComment) {
                val e = code.indexOf('\n', i).let { if (it < 0) code.length else it }
                withStyle(SpanStyle(color = comColor)) { append(code.substring(i, e)) }
                i = e
                continue
            }
            if (c == '"' || c == '\'' || (c == '`' && l in setOf("js", "jsx", "ts", "tsx"))) {
                val quote = c
                var j = i + 1
                while (j < code.length) {
                    if (code[j] == '\\') { j += 2; continue }
                    if (code[j] == quote) { j++; break }
                    j++
                }
                withStyle(SpanStyle(color = strColor)) { append(code.substring(i, j.coerceAtMost(code.length))) }
                i = j
                continue
            }
            if (c.isDigit()) {
                var j = i
                while (j < code.length && (code[j].isLetterOrDigit() || code[j] == '.' || code[j] == '_')) j++
                withStyle(SpanStyle(color = numColor)) { append(code.substring(i, j)) }
                i = j
                continue
            }
            if (c.isLetter() || c == '_') {
                var j = i
                while (j < code.length && ident(code[j])) j++
                val word = code.substring(i, j)
                val color = when {
                    word in keywords -> kwColor
                    word.firstOrNull()?.isUpperCase() == true -> typeColor
                    else -> base
                }
                withStyle(
                    SpanStyle(
                        color = color,
                        fontWeight = if (word in keywords) FontWeight.Medium else null,
                    ),
                ) { append(word) }
                i = j
                continue
            }
            append(c)
            i++
        }
    }
}

/** #118：引用块左 3dp 竖条 + 内 padding + 浅底。 */
@Composable
internal fun RichQuote(
    paragraph: ConversationParagraph,
    style: TextStyle,
    selectionBinding: TextSelectionBinding? = null,
    streaming: Boolean = false,
) {
    val bar = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    val baseColor = if (style.color == Color.Unspecified) MaterialTheme.colorScheme.onSurface else style.color
    Box(
        Modifier
            .fillMaxWidth()
            .clip(SafeRoundedShape(8.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.045f))
            .drawBehind { drawRect(bar, size = Size(3.dp.toPx(), size.height)) },
    ) {
        val quoteStyle = style.copy(color = baseColor.copy(alpha = 0.82f))
        val padding = Modifier.padding(start = 15.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
        ParagraphContent(paragraph, quoteStyle, padding, selectionBinding, streaming)
    }
}

/**
 * #118：RoundedCornerShape 在横向滚动的瞬时 0/负尺寸节点上会抛
 * "Corner size in Px can't be negative"。统一包一层 guard：
 * 正常尺寸走原圆角，非正尺寸退回矩形（视觉上不可见，不会崩）。
 */
internal fun SafeRoundedShape(radius: androidx.compose.ui.unit.Dp): androidx.compose.ui.graphics.Shape =
    object : androidx.compose.ui.graphics.Shape {
        private val delegate = androidx.compose.foundation.shape.RoundedCornerShape(radius.coerceAtLeast(0.dp))
        override fun createOutline(
            size: androidx.compose.ui.geometry.Size,
            layoutDirection: androidx.compose.ui.unit.LayoutDirection,
            density: androidx.compose.ui.unit.Density,
        ): androidx.compose.ui.graphics.Outline {
            if (size.width <= 0f || size.height <= 0f) {
                return androidx.compose.ui.graphics.Outline.Rectangle(
                    androidx.compose.ui.geometry.Rect(
                        0f, 0f,
                        size.width.coerceAtLeast(0f),
                        size.height.coerceAtLeast(0f),
                    ),
                )
            }
            return delegate.createOutline(size, layoutDirection, density)
        }
    }
