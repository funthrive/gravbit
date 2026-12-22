package cn.funthrive.gravbit.ui

import android.annotation.SuppressLint
import android.graphics.Region
import android.icu.text.BreakIterator
import android.os.Build
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Density
import java.util.Locale
import java.util.regex.Pattern
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal interface LazySelectionText {
    fun hasSameSources(other: LazySelectionText): Boolean
    fun separatorBefore(index: Int): String
}

/**
 * One half-open selection in a message's displayed text. Every rendered leaf registers
 * its exact slice of the document, so highlighting, hit testing and copy use the same offsets.
 */
object BlockSelectState {
    private data class Address(val block: Int, val offset: Int) : Comparable<Address> {
        override fun compareTo(other: Address): Int =
            if (block == other.block) offset.compareTo(other.offset) else block.compareTo(other.block)
    }

    private data class MessageSelection(
        val id: Long,
        val blocks: List<String>,
        val start: Address,
        val end: Address,
    )

    private data class FragmentKey(val block: Int, val start: Int)

    private data class Fragment(
        val key: FragmentKey,
        val end: Int,
        val coordinates: LayoutCoordinates,
        val observedOrigin: Offset,
        val observedBounds: Rect,
        val layout: TextLayoutResult?,
        val owner: Any?,
        val atomicRanges: List<IntRange>,
    ) {
        val origin: Offset get() = coordinates.positionInRoot()
        val length: Int get() = end - key.start
        val drawnLength: Int
            get() {
                val text = layout ?: return length
                val lastLine = text.lineCount - 1
                if (lastLine < 0) return 0
                return if (text.didOverflowHeight || text.isLineEllipsized(lastLine)) {
                    text.getLineEnd(lastLine, visibleEnd = true).coerceIn(0, length)
                } else length
            }

        fun clip(viewport: Rect): Rect =
            if (coordinates.isAttached) coordinates.boundsInRoot().intersect(viewport) else Rect.Zero

        fun spanBounds(start: Int, end: Int, clip: Rect): Rect? {
            val text = layout ?: return clip
            val firstLine = text.getLineForVerticalPosition(clip.top - origin.y)
            val lastLine = text.getLineForVerticalPosition(clip.bottom - origin.y)
            val from = maxOf(start, text.getLineStart(firstLine))
            val to = minOf(end, text.getLineEnd(lastLine, visibleEnd = true))
            if (from >= to) return null
            return text.getPathForRange(from, to).getBounds().translate(origin)
        }

        fun placeholderBounds(range: IntRange): Rect? {
            val text = layout ?: return null
            val index = text.layoutInput.placeholders.indexOfFirst {
                it.start == range.first && it.end == range.last + 1
            }
            return text.placeholderRects.getOrNull(index)
        }

        fun placeholderAt(point: Offset): IntRange? =
            atomicRanges.firstOrNull { range -> placeholderBounds(range)?.contains(point) == true }

        fun caretUnitBounds(start: Int, end: Int, atom: IntRange?): Rect {
            if (atom != null) placeholderBounds(atom)?.let { return it }
            val text = checkNotNull(layout)
            val first = text.getBoundingBox(start)
            var left = first.left
            var right = first.right
            for (offset in start + 1 until end) {
                val box = text.getBoundingBox(offset)
                left = minOf(left, box.left)
                right = maxOf(right, box.right)
            }
            return Rect(left, first.top, right, first.bottom)
        }
    }

    internal data class SelectionHit(val blockIndex: Int, val charOffset: Int)

    // Reuse existing rendered leaf geometry. The saved reading pointer contains no reply text.
    internal data class ViewportTextAnchor(val blockIndex: Int, val charOffset: Int, val lineInsetPx: Int)

    internal fun leadingReadingLine(messageId: Long, viewport: Rect): ViewportTextAnchor? {
        val leading = fragments[messageId]?.values.orEmpty().asSequence()
            .filter { it.coordinates.isAttached }
            .map { it to it.clip(viewport) }
            .filter { (_, bounds) -> !bounds.isEmpty }
            .minWithOrNull(compareBy<Pair<Fragment, Rect>> { it.second.top }
                .thenBy { it.first.key.block }.thenBy { it.first.key.start }) ?: return null
        val (fragment, clipped) = leading
        val originY = fragment.origin.y
        if (!originY.isFinite()) return null
        val layout = fragment.layout
        val line = layout?.takeIf { it.lineCount > 0 }?.getLineForVerticalPosition(clipped.top - originY)
        val charOffset = if (line == null || layout == null) fragment.key.start else
            minOf(fragment.key.start + layout.getLineStart(line), fragment.end - 1)
        val lineY = originY + (if (line == null || layout == null) 0f else layout.getLineTop(line))
        return ViewportTextAnchor(fragment.key.block, charOffset, (lineY - viewport.top).roundToInt())
    }

