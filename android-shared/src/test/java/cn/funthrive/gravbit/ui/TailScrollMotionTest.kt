package cn.funthrive.gravbit.ui

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TailScrollMotionTest {
    @Test fun aLineIsEasedWithoutOvershootOrAnIdleFirstFrame() {
        val motion = TailScrollMotion(2f)
        val period = 16_666_667L
        val step = motion.step(44f, period)
        assertTrue(step in 1f..43f)
        assertEquals(0f, motion.step(44f, period), 0f)
        assertTrue(motion.step(2f, 2 * period) in 0f..2f)
        assertTrue(motion.step(-2f, 3 * period) in -2f..0f)
    }

    @Test fun equivalentRefreshRatesCoverSimilarDistance() {
        fun travel(hz: Int): Float {
            val motion = TailScrollMotion(1f)
            var left = 220f
            for (frame in 0..hz / 10) {
                left -= motion.step(left, 1L + frame * 1_000_000_000L / hz)
            }
            return 220f - left
        }
        for (hz in listOf(30, 90, 120)) assertEquals(travel(60), travel(hz), 0.02f)
    }

    @Test fun thoughtPursuesAnEqualGapFasterThanAnswer() {
        val answer = TailScrollMotion(2f)
        val thought = TailScrollMotion(2f, thinking = true)
        assertTrue(thought.step(128f, 1L) > answer.step(128f, 1L))
    }

    @Test fun droppedFramesAndBacklogsHaveABoundedTailAtEveryDensity() {
        for (thinking in listOf(true, false)) for (density in listOf(1f, 1.5f, 2f, 3.5f)) {
            val motion = TailScrollMotion(density, thinking)
            var time = 1L
            var left = 0f
            repeat(200) { n ->
                val next = left + (if (n % 3 == 0) 12_000 else 400) * density
                val delta = motion.step(next, time)
                assertTrue(delta.isFinite() && delta in 0f..next)
                left = next - delta
                assertTrue(left <= (if (thinking) 80f else 280f) * density)
                time += if (n % 5 == 3) 450_000_000L else 8_333_333L
            }
        }
    }

    @Test fun burstThenSilenceDrainsEvenAfterTheFinalChunk() {
        for (hz in listOf(30, 60, 90, 120)) for (thinking in listOf(false, true)) {
            val motion = TailScrollMotion(2f, thinking)
            var left = 50_000f
            val ms = if (thinking) 120 else 240
            for (frame in 0..(hz * ms / 1000)) {
                left -= motion.step(left, 1L + frame * 1_000_000_000L / hz)
            }
            assertEquals("hz=$hz, thought=$thinking", 0f, left, 0f)
        }
    }

    @Test fun anUnmeasuredTailIsNeverPassedAsAnInfiniteScrollDelta() {
        val motion = TailScrollMotion(2f)
        val first = motion.step(90f, 1L)
        assertEquals(0f, motion.step(Float.POSITIVE_INFINITY, 2L), 0f)
        assertEquals(0f, motion.step(Float.NaN, 3L), 0f)
        assertEquals(first, motion.step(90f, 4L), 0f)
        motion.reset()
        assertEquals(first, abs(motion.step(-90f, 6L)), 0f)
    }

    @Test fun aSmallGestureAwayBeatsTailProximityAndResize() {
        val intent = TailReturnIntent(tolerance = 48f)
        assertFalse(intent.flingEnded(0f))
        assertFalse(intent.movedTowardEnd(128f))
        intent.movedAway()
        assertFalse(intent.flingEnded(1f))
        assertFalse(intent.flingEnded(0f))
    }

    @Test fun flingCanResumeOnlyAfterIntentionalMotionTowardLatest() {
        val intent = TailReturnIntent(tolerance = 48f)
        assertFalse(intent.movedTowardEnd(Float.POSITIVE_INFINITY))
        assertTrue(intent.flingEnded(24f))
        assertFalse(intent.flingEnded(1f))
        assertTrue(intent.movedTowardEnd(48f))
        intent.movedAway()
        assertFalse(intent.flingEnded(0f))
    }
}
