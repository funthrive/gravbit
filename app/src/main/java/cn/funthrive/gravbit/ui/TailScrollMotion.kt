package cn.funthrive.gravbit.ui

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign

/**
 * Time-based easing, with a bound on the work still owed after a burst. We track the latest
 * measured edge, not a queue of per-token animations. Distances are pixels, times nanoseconds.
 * A missing last item is a seek, not an infinitely long animation.
 */
internal class TailScrollMotion(density: Float, thinking: Boolean = false) {
    private val maxTrail = (if (thinking) 80f else 280f) * density
    private val settle = maxOf(1f, density * 0.75f)
    private val timeConstant = if (thinking) 0.020f else 0.038f
    private var lastFrame: Long? = null

    fun reset() {
        lastFrame = null
    }

    fun step(distance: Float, frameNanos: Long): Float {
        if (!distance.isFinite() || distance == 0f) {
            reset()
            return 0f
        }
        val dt = lastFrame?.let { (frameNanos - it).coerceIn(0L, 64_000_000L) / 1_000_000_000f }
            ?: (1f / 60f)
        lastFrame = frameNanos
        if (dt <= 0f) return 0f
        val left = minOf(abs(distance), maxTrail) * exp(-dt / timeConstant)
        return if (left <= settle) distance else distance - left * distance.sign
    }
}

/** Geometry alone (e.g. the keyboard shrinking or a paragraph reflowing) never opts a reader in. */
internal class TailReturnIntent(private val tolerance: Float) {
    private var towardEnd = false

    fun movedAway() {
        towardEnd = false
    }

    fun movedTowardEnd(remaining: Float): Boolean {
        towardEnd = true
        return remaining <= tolerance
    }

    fun flingEnded(remaining: Float): Boolean {
        val resume = towardEnd && remaining <= tolerance
        towardEnd = false
        return resume
    }
}