    internal fun readingLineY(messageId: Long, anchor: ViewportTextAnchor): Float? {
        val fragment = fragments[messageId]?.values.orEmpty().firstOrNull { candidate ->
            candidate.key.block == anchor.blockIndex && candidate.coordinates.isAttached &&
                anchor.charOffset >= candidate.key.start && anchor.charOffset < candidate.end
        } ?: return null
        val originY = fragment.origin.y
        val layout = fragment.layout
        val y = if (layout == null) originY else
            originY + layout.getLineTop(layout.getLineForOffset(anchor.charOffset - fragment.key.start))
        return y.takeIf { it.isFinite() }
    }
    internal data class ParagraphRange(val start: Int, val end: Int, val fallbackParagraph: Boolean)
    private data class DragCandidate(
        val fragment: Fragment,
        val localPoint: Offset,
        val verticalDistance: Float,
        val horizontalDistance: Float,
    )

    private val dragOrder =
        compareBy<DragCandidate> { it.verticalDistance }.thenBy { it.horizontalDistance }

    private var selection by mutableStateOf<MessageSelection?>(null, referentialEqualityPolicy())
    private val fragments = mutableStateMapOf<Long, MutableMap<FragmentKey, Fragment>>()
    private val graphemeBoundariesByBlock = HashMap<Int, IntArray>()

    val msgId: Long? by derivedStateOf(structuralEqualityPolicy()) { selection?.id }
    internal val wholeDocumentMessageId: Long? by derivedStateOf(structuralEqualityPolicy()) {
        selection?.takeUnless { it.blocks is LazySelectionText }?.id
    }
    val startBlock: Int by derivedStateOf(structuralEqualityPolicy()) { selection?.start?.block ?: 0 }
    val endBlock: Int by derivedStateOf(structuralEqualityPolicy()) { selection?.end?.block ?: 0 }
    var pressX by mutableStateOf(Float.NaN)
        private set
    var pressY by mutableStateOf(Float.NaN)
        private set
    var dragging by mutableStateOf(false)
        private set
    var menuHidden by mutableStateOf(false)
    private var dragSerial = 0L
    internal val gestureRevision: Long get() = dragSerial
    private var controlDownId = -1L
    private var controlDownTime = -1L

    fun registerTextFragment(
        messageId: Long,
        blockIndex: Int,
        startOffset: Int,
        layout: TextLayoutResult,
        coordinates: LayoutCoordinates,
        owner: Any? = null,
        atomicRanges: List<IntRange> = emptyList(),
    ) = register(
        messageId, blockIndex, startOffset, startOffset + layout.layoutInput.text.length,
        coordinates, layout, owner, atomicRanges,
    )

    fun registerAtomicFragment(
        messageId: Long,
        blockIndex: Int,
        startOffset: Int,
        endOffset: Int,
        coordinates: LayoutCoordinates,
        owner: Any? = null,
    ) = register(messageId, blockIndex, startOffset, endOffset, coordinates, null, owner, emptyList())

    private fun register(
        messageId: Long,
        blockIndex: Int,
        startOffset: Int,
        endOffset: Int,
        coordinates: LayoutCoordinates,
        layout: TextLayoutResult?,
        owner: Any?,
        atomicRanges: List<IntRange>,
    ) {
        if (!coordinates.isAttached || startOffset >= endOffset) return
        val key = FragmentKey(blockIndex, startOffset)
        val message = fragments.getOrPut(messageId) { mutableStateMapOf() }
        val previous = message[key]
        val active = msgId == messageId
        val sameFragment = previous != null && previous.coordinates === coordinates && previous.layout === layout &&
            previous.owner === owner && previous.end == endOffset && previous.atomicRanges == atomicRanges
        if (!active && sameFragment) return
        // Hit tests read current coordinates. Capture scroll-dependent geometry only for the active overlay.
        val placed = Fragment(
            key, endOffset, coordinates,
            if (active) coordinates.positionInRoot() else Offset.Unspecified,
            if (active) coordinates.boundsInRoot() else Rect.Zero,
            layout, owner, atomicRanges,
        )
        if (previous == placed) return
        message[key] = placed
        if ((layout == null || atomicRanges.isNotEmpty()) &&
            (previous == null || previous.end != endOffset || previous.atomicRanges != atomicRanges ||
                (previous.layout == null) != (layout == null))
        ) {
            alignSelectionWithAtomicFragment(messageId, placed)
        }
    }

