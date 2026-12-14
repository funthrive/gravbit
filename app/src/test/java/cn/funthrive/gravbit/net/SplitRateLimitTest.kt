package cn.funthrive.gravbit.net

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #259：拆分本地限流预检——滚动 1h 窗口 5 次上限、第 6 次秒拒、窗口过期自动释放。 */
class SplitRateLimitTest {

    @Test
    fun `five attempts pass sixth blocked`() {
        val rl = SplitRateLimit()
        val t0 = 1_000_000L
        repeat(5) { i ->
            val now = t0 + i * 60_000L
            assertFalse("attempt ${i + 1} should pass precheck", rl.blocked(now))
            rl.record(now)
        }
        assertTrue("6th attempt must be blocked", rl.blocked(t0 + 5 * 60_000L))
    }

    @Test
    fun `window expiry releases budget`() {
        val rl = SplitRateLimit()
        val t0 = 2_000_000L
        repeat(5) { i -> rl.record(t0 + i * 60_000L) }
        assertTrue(rl.blocked(t0 + 5 * 60_000L))
        // 1h 后最早一条滚出窗口 → 释放一个名额
        assertFalse(rl.blocked(t0 + 3_600_000L + 60_000L))
    }

    @Test
    fun `near boundary within window still blocked`() {
        val rl = SplitRateLimit()
        val t0 = 3_000_000L
        repeat(5) { i -> rl.record(t0 + i) }
        // 恰好 1h−1ms：全部仍在窗口内
        assertTrue(rl.blocked(t0 + 3_599_999L))
    }
}
