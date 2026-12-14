package cn.funthrive.gravbit.ui

import android.os.SystemClock
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import cn.funthrive.gravbit.ui.BlockSelectState.ParagraphRange
import cn.funthrive.gravbit.ui.BlockSelectState.SelectionHit
import cn.funthrive.gravbit.ui.theme.LocalGravbitDark
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class TextSelectionBinding(val messageId: Long, val blockIndex: Int, val startOffset: Int = 0) {
    fun shifted(offset: Int) = copy(startOffset = startOffset + offset)

    fun span(length: Int): IntRange? =
        BlockSelectState.fragmentSpan(messageId, blockIndex, startOffset, length)
}

@Composable
private fun selectionColor(): Color =
    if (LocalGravbitDark.current) Color(0xFF082E83).copy(alpha = 0.44f)
    else Color(0xFF8FA9F5).copy(alpha = 0.30f)

internal class TextSelectionLayout(
    private val binding: TextSelectionBinding?,
    private val atomicRanges: List<IntRange>,
    private val color: Color,
) {
    private var coordinates: LayoutCoordinates? = null
    private var layout: TextLayoutResult? = null
    private var lastPaintedLayout: TextLayoutResult? = null
    private var lastPaintedSpan: IntRange? = null
    private var selectionPath: Path? = null

    // Selection is drawn from the shaped text. Moving a handle invalidates paint only.
    val modifier = if (binding == null) Modifier else Modifier
        .onGloballyPositioned {
            coordinates = it
            register()
        }
        .drawBehind {
            val current = layout ?: return@drawBehind
            val lastLine = current.lineCount - 1
            if (lastLine < 0) return@drawBehind
            val span = binding.span(current.getLineEnd(lastLine)) ?: return@drawBehind
            if (lastPaintedLayout !== current || lastPaintedSpan != span) {
                lastPaintedLayout = current
                lastPaintedSpan = span
                selectionPath = current.getPathForRange(span.first, span.last + 1)
            }
            selectionPath?.let { drawPath(it, color) }
        }
    val onTextLayout: (TextLayoutResult) -> Unit = {
        layout = it
        register()
    }

    private fun register() {
        val target = binding ?: return
        val position = coordinates?.takeIf { it.isAttached } ?: return
        val text = layout ?: return
        BlockSelectState.registerTextFragment(
            target.messageId, target.blockIndex, target.startOffset,
            text, position, owner = this, atomicRanges = atomicRanges,
        )
    }

    fun dispose() {
        val target = binding ?: return
        BlockSelectState.unregisterFragment(target.messageId, target.blockIndex, target.startOffset, this)
    }
}

@Composable
internal fun rememberTextSelection(
    binding: TextSelectionBinding?,
    atomicRanges: List<IntRange> = emptyList(),
): TextSelectionLayout {
    val color = selectionColor()
    val layout = remember(binding, atomicRanges, color) { TextSelectionLayout(binding, atomicRanges, color) }
    DisposableEffect(layout) { onDispose { layout.dispose() } }
    return layout
}

@Composable
internal fun Modifier.selectionAtom(binding: TextSelectionBinding?, text: String): Modifier {
    if (binding == null || text.isEmpty()) return this
    val owner = remember(binding) { Any() }
    DisposableEffect(binding, owner) {
        onDispose { BlockSelectState.unregisterFragment(binding.messageId, binding.blockIndex, binding.startOffset, owner) }
    }
    val color = selectionColor()
    return drawBehind {
        if (binding.span(text.length) != null) drawRect(color)
    }.onGloballyPositioned {
        BlockSelectState.registerAtomicFragment(
            binding.messageId, binding.blockIndex, binding.startOffset,
            binding.startOffset + text.length, it, owner,
        )
    }
}

@Composable
internal fun SelectionMarkdown(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    selectionBinding: TextSelectionBinding? = null,
    renderedText: AnnotatedString? = null,
    citeResolver: ((Int) -> String?)? = null,
    onCiteClick: ((Int) -> Unit)? = null,
    maxLines: Int = Int.MAX_VALUE,
    plain: Boolean = false,
    onOverflow: ((Boolean) -> Unit)? = null,
    onTextLayout: ((androidx.compose.ui.text.TextLayoutResult) -> Unit)? = null,
) {
    val selectionLayout = rememberTextSelection(selectionBinding)
    val annotated = renderedText ?: remember(text, style, citeResolver, plain) {
        if (plain) AnnotatedString(text) else MarkdownRender.toAnnotated(text, style, citeResolver = citeResolver)
    }
    MarkdownText(
        text, style, modifier = modifier.then(selectionLayout.modifier),
        renderedText = annotated,
        onCiteClick = onCiteClick.takeIf { selectionBinding == null },
        maxLines = maxLines,
        plain = plain,
        onTextLayout = {
            selectionLayout.onTextLayout(it)
            onOverflow?.invoke(it.hasVisualOverflow)
            onTextLayout?.invoke(it)
        },
    )
}