    fun unregisterFragment(messageId: Long, blockIndex: Int, startOffset: Int, owner: Any? = null) {
        val message = fragments[messageId] ?: return
        val key = FragmentKey(blockIndex, startOffset)
        if (message[key]?.owner !== owner) return
        message.remove(key)
        if (message.isEmpty()) fragments.remove(messageId)
    }

    fun fragmentSpan(messageId: Long, blockIndex: Int, startOffset: Int, length: Int): IntRange? {
        if (msgId != messageId) return null
        val span = spanFor(blockIndex) ?: return null
        val start = maxOf(span.first - startOffset, 0)
        val end = minOf(span.last + 1 - startOffset, length)
        return if (start < end) start until end else null
    }

    internal fun hitText(
        messageId: Long,
        point: Offset,
        viewport: Rect,
        blockIndex: Int? = null,
    ): SelectionHit? {
        if (point !in viewport) return null
        for (fragment in fragments[messageId]?.values.orEmpty()) {
            if (blockIndex != null && blockIndex != fragment.key.block) continue
            if (point !in fragment.clip(viewport)) continue
            val layout = fragment.layout
            val localOffset = if (layout == null) {
                0
            } else {
                val local = point - fragment.origin
                fragment.placeholderAt(local)?.let {
                    return SelectionHit(fragment.key.block, fragment.key.start + it.first)
                }
                if (local.y < 0f || local.y >= layout.size.height) continue
                val line = layout.getLineForVerticalPosition(local.y)
                val start = layout.getLineStart(line)
                val end = minOf(layout.getLineEnd(line, visibleEnd = true), fragment.drawnLength)
                if (start >= end || !textLineContains(layout, line, local)) continue
                // getOffsetForPosition gives a caret. At a line's trailing edge the touched
                // character is still on that line, even when the caret is on the newline.
                layout.getOffsetForPosition(local).coerceIn(start, end - 1)
            }
            return SelectionHit(fragment.key.block, fragment.key.start + localOffset)
        }
        return null
    }

    internal fun hitCitation(messageId: Long, point: Offset, viewport: Rect, density: Density): Int? {
        if (point !in viewport) return null
        for (fragment in fragments[messageId]?.values.orEmpty()) {
            val layout = fragment.layout ?: continue
            if (point !in fragment.clip(viewport)) continue
            citationAt(layout, point - fragment.origin, density)?.let { return it }
        }
        return null
    }

    internal fun protectControlTap(down: PointerInputChange) {
        controlDownId = down.id.value
        controlDownTime = down.uptimeMillis
    }

    internal fun isControlTap(down: PointerInputChange): Boolean =
        down.id.value == controlDownId && down.uptimeMillis == controlDownTime

    internal fun containsSelectedText(point: Offset, viewport: Rect): Boolean {
        val active = selection ?: return false
        if (point !in viewport) return false
        return fragments[active.id]?.values.orEmpty().any { fragment ->
            if (point !in fragment.clip(viewport)) return@any false
            val span = fragmentSpan(active.id, fragment.key.block, fragment.key.start, fragment.drawnLength)
                ?: return@any false
            val text = fragment.layout ?: return@any true
            val local = point - fragment.origin
            fragment.placeholderAt(local)?.let { return@any it.first in span }
            if (local.y < 0f || local.y >= text.size.height) return@any false
            val line = text.getLineForVerticalPosition(local.y)
            val start = maxOf(span.first, text.getLineStart(line))
            val end = minOf(span.last + 1, text.getLineEnd(line, visibleEnd = true))
            start < end && textLineContains(text, line, local) && pathContains(text.getPathForRange(start, end), local)
        }
    }

    fun beginDrag(): Long {
        dragging = true
        return ++dragSerial
    }

