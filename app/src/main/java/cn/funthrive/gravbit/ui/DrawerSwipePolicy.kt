package cn.funthrive.gravbit.ui

import kotlin.math.abs

internal enum class DrawerSwipeDecision { WAIT, YIELD, START }

internal fun drawerSwipeCanStart(
    x: Float,
    opening: Boolean,
    leftInset: Float,
    rightBoundary: Float,
    openingBand: Float,
): Boolean = x >= leftInset && x < rightBoundary && (!opening || x < leftInset + openingBand)

internal fun drawerSwipeDecision(
    dx: Float,
    dy: Float,
    opening: Boolean,
    touchSlop: Float,
    minimumTravel: Float,
): DrawerSwipeDecision {
    if (maxOf(abs(dx), abs(dy)) < touchSlop) return DrawerSwipeDecision.WAIT
    val intendedTravel = if (opening) dx else -dx
    if (intendedTravel <= 0f || abs(dy) > intendedTravel * 0.577f) return DrawerSwipeDecision.YIELD
    return if (intendedTravel < minimumTravel) DrawerSwipeDecision.WAIT else DrawerSwipeDecision.START
}
