package cn.funthrive.gravbit.ui

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/** Use a single layout snapshot: the live reply can become several lazy rows at completion. */
internal fun LazyListState.tailGap(): Float {
    if (!canScrollForward) return 0f
    val layout = layoutInfo
    val last = layout.visibleItemsInfo.lastOrNull() ?: return 0f
    if (last.index != layout.totalItemsCount - 1) return Float.POSITIVE_INFINITY
    return (last.offset + last.size + layout.afterContentPadding - layout.viewportEndOffset)
        .coerceAtLeast(0).toFloat()
}

/** Observe, never consume, the first down. Let text selection, tap, drag and fling keep priority. */
internal class TailTouch {
    var pressed by mutableStateOf(false)
}

internal fun Modifier.observeTailTouch(touch: TailTouch): Modifier = pointerInput(touch) {
    try {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                touch.pressed = event.changes.any { it.pressed }
            }
        }
    } finally {
        touch.pressed = false
    }
}

/**
 * Only user motion of this viewport can resume following. In particular, scrolling within a
 * thought must not resume the transcript just because that transcript happens to be near its end.
 */
@Composable
internal fun rememberReadingScroll(
    list: LazyListState,
    moreHistory: Boolean = false,
    onRead: () -> Unit,
    onReturn: () -> Unit,
): NestedScrollConnection {
    val density = LocalDensity.current
    val beforeStart by rememberUpdatedState(moreHistory)
    val read by rememberUpdatedState(onRead)
    val resume by rememberUpdatedState(onReturn)
    // Accessibility scroll actions can move LazyListState directly, outside nested touch input.
    // Its consumed direction is independent of an IME/viewport size or Markdown height change.
    LaunchedEffect(list) {
        snapshotFlow { list.lastScrolledBackward }.collect { backward -> if (backward) read() }
    }
    return remember(list, density) {
        val intent = TailReturnIntent(with(density) { 24.dp.toPx() })
        object : NestedScrollConnection {
            private var index = 0
            private var offset = 0

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    index = list.firstVisibleItemIndex
                    offset = list.firstVisibleItemScrollOffset
                    if (available.y > 0f) {
                        intent.movedAway()
                        if (list.canScrollBackward || beforeStart) read()
                    }
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    val advanced = list.firstVisibleItemIndex > index ||
                        (list.firstVisibleItemIndex == index && list.firstVisibleItemScrollOffset > offset)
                    if ((consumed.y < 0f && advanced) || (available.y < 0f && !list.canScrollForward)) {
                        if (intent.movedTowardEnd(list.tailGap())) resume()
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (intent.flingEnded(list.tailGap())) resume()
                return Velocity.Zero
            }
        }
    }
}

/**
 * One cancellable flight per burst. A touch can cancel scrollBy's mutator; keep the observer
 * alive so the next eligible frame still works. Idle, unpinned and static pages request no frames.
 */
@Composable
internal fun FollowMeasuredTail(
    list: LazyListState,
    thinking: Boolean,
    mayFollow: () -> Boolean,
) {
    val permitted by rememberUpdatedState(mayFollow)
    val density = LocalDensity.current.density
    LaunchedEffect(list, density, thinking) {
        val scale = coroutineContext[MotionDurationScale]
        val motion = TailScrollMotion(density, thinking)
        fun ready() = permitted() && !list.isScrollInProgress && list.tailGap() >= 1f
        while (isActive) {
            snapshotFlow { ready() }.first { it }
            coroutineScope {
                launch {
                    motion.reset()
                    while (isActive && ready()) {
                        val frame = withFrameNanos { it }
                        if (!ready()) break
                        var remaining = list.tailGap()
                        if (!remaining.isFinite()) {
                            val last = list.layoutInfo.totalItemsCount - 1
                            if (last < 0) break
                            list.scrollToItem(last)
                            if (!permitted()) break
                            remaining = list.tailGap()
                            if (!remaining.isFinite() || remaining < 1f) continue
                        }
                        val step = if (scale?.scaleFactor == 0f) remaining else motion.step(remaining, frame)
                        if (step != 0f) list.scrollBy(step)
                    }
                }
            }
        }
    }
}


/** Only retained during a width-changing Activity recreation while the live reply is detached. */
internal class ReadingWidthViewport {
    private var coordinates: LayoutCoordinates? = null
    var widthPx by mutableIntStateOf(0)
        private set

    data class Point(val messageId: Long, val widthPx: Int, val line: BlockSelectState.ViewportTextAnchor)
    var pending: Point? = null
    var capture: (() -> Point?)? = null

    fun place(value: LayoutCoordinates) {
        coordinates = value
        widthPx = value.size.width
    }

    fun point(messageId: Long): Point? {
        val parent = coordinates?.takeIf { it.isAttached && widthPx > 0 } ?: return null
        val viewport = parent.boundsInRoot().takeUnless { it.isEmpty } ?: return null
        return BlockSelectState.leadingReadingLine(messageId, viewport)
            ?.let { Point(messageId, widthPx, it) }
    }

    fun delta(point: Point): Float? {
        val parent = coordinates?.takeIf { it.isAttached } ?: return null
        val top = parent.boundsInRoot().takeUnless { it.isEmpty }?.top ?: return null
        return BlockSelectState.readingLineY(point.messageId, point.line)
            ?.let { it - top - point.line.lineInsetPx }
    }

    companion object {
        val Saver = listSaver<ReadingWidthViewport, Long>(
            save = { state ->
                val point = state.capture?.invoke() ?: state.pending
                point?.let { listOf(it.messageId, it.widthPx.toLong(), it.line.blockIndex.toLong(),
                    it.line.charOffset.toLong(), it.line.lineInsetPx.toLong()) }.orEmpty()
            },
            restore = { data ->
                ReadingWidthViewport().apply {
                    if (data.size == 5) pending = Point(data[0], data[1].toInt(),
                        BlockSelectState.ViewportTextAnchor(data[2].toInt(), data[3].toInt(), data[4].toInt()))
                }
            },
        )
    }
}

internal fun Modifier.readingWidthViewport(viewport: ReadingWidthViewport): Modifier =
    onGloballyPositioned(viewport::place)

@Composable
internal fun RestoreReadingWidth(
    viewport: ReadingWidthViewport,
    list: LazyListState,
    readingReply: Long?,
    touch: TailTouch,
) {
    LaunchedEffect(viewport, list, readingReply, viewport.widthPx) {
        val point = viewport.pending ?: return@LaunchedEffect
        if (viewport.widthPx == 0) return@LaunchedEffect
        // A keyboard only changes height; ordinary restoration should keep its exact pixel offset.
        if (point.widthPx == viewport.widthPx || readingReply != point.messageId) {
            viewport.pending = null
            return@LaunchedEffect
        }
        val delta = withTimeoutOrNull(280) {
            // Give Compose its first real layout before looking up the reflowed text line.
            withFrameNanos { }
            snapshotFlow { viewport.delta(point) }.first { it != null }
        }
        viewport.pending = null
        if (delta != null && abs(delta) >= 1f && !touch.pressed && !list.isScrollInProgress) list.scrollBy(delta)
    }
}