    fun finishDrag(serial: Long) {
        if (serial != dragSerial) return
        dragging = false
        menuHidden = false
    }

    /** A pending message can grow after the selected text. Replacements invalidate its offsets. */
    fun updateDocument(messageId: Long, blocks: List<String>) {
        val active = selection?.takeIf { it.id == messageId } ?: return
        val previous = active.blocks
        if (previous === blocks) return
        // Comparing two lazy lists as Lists would render every block, including the offscreen tail.
        if (previous is LazySelectionText && blocks is LazySelectionText) {
            if (previous.hasSameSources(blocks)) return
        } else if (previous !is LazySelectionText && blocks !is LazySelectionText && previous == blocks) {
            return
        }
        val prefixStable = active.end.block < blocks.size &&
            (0 until active.end.block).all { previous[it] == blocks[it] } &&
            blocks[active.end.block].startsWith(previous[active.end.block].take(active.end.offset))
        if (!prefixStable) {
            close()
            return
        }
        graphemeBoundariesByBlock.clear()
        val updated = active.copy(blocks = blocks)
        if (snapBoundary(updated, active.start, towardsEnd = false) != active.start ||
            snapBoundary(updated, active.end, towardsEnd = true) != active.end
        ) {
            close()
        } else {
            selection = updated
        }
    }

    /** The selected content is between explicit newlines. A visual line wrapping never splits it. */
    internal fun paragraphRange(text: String, tapPos: Int): ParagraphRange {
        val pos = tapPos.coerceIn(0, text.length)
        fun contentEnd(newline: Int): Int = if (newline > 0 && text[newline - 1] == '\r') newline - 1 else newline
        val left = text.lastIndexOf('\n', (pos - 1).coerceAtLeast(-1)) + 1
        val right = contentEnd(text.indexOf('\n', pos).let { if (it < 0) text.length else it })
        if (left < right && text.substring(left, right).isNotBlank()) {
            return ParagraphRange(left, right, false)
        }
        var nearest: ParagraphRange? = null
        var nearestDistance = Int.MAX_VALUE
        var start = 0
        while (start <= text.length) {
            val newline = text.indexOf('\n', start).let { if (it < 0) text.length else it }
            val end = contentEnd(newline)
            if (start < end && text.substring(start, end).isNotBlank()) {
                val distance = if (pos < start) start - pos else pos - end + 1
                if (distance < nearestDistance) {
                    nearest = ParagraphRange(start, end, true)
                    nearestDistance = distance
                }
            }
            if (newline == text.length) break
            start = newline + 1
        }
        return nearest ?: ParagraphRange(0, 0, true)
    }

    fun openParagraph(
        id: Long,
        list: List<String>,
        blockIndex: Int,
        charOffset: Int,
        pressX: Float = Float.NaN,
        pressY: Float = Float.NaN,
    ) {
        val text = list.getOrNull(blockIndex) ?: return
        val range = paragraphRange(text, charOffset)
        if (range.start == range.end) return
        graphemeBoundariesByBlock.clear()
        val active = MessageSelection(id, list, Address(blockIndex, range.start), Address(blockIndex, range.end))
        selection = active.copy(
            start = snapBoundary(active, active.start, towardsEnd = false),
            end = snapBoundary(active, active.end, towardsEnd = true),
        )
        this.pressX = pressX
        this.pressY = pressY
        dragSerial++
        dragging = false
        menuHidden = false
    }

    val isAllSelected: Boolean
        get() = selection?.let {
            it.start == Address(0, 0) && it.end == Address(it.blocks.lastIndex, it.blocks.last().length)
        } == true

    fun close() {
        selection = null
        pressX = Float.NaN
        pressY = Float.NaN
        dragSerial++
        dragging = false
        menuHidden = false
        graphemeBoundariesByBlock.clear()
    }

    fun selectedText(): String {
        val active = selection ?: return ""
        return buildString {
            for (index in active.start.block..active.end.block) {
                val text = active.blocks[index]
                val from = if (index == active.start.block) active.start.offset else 0
                val to = if (index == active.end.block) active.end.offset else text.length
                if (index > active.start.block) {
                    append((active.blocks as? LazySelectionText)?.separatorBefore(index) ?: "\n\n")
                }
                append(text, from, to)
            }
        }
    }