private class ConversationGestureLayout(var coordinates: LayoutCoordinates? = null)

private data class ParagraphTap(
    val hit: SelectionHit,
    val paragraph: ParagraphRange,
    val citation: Int?,
    val position: Offset,
    val time: Long,
)

@Composable
internal fun Modifier.conversationTextGestures(
    messageId: Long,
    blocks: List<String>,
    enabled: Boolean,
    onLongPress: (SelectionHit, Offset) -> Unit,
    onBeforeSelect: (() -> Unit)? = null,
    onCitationTap: ((Int) -> Unit)? = null,
    onPressState: ((Boolean) -> Unit)? = null,
): Modifier {
    if (!enabled || blocks.isEmpty()) return this
    val layout = remember(messageId) { ConversationGestureLayout() }
    val currentBlocks = remember { mutableStateOf(blocks, referentialEqualityPolicy()) }
    currentBlocks.value = blocks
    val currentLongPress = rememberUpdatedState(onLongPress)
    val currentBeforeSelect = rememberUpdatedState(onBeforeSelect)
    val currentPressState = rememberUpdatedState(onPressState)
    val currentCitationTap = rememberUpdatedState(onCitationTap)
    return onGloballyPositioned { layout.coordinates = it }.pointerInput(messageId) {
        val density = this
        val doubleTapRadius = 32.dp.toPx()
        val doubleTapMinTime = viewConfiguration.doubleTapMinTimeMillis
        val doubleTapTimeout = viewConfiguration.doubleTapTimeoutMillis
        coroutineScope {
            var firstTap: ParagraphTap? = null
            var citationJob: Job? = null
            detectTapGestures(
                onPress = {
                    currentPressState.value?.invoke(true)
                    try {
                        if (!tryAwaitRelease()) firstTap = null
                    } finally {
                        currentPressState.value?.invoke(false)
                    }
                },
                onLongPress = { point ->
                    firstTap = null
                    val coordinates = layout.coordinates?.takeIf { it.isAttached } ?: return@detectTapGestures
                    val root = coordinates.localToRoot(point)
                    val hit = BlockSelectState.hitText(messageId, root, coordinates.boundsInRoot())
                        ?: return@detectTapGestures
                    currentLongPress.value(hit, root)
                },
                onTap = { point ->
                    val coordinates = layout.coordinates?.takeIf { it.isAttached } ?: return@detectTapGestures
                    val root = coordinates.localToRoot(point)
                    val bounds = coordinates.boundsInRoot()
                    val blocksNow = currentBlocks.value
                    val hit = BlockSelectState.hitText(messageId, root, bounds)
                    val citation = currentCitationTap.value?.let {
                        BlockSelectState.hitCitation(messageId, root, bounds, density)
                    }
                    val tap = hit?.let {
                        blocksNow.getOrNull(it.blockIndex)?.let { text ->
                            ParagraphTap(
                                it, BlockSelectState.paragraphRange(text, it.charOffset),
                                citation, root, SystemClock.uptimeMillis(),
                            )
                        }
                    }
                    val previous = firstTap
                    // Compose pairs taps anywhere in a single pointer target. A message can span
                    // many paragraphs, so also require the same paragraph and nearby positions.
                    if (tap != null && previous != null &&
                        tap.time - previous.time in doubleTapMinTime..doubleTapTimeout &&
                        tap.hit.blockIndex == previous.hit.blockIndex && tap.paragraph == previous.paragraph &&
                        tap.citation == previous.citation &&
                        (tap.position - previous.position).getDistance() <= doubleTapRadius
                    ) {
                        citationJob?.cancel()
                        firstTap = null
                        currentBeforeSelect.value?.invoke()
                        BlockSelectState.openParagraph(messageId, blocksNow, tap.hit.blockIndex, tap.hit.charOffset, root.x, root.y)
                    } else {
                        firstTap = tap
                        citationJob = citation?.let { number ->
                            launch {
                                delay(doubleTapTimeout)
                                currentCitationTap.value?.invoke(number)
                            }
                        }
                    }
                },
            )
        }
    }
}
