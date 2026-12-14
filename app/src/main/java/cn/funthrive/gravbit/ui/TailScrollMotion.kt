package cn.funthrive.gravbit.ui

import kotlin.math.abs
import kotlin.math.sign

internal class TailScrollMotion(density: Float) {
    private val speedLimit = 540f * density
    private val acceleration = 3_400f * density
    private var velocity = 0f
    private var lastFrame = 0L

    fun reset() {
        velocity = 0f
        lastFrame = 0L
    }

    fun step(distance: Float, frameNanos: Long): Float {
        val time = if (lastFrame == 0L) 0f else ((frameNanos - lastFrame) / 1_000_000_000f)
            .coerceIn(0f, 1f / 30f)
        lastFrame = frameNanos
        val direction = distance.sign
        if (velocity.sign != direction) velocity = 0f
        val target = (distance * 10f).coerceIn(-speedLimit, speedLimit)
        velocity += (target - velocity).coerceIn(-acceleration * time, acceleration * time)
        return minOf(abs(velocity) * time, abs(distance)) * direction
    }
}