    fun spanFor(blockIndex: Int): IntRange? {
        val active = selection ?: return null
        if (blockIndex !in active.start.block..active.end.block) return null
        val text = active.blocks[blockIndex]
        val from = if (blockIndex == active.start.block) active.start.offset else 0
        val to = if (blockIndex == active.end.block) active.end.offset else text.length
        return halfOpenSpan(text, from, to)
    }

    internal fun halfOpenSpan(text: String, from: Int, to: Int): IntRange? {
        val start = from.coerceIn(0, text.length)
        val end = to.coerceIn(start, text.length)
        return if (start < end) start until end else null
    }

    fun selectAll() {
        val active = selection ?: return
        selection = active.copy(start = Address(0, 0), end = Address(active.blocks.lastIndex, active.blocks.last().length))
    }

    fun visibleSelectionRects(viewport: Rect): List<Rect> {
        val active = selection ?: return emptyList()
        return fragments[active.id]?.values.orEmpty().mapNotNull { fragment ->
            val clip = fragment.clip(viewport)
            if (clip.isEmpty) return@mapNotNull null
            val span = fragmentSpan(active.id, fragment.key.block, fragment.key.start, fragment.drawnLength)
                ?: return@mapNotNull null
            fragment.spanBounds(span.first, span.last + 1, clip)?.intersect(clip)?.takeUnless { it.isEmpty }
        }
    }

    fun estimatedLineHeight(): Float? {
        val active = selection ?: return null
        val text = fragments[active.id]?.values?.firstOrNull { it.key.block == active.start.block && it.layout != null }
            ?.layout ?: return null
        return if (text.lineCount > 0) text.getLineBottom(0) - text.getLineTop(0) else null
    }

    fun handleAnchor(isTop: Boolean, viewport: Rect): Offset? {
        val active = selection ?: return null
        val address = if (isTop) active.start else active.end
        val messageFragments = fragments[active.id]?.values.orEmpty()
        fun fragmentAt(offset: Int): Fragment? = messageFragments.firstOrNull { fragment ->
            fragment.coordinates.isAttached && fragment.key.block == address.block && if (isTop) {
                offset in fragment.key.start until fragment.end
            } else {
                offset > fragment.key.start && offset <= fragment.end
            }
        }
        var visibleOffset = address.offset
        val fragment = fragmentAt(visibleOffset) ?: run {
            // Table separators preserve empty cells in the clipboard and have no glyph to anchor a grip.
            val text = active.blocks[address.block]
            if (isTop) {
                while (text.getOrNull(visibleOffset) == '\t') visibleOffset++
            } else {
                while (text.getOrNull(visibleOffset - 1) == '\t') visibleOffset--
            }
            if (visibleOffset == address.offset) return null
            fragmentAt(visibleOffset) ?: return null
        }
        val clip = fragment.clip(viewport)
        if (clip.isEmpty) return null
        val offset = visibleOffset - fragment.key.start
        val layout = fragment.layout
        val anchor = if (layout == null) {
            val size = fragment.coordinates.size
            fragment.origin + (if (isTop) Offset.Zero else Offset(size.width.toFloat(), size.height.toFloat()))
        } else {
            val length = fragment.drawnLength
            if (length == 0 || offset > length || (isTop && offset == length)) return null
            val unit = if (isTop) offset else offset - 1
            val clippedUnit = unit.coerceIn(0, length - 1)
            val line = layout.getLineForOffset(clippedUnit)
            val lineStart = layout.getLineStart(line)
            val lineEnd = minOf(layout.getLineEnd(line, visibleEnd = true), length)
            if (lineStart >= lineEnd) return null
            val unitStart = clippedUnit.coerceIn(lineStart, lineEnd - 1)
            val cluster = caretRange(active, fragment, unitStart)
            val start = cluster.first.coerceIn(lineStart, lineEnd - 1)
            val end = (cluster.last + 1).coerceIn(start + 1, lineEnd)
            val bounds = fragment.caretUnitBounds(start, end, cluster.takeIf { it in fragment.atomicRanges })
            val rtl = layout.getBidiRunDirection(start) == ResolvedTextDirection.Rtl
            val x = if (isTop != rtl) bounds.left else bounds.right
            val y = if (isTop) layout.getLineTop(line) else layout.getLineBottom(line)
            fragment.origin + Offset(x, y)
        }
        // Text bounds use floating-point positions while the layout clip may be rounded to pixels.
        if (anchor.x !in (clip.left - 0.5f)..(clip.right + 0.5f) ||
            anchor.y !in (clip.top - 0.5f)..(clip.bottom + 0.5f)
        ) return null
        return Offset(anchor.x.coerceIn(clip.left, clip.right), anchor.y.coerceIn(clip.top, clip.bottom))
    }

