package cn.funthrive.gravbit.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp

@Composable
internal fun Modifier.drawerSwipe(
    leftSystemInset: Int,
    rightSystemInset: Int,
    dragRange: Float,
    canSwipe: () -> Boolean,
    progress: () -> Float,
    onDrag: (Float) -> Unit,
    onSettle: (target: Float, velocity: Float, from: Float) -> Unit,
): Modifier {
    val currentCanSwipe by rememberUpdatedState(canSwipe)
    val currentProgress by rememberUpdatedState(progress)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnSettle by rememberUpdatedState(onSettle)
    return pointerInput(leftSystemInset, rightSystemInset, dragRange) {
        val touchSlop = viewConfiguration.touchSlop
        val leftInset = maxOf(leftSystemInset.toFloat(), 16.dp.toPx())
        val openingBand = 64.dp.toPx()
        val openingTravel = maxOf(touchSlop, 18.dp.toPx())
        val openingCommitDistance = 56.dp.toPx()
        val flingSpeed = 650.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.type != PointerType.Touch || !currentCanSwipe() || dragRange <= 0f) return@awaitEachGesture
            val progressOnDown = currentProgress()
            val opening = progressOnDown <= 0.001f
            val rightBoundary = (size.width - rightSystemInset).toFloat()
            if (!drawerSwipeCanStart(down.position.x, opening, leftInset, rightBoundary, openingBand)) {
                return@awaitEachGesture
            }
            val minimumTravel = if (opening) openingTravel else touchSlop
            val openThreshold = if (opening) (openingCommitDistance / dragRange).coerceAtMost(0.3f) else 0.5f

            var startProgress = progressOnDown
            var latestProgress = progressOnDown
            var startX: Float? = null
            val velocity = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
            var releaseVelocity = 0f
            var target = if (opening) 0f else 1f
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.singleOrNull { it.id == down.id } ?: break
                    if (event.changes.size != 1) break
                    if (!change.pressed) {
                        if (startX != null) {
                            change.consume()
                            velocity.addPosition(change.uptimeMillis, change.position)
                            releaseVelocity = velocity.calculateVelocity().x
                            target = when {
                                releaseVelocity >= flingSpeed -> 1f
                                releaseVelocity <= -flingSpeed -> 0f
                                latestProgress >= openThreshold -> 1f
                                else -> 0f
                            }
                        }
                        break
                    }
                    if (change.isConsumed && change.position != change.previousPosition) break
                    velocity.addPosition(change.uptimeMillis, change.position)
                    if (startX == null) {
                        if (HorizontalScrollClaims.owns(down.id) || !currentCanSwipe()) break
                        if (change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) break
                        val delta = change.position - down.position
                        when (drawerSwipeDecision(delta.x, delta.y, opening, touchSlop, minimumTravel)) {
                            DrawerSwipeDecision.YIELD -> break
                            DrawerSwipeDecision.WAIT -> continue
                            DrawerSwipeDecision.START -> {
                                // Apply movement beyond system slop immediately, including the first accepted event.
                                startX = down.position.x + if (opening) touchSlop else -touchSlop
                                startProgress = currentProgress()
                            }
                        }
                    }
                    change.consume()
                    latestProgress = (startProgress + (change.position.x - startX) / dragRange).coerceIn(0f, 1f)
                    currentOnDrag(latestProgress)
                }
            } finally {
                if (startX != null) currentOnSettle(target, releaseVelocity / dragRange, latestProgress)
            }
        }
    }
}

private object HorizontalScrollClaims {
    private val counts = mutableMapOf<PointerId, Int>()

    fun owns(id: PointerId): Boolean = id in counts

    fun acquire(id: PointerId) {
        counts[id] = counts.getOrDefault(id, 0) + 1
    }

    fun release(id: PointerId) {
        val count = counts[id] ?: return
        if (count == 1) counts.remove(id) else counts[id] = count - 1
    }
}

/** A horizontal scroller retains its gesture through the edge of its content. */
internal fun Modifier.hScrollClaim(state: ScrollState): Modifier = pointerInput(state) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        HorizontalScrollClaims.acquire(down.id)
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Final)
            } while (event.changes.any { it.pressed })
        } finally {
            HorizontalScrollClaims.release(down.id)
        }
    }
}
