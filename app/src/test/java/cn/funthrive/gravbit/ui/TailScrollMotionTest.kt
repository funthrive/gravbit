package cn.funthrive.gravbit.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TailScrollMotionTest {
    @Test fun approachingVisibleTailKeepsSpeedUntilBrakingDistance() {
        val motion = TailScrollMotion(density = 2f)
        val period = 16_666_667L
        for (frame in 1L..20L) motion.step(Float.POSITIVE_INFINITY, frame * period)
        assertEquals(18f, motion.step(400f, 21 * period), 0.01f)
        val lastStep = motion.step(2f, 22 * period)
        assertTrue(lastStep in 0f..2f)
        assertTrue(motion.step(-2f, 23 * period) in -2f..0f)
    }

    @Test fun equivalentRefreshRatesCoverSimilarDistance() {
        fun travel(hz: Int): Float {
            val motion = TailScrollMotion(density = 1f)
            var travelled = 0f
            for (frame in 0..hz) travelled += motion.step(Float.POSITIVE_INFINITY, 1 + frame * 1_000_000_000L / hz)
            return travelled
        }
        assertEquals(travel(60), travel(120), 4f)
        assertEquals(travel(60), travel(90), 4f)
    }
}