    /** Dragging moves the caret only when it crosses a shaped character or formula boundary. */
    fun dragHandleTo(global: Offset, isTop: Boolean, viewport: Rect) {
        val active = selection ?: return
        if (global !in viewport) return
        // The end grip is on the bottom edge of the previous line, including at a soft wrap.
        val point = if (isTop) global else global - Offset(0f, 0.5f)
        val candidate = fragments[active.id]?.values.orEmpty().asSequence()
            .mapNotNull { fragment ->
                val blockLength = active.blocks.getOrNull(fragment.key.block)?.length ?: 0
                if (fragment.end <= blockLength) dragCandidate(fragment, point, viewport) else null
            }
            .minWithOrNull(dragOrder) ?: return
        val fragment = candidate.fragment
        val local = candidate.localPoint
        val layout = fragment.layout
        val offset = if (layout == null) {
            if (local.x < fragment.coordinates.size.width / 2f) 0 else fragment.length
        } else {
            val inlineAtom = fragment.placeholderAt(local)
            val hit = inlineAtom?.first ?: layout.getOffsetForPosition(local).coerceIn(0, fragment.drawnLength)
            nearestCaret(active, fragment, hit, local.x, inlineAtom)
        }
        val address = Address(fragment.key.block, fragment.key.start + offset)
        if (isTop && address < active.end && address != active.start) {
            selection = active.copy(start = address)
        } else if (!isTop && address > active.start && address != active.end) {
            selection = active.copy(end = address)
        }
    }

    private fun dragCandidate(fragment: Fragment, point: Offset, viewport: Rect): DragCandidate? {
        val clip = fragment.clip(viewport)
        if (clip.isEmpty || fragment.drawnLength == 0) return null
        val localClip = clip.translate(-fragment.origin)
        val localPoint = point - fragment.origin
        val caretPoint = Offset(
            localPoint.x.coerceIn(localClip.left, localClip.right),
            localPoint.y.coerceIn(localClip.top, Math.nextDown(localClip.bottom).coerceAtLeast(localClip.top)),
        )
        val text = fragment.layout
        val drawn = if (text == null) localClip else {
            val line = text.getLineForVerticalPosition(caretPoint.y)
            Rect(
                text.getLineLeft(line).coerceIn(localClip.left, localClip.right),
                text.getLineTop(line).coerceIn(localClip.top, localClip.bottom),
                text.getLineRight(line).coerceIn(localClip.left, localClip.right),
                text.getLineBottom(line).coerceIn(localClip.top, localClip.bottom),
            )
        }
        // Resolve the visible row before the horizontal position on that row. Otherwise dragging
        // past the right edge of a short line can unexpectedly land on a longer neighboring line.
        return DragCandidate(
            fragment, caretPoint,
            distanceToInterval(localPoint.y, drawn.top, drawn.bottom),
            distanceToInterval(localPoint.x, drawn.left, drawn.right),
        )
    }

    private fun distanceToInterval(value: Float, start: Float, end: Float): Float =
        maxOf(start - value, value - end, 0f)

    private fun nearestCaret(
        active: MessageSelection,
        fragment: Fragment,
        hit: Int,
        x: Float,
        inlineAtom: IntRange?,
    ): Int {
        val layout = fragment.layout ?: return hit
        val length = fragment.drawnLength
        if (inlineAtom == null && (hit <= 0 || hit >= length)) return hit
        val range = inlineAtom ?: caretRange(active, fragment, hit)
        if (inlineAtom == null && hit == range.first) return hit
        val from = range.first.coerceIn(0, length)
        val to = (range.last + 1).coerceIn(from, length)
        val bounds = fragment.caretUnitBounds(from, to, range.takeIf { it in fragment.atomicRanges })
        val rtl = layout.getBidiRunDirection(from) == ResolvedTextDirection.Rtl
        return if ((x < bounds.center.x) != rtl) from else to
    }

