package cn.funthrive.gravbit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

internal data class ConversationParagraph(
    val source: String,
    val annotated: AnnotatedString?,
    val text: String,
    val mathRows: List<MathRow> = emptyList(),
)

internal data class ConversationPart(
    val chunk: MdChunk,
    val offset: Int,
    val paragraph: ConversationParagraph? = null,
    val listParagraphs: List<ConversationParagraph> = emptyList(),
    val table: PreparedTable? = null,
)

internal data class ResponseBlock(
    val parts: List<ConversationPart>,
    val selectionText: String?,
    val mixed: Boolean = false,
)

internal fun prepareParagraph(
    text: String,
    style: TextStyle,
    citeResolver: ((Int) -> String?)?,
    labels: List<String> = emptyList(),
    preserveBlankLines: Boolean = false,
): ConversationParagraph {
    val segments = MathText.parse(text)
    if (segments.any { it !is MathText.Seg.T }) {
        val rows = mathRows(segments, style, citeResolver)
        return ConversationParagraph(text, null, rows.joinToString("\n") { it.text }, rows)
    }
    val annotated = MarkdownRender.toAnnotated(text, style, labels, citeResolver, preserveBlankLines)
    return ConversationParagraph(text, annotated, annotated.text)
}

internal fun prepareBlock(
    text: String,
    style: TextStyle,
    labels: List<String>,
    citeResolver: ((Int) -> String?)?,
): ResponseBlock {
    if (isDividerBlock(text)) return ResponseBlock(emptyList(), null)
    val mixed = parseMdChunks(text)
    val chunks = mixed ?: listOf(MdChunk.P(text))
    val canonical = StringBuilder()
    val parts = chunks.mapIndexed { index, chunk ->
        if (index > 0) canonical.append('\n')
        val offset = canonical.length
        when (chunk) {
            is MdChunk.P -> {
                val paragraph = prepareParagraph(chunk.text, style, citeResolver, labels.takeIf { mixed == null }.orEmpty())
                canonical.append(paragraph.text)
                ConversationPart(chunk, offset, paragraph)
            }
            is MdChunk.L -> {
                val paragraphs = chunk.items.map { prepareParagraph(it.body, style, citeResolver) }
                canonical.append(paragraphs.joinToString("\n") { it.text })
                ConversationPart(chunk, offset, listParagraphs = paragraphs)
            }
            is MdChunk.T -> {
                val table = prepareTable(chunk.table, style, citeResolver)
                canonical.append(table.text)
                ConversationPart(chunk, offset, table = table)
            }
            is MdChunk.C -> {
                canonical.append(chunk.code)
                ConversationPart(chunk, offset)
            }
            is MdChunk.Q -> {
                val paragraph = prepareParagraph(chunk.text, style, citeResolver, preserveBlankLines = true)
                canonical.append(paragraph.text)
                ConversationPart(chunk, offset, paragraph)
            }
        }
    }
    return ResponseBlock(parts, canonical.toString(), mixed != null)
}

internal fun responseMarkdownBlocks(text: String): List<BodyBlock> = splitBodyBlocks(ChatSanitize.sanitize(text))

@Composable
internal fun prepareResponseBlocks(
    textRaw: String,
    style: TextStyle,
    cites: List<Pair<Int, String>> = emptyList(),
    citeResolver: ((Int) -> String?)? = null,
): List<ResponseBlock> {
    val blocks = remember(textRaw) {
        responseMarkdownBlocks(textRaw)
    }
    val labelsByBlock = remember(blocks, cites) {
        cites.groupBy(
            keySelector = { (position, _) -> blocks.indexOfLast { it.start <= position }.coerceAtLeast(0) },
            valueTransform = { (_, label) -> label },
        )
    }
    return blocks.mapIndexedNotNull { index, block ->
        if (block.text.isBlank()) return@mapIndexedNotNull null
        val labels = labelsByBlock[index].orEmpty()
        key(index) {
            remember(block.text, style, labels, citeResolver) {
                prepareBlock(block.text, style, labels, citeResolver)
            }
        }
    }
}