    private fun caretRange(active: MessageSelection, fragment: Fragment, unit: Int): IntRange {
        fragment.atomicRanges.firstOrNull { unit in it }?.let { return it }
        val boundaries = boundaries(active, fragment.key.block)
        val absolute = fragment.key.start + unit
        val position = boundaries.binarySearch(absolute)
        val previous = if (position >= 0) position else -position - 2
        val start = boundaries[previous.coerceAtLeast(0)] - fragment.key.start
        val end = boundaries[(previous + 1).coerceIn(0, boundaries.lastIndex)] - fragment.key.start
        return start.coerceAtLeast(0) until end.coerceAtMost(fragment.length)
    }

    private fun snapBoundary(active: MessageSelection, address: Address, towardsEnd: Boolean): Address {
        val candidates = fragments[active.id]?.values.orEmpty()
        for (fragment in candidates) {
            if (fragment.key.block != address.block || fragment.end > active.blocks[address.block].length) continue
            val snapped = snapToAtomicBoundary(fragment, address, towardsEnd)
            if (snapped != address) return snapped
        }
        return address.copy(offset = snapGrapheme(boundaries(active, address.block), address.offset, towardsEnd))
    }

    private fun alignSelectionWithAtomicFragment(messageId: Long, fragment: Fragment) {
        val active = selection?.takeIf { it.id == messageId } ?: return
        val blockLength = active.blocks.getOrNull(fragment.key.block)?.length ?: return
        if (fragment.end > blockLength) return
        val start = snapToAtomicBoundary(fragment, active.start, towardsEnd = false)
        val end = snapToAtomicBoundary(fragment, active.end, towardsEnd = true)
        if (start != active.start || end != active.end) selection = active.copy(start = start, end = end)
    }

    private fun snapToAtomicBoundary(fragment: Fragment, address: Address, towardsEnd: Boolean): Address {
        if (fragment.key.block != address.block) return address
        val local = address.offset - fragment.key.start
        val range = if (fragment.layout == null && local in 1 until fragment.length) {
            0 until fragment.length
        } else {
            fragment.atomicRanges.firstOrNull { local > it.first && local <= it.last }
        } ?: return address
        val boundary = if (towardsEnd) range.last + 1 else range.first
        return address.copy(offset = fragment.key.start + boundary)
    }

    private fun boundaries(active: MessageSelection, block: Int): IntArray =
        graphemeBoundariesByBlock.getOrPut(block) { graphemeBoundaries(active.blocks[block]) }

    private val jvmGrapheme by lazy { Pattern.compile("\\X") }

    @SuppressLint("ObsoleteSdkInt") // The host-side test JVM has no Android SDK version.
    internal fun graphemeBoundaries(text: String): IntArray {
        val offsets = IntArray(text.length + 1)
        var size = 1
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            // The Android 7 regex engine predates the emoji rules in its ICU character iterator.
            val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
            iterator.setText(text)
            var offset = iterator.next()
            while (offset != BreakIterator.DONE) {
                offsets[size++] = offset
                offset = iterator.next()
            }
        } else {
            // Host-side JVM tests use the JDK's Unicode grapheme segmentation.
            val matches = jvmGrapheme.matcher(text)
            while (matches.find()) offsets[size++] = matches.end()
        }
        return offsets.copyOf(size)
    }

    internal fun snapGrapheme(boundaries: IntArray, offset: Int, towardsEnd: Boolean): Int {
        val point = offset.coerceIn(0, boundaries.last())
        val index = boundaries.binarySearch(point)
        if (index >= 0) return point
        val next = -index - 1
        return boundaries[if (towardsEnd) next else next - 1]
    }

    private fun pathContains(path: Path, point: Offset): Boolean {
        val bounds = path.getBounds()
        if (point !in bounds) return false
        val clip = Region(
            floor(bounds.left).toInt(), floor(bounds.top).toInt(),
            ceil(bounds.right).toInt(), ceil(bounds.bottom).toInt(),
        )
        return Region().also { it.setPath(path.asAndroidPath(), clip) }.contains(point.x.toInt(), point.y.toInt())
    }

    private fun textLineContains(layout: TextLayoutResult, line: Int, point: Offset): Boolean =
        point.x >= layout.getLineLeft(line) && point.x < layout.getLineRight(line) &&
            point.y >= layout.getLineTop(line) && point.y < layout.getLineBottom(line)
}