@Composable
internal fun ParagraphContent(
    paragraph: ConversationParagraph,
    style: TextStyle,
    modifier: Modifier = Modifier,
    selectionBinding: TextSelectionBinding? = null,
    streaming: Boolean = false,
    onCiteClick: ((Int) -> Unit)? = null,
) {
    if (paragraph.annotated == null) {
        MathRichText(paragraph.mathRows, style, modifier, streaming, selectionBinding, onCiteClick)
    } else {
        SelectionMarkdown(
            paragraph.source, style, modifier, selectionBinding,
            renderedText = paragraph.annotated, onCiteClick = onCiteClick,
        )
    }
}

@Composable
internal fun ListRows(
    items: List<MdListItem>,
    style: TextStyle,
    citeResolver: ((Int) -> String?)? = null,
    onCiteClick: ((Int) -> Unit)? = null,
    selectionBinding: TextSelectionBinding? = null,
    streaming: Boolean = false,
    paragraphs: List<ConversationParagraph> = remember(items, style, citeResolver) {
        items.map { prepareParagraph(it.body, style, citeResolver) }
    },
) {
    val baseColor = if (style.color == Color.Unspecified) MaterialTheme.colorScheme.onSurface else style.color
    Column(Modifier.fillMaxWidth()) {
        var offset = 0
        items.forEachIndexed { index, item ->
            val paragraph = paragraphs[index]
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Spacer(Modifier.width((14 * item.depth).dp))
                Text(
                    item.marker,
                    style = style.copy(
                        color = baseColor.copy(alpha = if (item.ordered) 0.55f else 0.42f),
                        fontSize = style.fontSize * if (item.ordered) 0.94f else 0.86f,
                        lineHeight = style.lineHeight,
                    ),
                    modifier = Modifier.width(if (item.ordered) 24.dp else 16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    ParagraphContent(
                        paragraph, style, selectionBinding = selectionBinding?.shifted(offset),
                        streaming = streaming, onCiteClick = onCiteClick,
                    )
                }
            }
            offset += paragraph.text.length + 1
        }
    }
}

@Composable
internal fun ResponseBody(
    blocks: List<ResponseBlock>,
    style: TextStyle,
    modifier: Modifier = Modifier,
    selectionBinding: TextSelectionBinding? = null,
    streaming: Boolean = false,
    citeResolver: ((Int) -> String?)? = null,
    expandTables: Boolean = false,
) {
    Column(modifier) {
        var selectableIndex = 0
        blocks.forEachIndexed { index, block ->
            if (index > 0) Spacer(Modifier.height(if (block.selectionText == null) 8.dp else 16.dp))
            if (block.selectionText == null) {
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                )
            } else {
                val binding = selectionBinding?.copy(blockIndex = selectionBinding.blockIndex + selectableIndex)
                selectableIndex++
                for (part in block.parts) {
                    val fragment = binding?.shifted(part.offset)
                    when (val chunk = part.chunk) {
                        is MdChunk.P -> {
                            val paragraph = requireNotNull(part.paragraph)
                            val paragraphModifier = when {
                                block.mixed -> Modifier.padding(vertical = 8.dp)
                                paragraph.annotated == null -> Modifier.fillMaxWidth().padding(vertical = 2.dp)
                                else -> Modifier
                            }
                            ParagraphContent(paragraph, style, paragraphModifier, fragment, streaming)
                        }
                        is MdChunk.L -> ListRows(
                            chunk.items, style, citeResolver, selectionBinding = fragment,
                            streaming = streaming, paragraphs = part.listParagraphs,
                        )
                        is MdChunk.T -> RichTable(
                            chunk.table, style, citeResolver,
                            showToolbar = !expandTables, alwaysExpanded = expandTables, selectionBinding = fragment,
                            content = requireNotNull(part.table),
                        )
                        is MdChunk.C -> RichCodeBlock(chunk.code, chunk.lang, style, selectionBinding = fragment)
                        is MdChunk.Q -> RichQuote(
                            requireNotNull(part.paragraph), style, selectionBinding = fragment, streaming = streaming,
                        )
                    }
                }
            }
        }
    }
}
